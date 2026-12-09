package com.sapari.notification.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.sapari.notification.domain.model.NotificationSettings;
import com.sapari.notification.domain.repository.NotificationSettingsRepository;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;

class NotificationSettingsRepositoryTest extends AbstractNotificationPersistenceTest {

    static final Instant T0 = Instant.parse("2026-12-09T00:00:00Z");

    @Autowired
    NotificationSettingsRepository repository;

    @Autowired
    TransactionTemplate tx;

    @Test
    void 저장한_적_없으면_비어_있다() {
        assertThat(repository.findByUserId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void 저장한_설정을_그대로_읽고_다시_저장하면_덮어쓴다() {
        UUID user = UUID.randomUUID();
        NotificationSettings first = new NotificationSettings(user, false, true, true, true, T0);
        NotificationSettings second = new NotificationSettings(user, true, false, true, false, null);

        save(first);
        assertThat(repository.findByUserId(user)).contains(first);

        save(second);
        assertThat(repository.findByUserId(user)).contains(second);
    }

    private void save(NotificationSettings settings) {
        tx.executeWithoutResult(status -> repository.save(settings, T0));
    }
}
