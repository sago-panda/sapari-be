package com.sapari.notification.infrastructure.persistence.entity;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** notifications 의 PK (id, created_at) — 파티션 테이블의 PK 는 파티션 키를 포함해야 한다. */
public record NotificationId(UUID id, Instant createdAt) implements Serializable {
}
