package com.sapari.apiapp.controller.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.sapari.notification.command.DevicePlatform;
import com.sapari.notification.command.RegisterDeviceTokenCommand;

/** 길이 상한은 user_device_tokens 컬럼(token 255 · device_name 100)과 같다. */
public record RegisterDeviceTokenRequest(
        @NotBlank @Size(max = 255) String token,
        @NotNull DevicePlatform platform,
        @Size(max = 100) String deviceName
) {

    public RegisterDeviceTokenCommand toCommand(UUID userId) {
        return new RegisterDeviceTokenCommand(userId, token, platform, deviceName);
    }
}
