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
    public Optional<LeasedBatch> lease(UUID planId, int batchNo) {
        return planRepository.lease(planId, batchNo, properties.lease());
    }

    /**
     * 미리 만들지 않은 계획의 다음 묶음을 만들면서 리스를 잡는다. 계획 행을 잠근 채 경계를 세고 번호를 올린다.
     * 남은 사람이 묶음 크기 이하면 끝을 열고 next_batch_no 를 NULL 로 둔다.
     *
     * <p>잠금이 없어도 겹친 두 리더가 같은 번호를 쓰면 묶음 PK 가 뒤쪽을 실패시켜 구간은 겹치지 않는다. 잠금이 하는
     * 일은 그 실패를 기다림으로 바꾸는 것이다 — 진행기는 이 예외를 잡지 않으므로, 실패하면 그 회차의 남은 레인·계획이
     * 예산을 못 쓰고 끝난다. 그래서 지우지 않는다.
     */
    @Transactional
    public Optional<LeasedBatch> createNext(ActivePlan plan) {
        Optional<FanoutPlanRepository.NextBatchSlot> slot = planRepository.lockNextBatchSlot(plan.planId());
        if (slot.isEmpty()) {
            return Optional.empty();
        }
        int batchNo = slot.get().batchNo();
        UUID from = slot.get().previousTo() == null ? LivePlanService.FIRST_USER : slot.get().previousTo();
        UUID to = planRepository.nextBoundary(plan.lane(), plan.audienceRef(), from, properties.batchSize()).orElse(null);
        planRepository.insertLeasedBatch(plan.planId(), batchNo, from, to, properties.lease(),
                to == null ? null : batchNo + 1);
        return Optional.of(new LeasedBatch(batchNo, 1, from, to, null));
    }

    @Transactional
    public List<FanoutPlanRepository.CompletedPlan> completePlans(Instant now) {
        return planRepository.completePlans(now);
    }
}
