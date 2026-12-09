package com.sapari.notification.command;

import java.util.UUID;

/** 네 값을 모두 받는다(부분 변경이 아니다). */
public record ChangeNotificationSettingsCommand(
        UUID userId,
        boolean restockEnabled,
        boolean couponExpiryEnabled,
        boolean gradeChangeEnabled,
        boolean marketingEnabled
) {
}
