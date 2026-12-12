package com.sapari.notification.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** 여러 사람이 같이 보는 알림(created_at 월 파티션). 읽기 전용 매핑 — 쓰는 쪽은 발송 파이프라인(다음 티켓)이다. */
@Entity
@Table(name = "notification_broadcasts", schema = "notification_schema")
@IdClass(NotificationId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationBroadcastEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Id
    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "message", nullable = false)
    private String message;

    @Column(name = "reference_id")
    private UUID referenceId;

    @Column(name = "reference_type")
    private String referenceType;

    @Column(name = "inserted_at", nullable = false)
    private Instant insertedAt;
}
