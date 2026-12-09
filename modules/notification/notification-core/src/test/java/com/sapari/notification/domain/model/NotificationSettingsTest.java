package com.sapari.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class NotificationSettingsTest {

    static final UUID USER = UUID.randomUUID();
    static final Instant T0 = Instant.parse("2026-12-09T00:00:00Z");
    static final Instant T1 = Instant.parse("2027-03-01T00:00:00Z");

    @Test
    void 행이_없을_때의_기본값은_마케팅만_꺼져_있다() {
        assertThat(NotificationSettings.defaults(USER))
                .isEqualTo(new NotificationSettings(USER, true, true, true, false, null));
    }

    @Test
    void 마케팅을_켜면_그_시각이_동의_시각이다() {
        NotificationSettings changed = NotificationSettings.defaults(USER).change(true, true, true, true, T0);

        assertThat(changed.marketingEnabled()).isTrue();
        assertThat(changed.marketingConsentedAt()).isEqualTo(T0);
    }

    /** 2년 재확인의 기산일이 동의일이다 — 다른 설정을 바꿀 때마다 밀리면 안 된다. */
    @Test
    void 켜진_채로_다른_설정을_바꾸면_동의_시각을_유지한다() {
        NotificationSettings consented = NotificationSettings.defaults(USER).change(true, true, true, true, T0);

        NotificationSettings changed = consented.change(false, true, true, true, T1);

        assertThat(changed.restockEnabled()).isFalse();
        assertThat(changed.marketingConsentedAt()).isEqualTo(T0);
    }

    @Test
    void 마케팅을_끄면_동의_시각을_비우고_다시_켜면_새_시각이다() {
        NotificationSettings consented = NotificationSettings.defaults(USER).change(true, true, true, true, T0);

        NotificationSettings withdrawn = consented.change(true, true, true, false, T1);
        assertThat(withdrawn.marketingConsentedAt()).isNull();

        Instant t2 = T1.plusSeconds(60);
        assertThat(withdrawn.change(true, true, true, true, t2).marketingConsentedAt()).isEqualTo(t2);
    }
}
