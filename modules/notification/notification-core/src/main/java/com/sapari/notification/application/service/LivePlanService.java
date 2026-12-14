package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.notification.command.CreateLiveSoonCommand;
import com.sapari.notification.command.PrepareLiveStartCommand;
import com.sapari.notification.command.RescheduleLiveCommand;
import com.sapari.notification.command.StartLiveCommand;
import com.sapari.notification.domain.model.FanoutLane;
import com.sapari.notification.domain.model.LivePlanIds;
import com.sapari.notification.domain.model.NewFanoutPlan;
import com.sapari.notification.domain.model.PlanStatus;
import com.sapari.notification.domain.repository.FanoutPlanRepository;
import com.sapari.notification.port.LivePlanUseCase;

@Service
@RequiredArgsConstructor
public class LivePlanService implements LivePlanUseCase {

    /** 시작 알림의 만료 = 시작 + 30분. 준비할 때는 시작 시각을 몰라 예약 시각으로 두고, 시작할 때 고친다. */
    static final Duration START_TTL = Duration.ofMinutes(30);

    /** SOON 알림이 생긴 시각 = 예약 시각 − 10분(결정론 — 다시 와도 같은 created_at 이라 유니크가 막는다). */
    static final Duration SOON_LEAD = Duration.ofMinutes(10);

    static final UUID FIRST_USER = new UUID(0L, 0L);

    private final FanoutPlanRepository planRepository;
    private final FanoutProperties properties;

    /**
     * 한 트랜잭션이다. 첫 문장(계획 행)이 준비 주체를 정한다 — 겹친 준비는 그 행에서 앞 트랜잭션이 끝나기를
     * 기다렸다가 0행으로 끝나므로 명단을 읽지 않는다. 묶음은 평범한 INSERT 라, 게이트를 지나간 준비가 둘이어도
     * 뒤쪽은 첫 묶음 번호에서 PK 로 통째 롤백된다(구간을 덮어 틈을 만들지 않는다).
     */
    @Override
    @Transactional
    public void prepareStart(PrepareLiveStartCommand command) {
        UUID planId = LivePlanIds.start(command.roomId(), command.scheduledAt());
        boolean mine = planRepository.insertPlanIfAbsent(new NewFanoutPlan(planId, FanoutLane.FANOUT, "LIVE_STARTING",
                command.roomId(), PlanStatus.PREPARED, command.scheduledAt().plus(START_TTL), command.payload(), null));
        if (!mine) {
            return;
        }
        UUID from = FIRST_USER;
        int batchNo = 1;
        while (true) {
            Optional<UUID> to = planRepository.nextLiveBoundary(command.roomId(), from, properties.batchSize());
            planRepository.insertPendingBatch(planId, batchNo, from, to.orElse(null));
            if (to.isEmpty()) {
                return;
            }
            from = to.get();
            batchNo++;
        }
    }

    /**
     * 두 문장이다(계획 · 브로드캐스트). 브로드캐스트의 inserted_at 이 이 트랜잭션의 시작 시각이라, 트랜잭션이
     * 길면 "전체 읽음" 워터마크가 아직 안 보인 행을 삼킨다 — 렌더링·검증은 명령을 만들 때 이미 끝났다.
     * 계획 행이 이미 있으면(겹친 ④, 재시도) 브로드캐스트를 쓰지 않고 끝낸다. 값이 결정론이라 앞이 쓴 것과 같다.
     */
    @Override
    @Transactional
    public void createSoon(CreateLiveSoonCommand command) {
        UUID planId = LivePlanIds.soon(command.roomId(), command.scheduledAt());
        Instant deadline = command.scheduledAt();
        boolean mine = planRepository.insertPlanIfAbsent(new NewFanoutPlan(planId, FanoutLane.FANOUT,
                "LIVE_STARTING_SOON", command.roomId(), PlanStatus.ACTIVE, deadline, command.payload(), 1));
        if (!mine) {
            return;
        }
        planRepository.insertLiveBroadcast(planId, "LIVE_STARTING_SOON", command.roomId(), command.title(),
                command.message(), command.scheduledAt().minus(SOON_LEAD), deadline);
    }

