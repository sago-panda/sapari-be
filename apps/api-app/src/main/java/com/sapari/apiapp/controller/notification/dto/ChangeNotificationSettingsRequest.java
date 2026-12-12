package com.sapari.apiapp.controller.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import com.sapari.notification.command.ChangeNotificationSettingsCommand;

/** 네 값 모두 필수 — 빠진 값을 false 로 읽으면 사용자가 모르는 사이 수신이 꺼진다. */
public record ChangeNotificationSettingsRequest(
        @NotNull Boolean restockEnabled,
        @NotNull Boolean couponExpiryEnabled,
        @NotNull Boolean gradeChangeEnabled,
        @NotNull Boolean marketingEnabled
) {

    public ChangeNotificationSettingsCommand toCommand(UUID userId) {
        return new ChangeNotificationSettingsCommand(userId, restockEnabled, couponExpiryEnabled, gradeChangeEnabled,
                marketingEnabled);
    }
}
