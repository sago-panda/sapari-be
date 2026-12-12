package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

import com.sapari.notification.view.NotificationSettingsView;

/**
 * 사용자 한 명의 알림 수신 설정.
 *
 * <p>{@code marketingConsentedAt} 은 광고성 정보 수신 동의 시각이다. 정보통신망법 시행령 제62조의3 은 동의한 날부터
 * 2년마다 동의 여부를 다시 확인하라고 한다 — 그 기산일이라 켜진 채로 다른 설정을 바꿔도 유지하고, 끄면 비우고,
 * 다시 켜면 그때가 새 기산일이다.
 */
public record NotificationSettings(
        UUID userId,
        boolean restockEnabled,
        boolean couponExpiryEnabled,
        boolean gradeChangeEnabled,
        boolean marketingEnabled,
        Instant marketingConsentedAt
) {

    /** 행이 없는 사용자의 설정. 값은 notification_settings 컬럼 기본값과 같다. */
    public static NotificationSettings defaults(UUID userId) {
        return new NotificationSettings(userId, true, true, true, false, null);
    }

    public NotificationSettings change(boolean restock, boolean couponExpiry, boolean gradeChange, boolean marketing,
                                       Instant now) {
        Instant consentedAt = !marketing ? null : marketingEnabled ? marketingConsentedAt : now;
        return new NotificationSettings(userId, restock, couponExpiry, gradeChange, marketing, consentedAt);
    }

    public NotificationSettingsView toView() {
        return new NotificationSettingsView(restockEnabled, couponExpiryEnabled, gradeChangeEnabled, marketingEnabled,
                marketingConsentedAt);
    }
}
