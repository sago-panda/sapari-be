package com.sapari.notification.domain.model;

import java.util.UUID;

/** 리스를 잡은 묶음. */
public record LeasedBatch(int batchNo, int attempt, UUID fromUserId, UUID toUserId, UUID progressUserId) {
}
