package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.sapari.global.time.TimeProvider;
import com.sapari.notification.application.port.FanoutBatchPublisher;
import com.sapari.notification.domain.model.ActivePlan;
import com.sapari.notification.domain.model.BatchMessage;
import com.sapari.notification.domain.model.FanoutLane;
import com.sapari.notification.domain.model.LaneBudget;
import com.sapari.notification.domain.model.LeasedBatch;
import com.sapari.notification.domain.model.TickReport;
import com.sapari.notification.domain.repository.FanoutPlanRepository;

/**
 * 계획 진행기의 한 회차. 리더 하나만 부른다(리더 선출은 notification-app).
 *
 * <p>메모리 상태 셋 — 계획별 대상 수, 레인별 최소 몫 적립, 돌아가며 줄 차례. 리더가 바뀌면 새 리더는
 * {@link #reset()} 으로 비우고 시작한다. 대상 수는 다시 세고, 적립은 0 부터다(잠깐 덜 공평할 뿐이다).
 */
@Service
@RequiredArgsConstructor
public class PlanProgressor {

    /** 적립이 부동소수 합으로 1 에 조금 못 미치는 것을 1 로 본다(0.2 다섯 번). */
    private static final double EPSILON = 1e-9;

    /**
     * 대상 수를 다시 세는 주기. 자리값. 한 번 세는 비용은 리뷰 실측으로 약 8,000 buffers · 73ms(캐시 거주)다 — 한 방
     * 구독 100만 행(묘비 5%), 그 방만 있는 표본이라 enable_seqscan=off 로 ix_live_audiences_active 경로를 강제해 잰
     * 값이다. 리더 회차 넷에 한 번 그만큼을 발행 대신 쓴다.
     */
    static final Duration AUDIENCE_RECOUNT = Duration.ofSeconds(60);

    private final FanoutPlanRepository planRepository;
    private final BatchLeaser leaser;
    private final FanoutBatchPublisher publisher;
    private final TimeProvider timeProvider;
    private final FanoutProperties properties;

    private final Map<UUID, AudienceCount> audienceCounts = new HashMap<>();
    private final Map<FanoutLane, Double> minShareCredit = new EnumMap<>(FanoutLane.class);
    private final Map<FanoutLane, Integer> roundRobinCursor = new EnumMap<>(FanoutLane.class);

    public void reset() {
        audienceCounts.clear();
        minShareCredit.clear();
        roundRobinCursor.clear();
    }

    /** 먼저 끝난 계획을 닫고(ⓐ 다 펼침 · ⓑ 마감), 남은 진행 중 계획에서 레인 예산만큼 묶음을 꺼낸다. */
    public TickReport tick(Map<FanoutLane, LaneBudget> budgets) {
        Instant now = timeProvider.now();
        int expired = 0;
        int dropped = 0;
        for (FanoutPlanRepository.CompletedPlan plan : leaser.completePlans(now)) {
            audienceCounts.remove(plan.planId());
            if (plan.expired()) {
                expired++;
                dropped += plan.undispatchedBatches();
            }
        }
        List<ActivePlan> active = planRepository.findActivePlans(now);
        Map<FanoutLane, TickReport.LaneReport> lanes = new EnumMap<>(FanoutLane.class);
        for (FanoutLane lane : FanoutLane.values()) {
            List<ActivePlan> lanePlans = active.stream().filter(p -> p.lane() == lane).toList();
            lanes.put(lane, runLane(lane, lanePlans, budgets.getOrDefault(lane, new LaneBudget(0, 0)), now));
        }
        return new TickReport(lanes, expired, dropped);
    }

