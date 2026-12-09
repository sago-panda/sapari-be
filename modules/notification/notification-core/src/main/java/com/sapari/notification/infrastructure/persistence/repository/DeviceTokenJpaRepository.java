package com.sapari.notification.infrastructure.persistence.repository;

import java.util.List;
import java.util.UUID;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.DeviceTokenEntity;

public interface DeviceTokenJpaRepository extends JpaRepository<DeviceTokenEntity, UUID> {

    List<DeviceTokenEntity> findByUserIdAndActiveTrue(UUID userId);

    /**
     * 토큰 기준 upsert 한 문장. 같은 토큰이 다른 사용자에게 있으면 이 사용자로 옮기고, 해제됐던 토큰은 다시 켠다.
     * 문장 하나라 같은 토큰을 동시에 등록해도 유니크 위반 없이 나중 쓰기가 남는다.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.user_device_tokens
                (user_id, token, platform, device_name, is_active, last_used_at, created_at, updated_at)
            VALUES (:userId, :token, :platform, :deviceName, true, :now, :now, :now)
            ON CONFLICT (token) DO UPDATE SET
                user_id = EXCLUDED.user_id,
                platform = EXCLUDED.platform,
                device_name = EXCLUDED.device_name,
                is_active = true,
                last_used_at = EXCLUDED.last_used_at,
                updated_at = EXCLUDED.updated_at
            """)
    int upsert(@Param("userId") UUID userId, @Param("token") String token, @Param("platform") String platform,
               @Param("deviceName") String deviceName, @Param("now") Instant now);

    /** 이 사용자의 토큰일 때만 끈다 — 이미 다른 사용자에게 옮겨 간 토큰을 옛 주인의 로그아웃이 끄지 않게. */
    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.user_device_tokens
            SET is_active = false, updated_at = :now
            WHERE token = :token AND user_id = :userId AND is_active
            """)
    int deactivate(@Param("userId") UUID userId, @Param("token") String token, @Param("now") Instant now);
}
