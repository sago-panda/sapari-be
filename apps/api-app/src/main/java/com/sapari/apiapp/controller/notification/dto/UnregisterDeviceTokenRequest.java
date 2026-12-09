package com.sapari.apiapp.controller.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.sapari.notification.command.UnregisterDeviceTokenCommand;

public record UnregisterDeviceTokenRequest(@NotBlank @Size(max = 255) String token) {

    public UnregisterDeviceTokenCommand toCommand(UUID userId) {
        return new UnregisterDeviceTokenCommand(userId, token);
    }
}
