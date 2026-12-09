package com.sapari.notification.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.sapari.notification.command.DevicePlatform;
import com.sapari.notification.domain.model.DeviceToken;

public interface DeviceTokenRepository {

    void register(UUID userId, String token, DevicePlatform platform, String deviceName, Instant now);

    /** 이 사용자의 이 토큰을 끈다. 바뀐 행 수(0 또는 1)를 돌려준다. */
    int deactivate(UUID userId, String token, Instant now);

    List<DeviceToken> findActiveByUserId(UUID userId);
}
