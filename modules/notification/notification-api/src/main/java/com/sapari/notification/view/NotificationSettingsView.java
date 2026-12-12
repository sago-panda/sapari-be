package com.sapari.notification.view;

import java.time.Instant;

/** {@code marketingConsentedAt} — 광고성 정보 수신 동의 시각. 마케팅이 꺼져 있으면 null. */
public record NotificationSettingsView(
        boolean restockEnabled,
        boolean couponExpiryEnabled,
        boolean gradeChangeEnabled,
        boolean marketingEnabled,
        Instant marketingConsentedAt
) {
}
