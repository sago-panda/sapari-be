package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 새로 쓸 계획 행.
 *
 * @param nextBatchNo 아직 만들지 않은 다음 묶음 번호. 묶음을 전부 미리 만드는 계획은 null
 */
public record NewFanoutPlan(UUID planId, FanoutLane lane, String type, UUID audienceRef, PlanStatus status,
                            Instant deadline, String payload, Integer nextBatchNo) {

    public NewFanoutPlan {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(lane, "lane");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(payload, "payload");
    }
}
