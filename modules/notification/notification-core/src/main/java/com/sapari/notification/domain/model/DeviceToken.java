package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

import com.sapari.notification.command.DevicePlatform;

/** 사용자의 푸시 기기 토큰 하나. 토큰은 전역에서 한 행이다(같은 토큰이 두 사용자에게 있지 않다). */
public record DeviceToken(UUID userId, String token, DevicePlatform platform, String deviceName, Instant lastUsedAt) {
}
