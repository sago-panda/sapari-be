package com.sapari.notification.command;

import java.util.UUID;

public record RegisterDeviceTokenCommand(UUID userId, String token, DevicePlatform platform, String deviceName) {
}
