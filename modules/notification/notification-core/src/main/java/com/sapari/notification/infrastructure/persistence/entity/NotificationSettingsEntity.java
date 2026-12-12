package com.sapari.notification.infrastructure.persistence.entity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import com.sapari.storage.db.entity.UuidTimeEntity;

/** 읽기 전용 매핑. 쓰기는 user_id 기준 upsert 한 문장이라 저장소의 네이티브 질의가 한다. */
@Entity
@Table(name = "notification_settings", schema = "notification_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationSettingsEntity extends UuidTimeEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "restock_enabled", nullable = false)
    private boolean restockEnabled;

    @Column(name = "coupon_expiry_enabled", nullable = false)
    private boolean couponExpiryEnabled;

    @Column(name = "grade_change_enabled", nullable = false)
    private boolean gradeChangeEnabled;

    @Column(name = "marketing_enabled", nullable = false)
    private boolean marketingEnabled;

    @Column(name = "marketing_consented_at")
    private Instant marketingConsentedAt;
}
