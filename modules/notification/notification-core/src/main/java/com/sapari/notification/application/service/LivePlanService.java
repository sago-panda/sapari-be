package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.notification.command.PrepareLiveStartCommand;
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
}
