package com.sapari.notification.infrastructure.persistence.repository;

import java.util.Optional;
import java.util.UUID;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.NotificationSettingsEntity;

public interface NotificationSettingsJpaRepository extends JpaRepository<NotificationSettingsEntity, UUID> {

    Optional<NotificationSettingsEntity> findByUserId(UUID userId);

    /** 사용자당 한 행(user_id 유니크). 첫 저장과 변경이 같은 문장이라 동시 첫 저장도 유니크 위반 없이 나중 쓰기가 남는다. */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.notification_settings
                (user_id, restock_enabled, coupon_expiry_enabled, grade_change_enabled, marketing_enabled,
                 marketing_consented_at, created_at, updated_at)
            VALUES (:userId, :restock, :couponExpiry, :gradeChange, :marketing, :consentedAt, :now, :now)
            ON CONFLICT (user_id) DO UPDATE SET
                restock_enabled = EXCLUDED.restock_enabled,
                coupon_expiry_enabled = EXCLUDED.coupon_expiry_enabled,
                grade_change_enabled = EXCLUDED.grade_change_enabled,
                marketing_enabled = EXCLUDED.marketing_enabled,
                marketing_consented_at = EXCLUDED.marketing_consented_at,
                updated_at = EXCLUDED.updated_at
            """)
    int upsert(@Param("userId") UUID userId, @Param("restock") boolean restock,
               @Param("couponExpiry") boolean couponExpiry, @Param("gradeChange") boolean gradeChange,
               @Param("marketing") boolean marketing, @Param("consentedAt") Instant consentedAt,
               @Param("now") Instant now);
}
