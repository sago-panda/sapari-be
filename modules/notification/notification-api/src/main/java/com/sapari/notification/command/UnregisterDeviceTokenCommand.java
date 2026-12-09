package com.sapari.notification.command;

import java.util.UUID;

public record UnregisterDeviceTokenCommand(UUID userId, String token) {
}
