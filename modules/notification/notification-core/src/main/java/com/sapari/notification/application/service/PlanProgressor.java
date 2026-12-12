package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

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
 * 계획 진행기의 한 회차. 리더 하나만 부른다(리더 선출은 notification-app). 리더가 바뀌면 새 리더는
 * {@link #reset()} 으로 메모리 상태를 비우고 시작한다.
 */
@Service
@RequiredArgsConstructor
public class PlanProgressor {

    private final FanoutPlanRepository planRepository;
    private final BatchLeaser leaser;
    private final FanoutBatchPublisher publisher;
    private final TimeProvider timeProvider;

    public void reset() {
    }

    /** 먼저 끝난 계획을 닫고(ⓐ 다 펼침 · ⓑ 마감), 남은 진행 중 계획에서 레인 예산만큼 묶음을 꺼낸다. */
    public TickReport tick(Map<FanoutLane, LaneBudget> budgets) {
        Instant now = timeProvider.now();
        List<FanoutPlanRepository.CompletedPlan> completed = leaser.completePlans(now);
        int expired = 0;
        int dropped = 0;
        for (FanoutPlanRepository.CompletedPlan plan : completed) {
            if (plan.expired()) {
                expired++;
                dropped += plan.undispatchedBatches();
            }
        }
        List<ActivePlan> active = planRepository.findActivePlans(now);
        Map<FanoutLane, TickReport.LaneReport> lanes = new EnumMap<>(FanoutLane.class);
        for (FanoutLane lane : FanoutLane.values()) {
            int budget = budgets.getOrDefault(lane, new LaneBudget(0, 0)).batches();
            int remaining = budget;
            for (ActivePlan plan : active) {
                if (plan.lane() != lane || remaining == 0) {
                    continue;
                }
                remaining -= publishFrom(plan, remaining, now);
            }
            lanes.put(lane, new TickReport.LaneReport(budget - remaining, 0, 0));
        }
        return new TickReport(lanes, expired, dropped);
    }

    /** 먼저 이미 있는 묶음(PENDING · 리스가 끝난 것)을, 그다음 미리 만들지 않은 계획이면 새 묶음을 꺼낸다. */
    private int publishFrom(ActivePlan plan, int limit, Instant now) {
        int published = 0;
        for (int batchNo : planRepository.findPickableBatchNos(plan.planId(), now, limit)) {
            LeasedBatch batch = leaser.lease(plan.planId(), batchNo, now).orElse(null);
            if (batch != null) {
                publish(plan, batch);
                published++;
            }
        }
        while (published < limit && plan.nextBatchNo() != null) {
            LeasedBatch batch = leaser.createNext(plan, now).orElse(null);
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
}