    /**
     * 끝낼 수 있는가: 마감 순으로 쌓아 가며 "앞 계획들의 남은 양 + 내 남은 양" 을 레인 몫으로 내 마감까지 보낼 수
     * 있는지 본다(한 자원을 마감 순으로 쓸 때의 판정). 못 보내는 계획은 합에 넣지 않는다 — 남은 시간이 0 에
     * 가까워지며 그 항이 끝없이 커지고, 그 계획은 남는 예산만 받는다.
     *
     * <p>꺼내는 순서: 최소 몫 적립으로 EDF 맨 앞이 아닌 끝낼 수 있는 계획에 돌아가며 하나씩 → 끝낼 수 있는 계획을
     * 마감 순으로 → 남은 예산을 끝낼 수 없는 계획에 마감 순으로.
     */
    private TickReport.LaneReport runLane(FanoutLane lane, List<ActivePlan> plans, LaneBudget budget, Instant now) {
        List<ActivePlan> feasible = new ArrayList<>();
        List<ActivePlan> infeasible = new ArrayList<>();
        double queued = 0;
        double demand = 0;
        for (ActivePlan plan : plans) {
            double remaining = remainingDevices(plan, now);
            double seconds = Duration.between(now, plan.deadline()).toMillis() / 1000.0;
            if (queued + remaining <= budget.devicesPerSecond() * seconds) {
                feasible.add(plan);
                queued += remaining;
                demand += remaining / seconds;
            } else {
                infeasible.add(plan);
            }
        }

        int left = budget.batches();
        left -= spendMinShare(lane, feasible, left);
        for (ActivePlan plan : feasible) {
            left -= left == 0 ? 0 : publishFrom(plan, left);
        }
        for (ActivePlan plan : infeasible) {
            left -= left == 0 ? 0 : publishFrom(plan, left);
        }
        return new TickReport.LaneReport(budget.batches() - left, demand, infeasible.size());
    }

    private int spendMinShare(FanoutLane lane, List<ActivePlan> feasible, int budget) {
        double credit = minShareCredit.getOrDefault(lane, 0.0) + budget * properties.minShare();
        List<ActivePlan> others = feasible.size() > 1 ? feasible.subList(1, feasible.size()) : List.of();
        if (others.isEmpty()) {
            minShareCredit.put(lane, Math.min(credit, 1.0));
            return 0;
        }
        int spent = 0;
        int cursor = roundRobinCursor.getOrDefault(lane, 0);
        int misses = 0;
        while (credit + EPSILON >= 1 && spent < budget && misses < others.size()) {
            ActivePlan plan = others.get(cursor % others.size());
            cursor++;
            int published = publishFrom(plan, 1);
            if (published == 0) {
                misses++;
                continue;
            }
            misses = 0;
            spent++;
            credit -= 1;
        }
        roundRobinCursor.put(lane, cursor % others.size());
        minShareCredit.put(lane, Math.max(0, Math.min(credit, 1.0)));
        return spent;
    }

    /**
     * 남은 기기 수 추정. 펼친 묶음은 묶음 크기만큼 뺀다 — 진행 중인 조각은 빼지 않아 많게 본다. 대상 수는
     * {@link #AUDIENCE_RECOUNT} 마다 다시 센다 — 진행 중에도 명단이 늘어(시작 뒤 신청) 처음 센 수를 계속 쓰면 남은 양을
     * 적게 보고 "끝낼 수 있다" 가 낙관적으로 나온다.
     */
    private double remainingDevices(ActivePlan plan, Instant now) {
        AudienceCount cached = audienceCounts.get(plan.planId());
        if (cached == null || !now.isBefore(cached.countedAt().plus(AUDIENCE_RECOUNT))) {
            cached = new AudienceCount(planRepository.countAudience(plan.lane(), plan.audienceRef()), now);
            audienceCounts.put(plan.planId(), cached);
        }
        long left = Math.max(0, cached.count() - (long) plan.dispatchedBatches() * properties.batchSize());
        return left * properties.devicesPerUser();
    }

    /** 먼저 이미 있는 묶음(PENDING · 리스가 끝난 것)을, 그다음 미리 만들지 않은 계획이면 새 묶음을 꺼낸다. */
    private int publishFrom(ActivePlan plan, int limit) {
        int published = 0;
        for (int batchNo : planRepository.findPickableBatchNos(plan.planId(), limit)) {
            LeasedBatch batch = leaser.lease(plan.planId(), batchNo).orElse(null);
            if (batch != null) {
                publish(plan, batch);
                published++;
            }
        }
        while (published < limit && plan.nextBatchNo() != null) {
            LeasedBatch batch = leaser.createNext(plan).orElse(null);
            if (batch == null) {
                break;
            }
            publish(plan, batch);
            published++;
            if (batch.toUserId() == null) {
                break;
            }
        }
        return published;
    }

    private void publish(ActivePlan plan, LeasedBatch batch) {
        publisher.publish(new BatchMessage(plan.planId(), batch.batchNo(), batch.attempt(), plan.lane(), plan.type(),
                plan.audienceRef(), batch.fromUserId(), batch.toUserId(), batch.progressUserId(), plan.deadline(),
                plan.payload()));
    }

    private record AudienceCount(long count, Instant countedAt) {
    }
}
