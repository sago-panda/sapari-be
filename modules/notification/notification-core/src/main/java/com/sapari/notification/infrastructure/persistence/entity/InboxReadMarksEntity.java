package com.sapari.notification.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 전체 읽음 워터마크. 쓰기는 upsert 한 문장(InboxReadMarksJpaRepository)이라 이 매핑은 읽기 전용이다. */
@Entity
@Table(name = "inbox_read_marks", schema = "notification_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InboxReadMarksEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "personal_read_through")
    private Instant personalReadThrough;

    @Column(name = "broadcasts_read_through")
    private Instant broadcastsReadThrough;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
