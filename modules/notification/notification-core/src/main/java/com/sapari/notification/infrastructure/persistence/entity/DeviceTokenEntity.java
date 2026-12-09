package com.sapari.notification.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.sapari.notification.command.DevicePlatform;
import com.sapari.storage.db.entity.UuidTimeEntity;

/** 읽기 전용 매핑. 쓰기는 토큰 기준 upsert 한 문장이라 저장소의 네이티브 질의가 한다. */
@Entity
@Table(name = "user_device_tokens", schema = "notification_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceTokenEntity extends UuidTimeEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "token", nullable = false)
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false)
    private DevicePlatform platform;

    @Column(name = "device_name")
    private String deviceName;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;
}