    /**
     * 문장은 이 메서드에서 많아야 다섯(UPDATE · 계획 INSERT · UPDATE · SOON 취소 · 브로드캐스트)이고, 소비자가 사본
     * 갱신(버전 가드 UPDATE)을 같은 트랜잭션에 더하면 여섯이다 — 브로드캐스트를 쓰는 트랜잭션이라 "전체 읽음" δ_b 가
     * 이 수에 기댄다(문장 수 상한 × statement_timeout + 여유). 문장을 더하면 그 상한을 같이 올린다.
     *
     * <p>PREPARED 를 찾는 UPDATE 는 아직 커밋 안 된 준비(트랜잭션 B)를 보지 못하고 기다리지도 않아 0행이다. 그래서
     * 0행을 "계획 없음" 으로 단정하지 않고 계획 행 INSERT(ON CONFLICT DO NOTHING)로 가른다. 그 INSERT 는 진행 중인
     * 준비가 끝날 때까지 기다린다 — 준비가 롤백하면 이 행이 들어가 진행할 계획이 되고(묶음은 진행기가 만든다),
     * 커밋하면 0행이고 이어지는 UPDATE 가 그 커밋된 행을 본다(READ COMMITTED 는 문장마다 새로 본다). 그래도 0행이면
     * 계획이 이미 PREPARED 가 아니다 — 처리를 마친 시작의 재배달이고, 계획은 건드리지 않는다.
     *
     * <p>평범한 INSERT 로 PK 위반(23505)을 받아 재배달로 다시 하는 방법은 쓰지 않는다. 처리를 마친 뒤의 재배달이
     * 매번 같은 위반으로 실패해 그 메시지가 끝나지 않는다.
     *
     * <p>곧 시작 창 안에서 일찍 시작하면 SOON 계획이 아직 진행 중이다. 라이브 알림은 기기 교체 식별자를 같이 써서
     * 시작 뒤에 나간 "곧 시작" 이 "시작" 을 덮으므로 SOON 을 멈춘다. 이미 끝났으면 그대로 둔다. 알림함의 "곧 시작" 은
     * 지나간 기록이라 무효로 두지 않는다.
     *
     * <p>CANCELLED 계획은 DONE 판정(ⓑ 마감)을 거치지 않아, 미발송 묶음이 만료 폐기 수에 더해지지 않는다. 일찍
     * 시작한 경우는 그게 맞다(과부하가 아니라 시작이 당겨져 안 나간 것이다). 정시 시작에서는 SOON 마감 뒤 ⓑ 가 닫기
     * 전의 한 회차 창에 시작이 들어오면, 10분 창 안에 못 보낸 꼬리가 만료 폐기 수에서 빠진다.
     */
    @Override
    @Transactional
    public void start(StartLiveCommand command) {
        UUID planId = LivePlanIds.start(command.roomId(), command.scheduledAt());
        Instant deadline = command.startedAt().plus(START_TTL);
        if (!planRepository.activatePrepared(planId, deadline)) {
            boolean created = planRepository.insertPlanIfAbsent(new NewFanoutPlan(planId, FanoutLane.FANOUT,
                    "LIVE_STARTING", command.roomId(), PlanStatus.ACTIVE, deadline, command.payload(), 1));
            if (!created) {
                planRepository.activatePrepared(planId, deadline);
            }
        }
        planRepository.cancelUnfinished(LivePlanIds.soon(command.roomId(), command.scheduledAt()));
        planRepository.insertLiveBroadcastIfAbsent(command.eventId(), "LIVE_STARTING", command.roomId(),
                command.title(), command.message(), command.startedAt(), deadline);
    }

    /**
     * 결정론 id 는 중복을 막을 뿐 갱신을 막지 않는다 — 새 예약 시각은 새 id 라 옛 계획이 그대로 남는다. 옛 SOON
     * 브로드캐스트는 계획이 이미 끝났어도 무효로 둔다(알림함에서 옛 "곧 시작" 이 사라진다). 기기 쪽은 같은 교체
     * 식별자(live:{roomId})의 다음 알림이 덮는다.
     */
    @Override
    @Transactional
    public void reschedule(RescheduleLiveCommand command) {
        UUID soonId = LivePlanIds.soon(command.roomId(), command.previousScheduledAt());
        planRepository.cancelUnfinished(soonId);
        planRepository.cancelUnfinished(LivePlanIds.start(command.roomId(), command.previousScheduledAt()));
        planRepository.revokeBroadcast(soonId, command.previousScheduledAt().minus(SOON_LEAD), command.rescheduledAt());
    }
}
