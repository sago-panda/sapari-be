package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.notification.domain.model.ActivePlan;
import com.sapari.notification.domain.model.LeasedBatch;
import com.sapari.notification.domain.repository.FanoutPlanRepository;

/** 묶음 하나의 리스를 자기 트랜잭션으로 커밋한다 — 진행기는 커밋이 끝난 뒤에 발행한다. */
@Service
@RequiredArgsConstructor
public class BatchLeaser {

    private final FanoutPlanRepository planRepository;
    private final FanoutProperties properties;

    @Transactional
    public Optional<LeasedBatch> lease(UUID planId, int batchNo, Instant now) {
        return planRepository.lease(planId, batchNo, now, now.plus(properties.lease()));
    }

    /**
     * 미리 만들지 않은 계획의 다음 묶음을 만들면서 리스를 잡는다. 계획 행을 잠근 채 경계를 세고 번호를 올린다 —
     * 겹친 리더가 같은 커서로 경계를 다시 세면 구간이 겹친다. 남은 사람이 묶음 크기 이하면 끝을 열고
     * next_batch_no 를 NULL 로 둔다.
     */
    @Transactional
    public Optional<LeasedBatch> createNext(ActivePlan plan, Instant now) {
        Optional<FanoutPlanRepository.NextBatchSlot> slot = planRepository.lockNextBatchSlot(plan.planId());
        if (slot.isEmpty()) {
            return Optional.empty();
        }
        int batchNo = slot.get().batchNo();
        UUID from = slot.get().previousTo() == null ? LivePlanService.FIRST_USER : slot.get().previousTo();
        UUID to = planRepository.nextBoundary(plan.lane(), plan.audienceRef(), from, properties.batchSize()).orElse(null);
        planRepository.insertLeasedBatch(plan.planId(), batchNo, from, to, now.plus(properties.lease()),
                to == null ? null : batchNo + 1);
        return Optional.of(new LeasedBatch(batchNo, 1, from, to, null));
    }

    @Transactional
    public List<FanoutPlanRepository.CompletedPlan> completePlans(Instant now) {
        return planRepository.completePlans(now);
    }
}
