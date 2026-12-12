package com.sapari.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.ChangeNotificationSettingsCommand;
import com.sapari.notification.port.NotificationSettingsUseCase;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.view.NotificationSettingsView;

@Import({NotificationSettingsService.class, TimeProvider.class, NotificationSettingsServiceTest.FixedClock.class})
class NotificationSettingsServiceTest extends AbstractNotificationPersistenceTest {

    static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");

    @Autowired
    NotificationSettingsUseCase useCase;

    @Test
    void 저장한_적_없으면_기본값이다() {
        assertThat(useCase.get(UUID.randomUUID()))
                .isEqualTo(new NotificationSettingsView(true, true, true, false, null));
    }

    @Test
    void 바꾼_설정이_다음_조회에_그대로_나오고_마케팅을_켠_시각이_동의_시각이다() {
        UUID user = UUID.randomUUID();

        NotificationSettingsView changed = useCase.change(
                new ChangeNotificationSettingsCommand(user, false, true, true, true));

        NotificationSettingsView expected = new NotificationSettingsView(false, true, true, true, NOW);
        assertThat(changed).isEqualTo(expected);
        assertThat(useCase.get(user)).isEqualTo(expected);
    }

    @TestConfiguration
    static class FixedClock {

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
