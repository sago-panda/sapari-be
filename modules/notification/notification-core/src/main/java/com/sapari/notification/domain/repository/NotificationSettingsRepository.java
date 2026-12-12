package com.sapari.notification.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.sapari.notification.domain.model.NotificationSettings;

public interface NotificationSettingsRepository {

    Optional<NotificationSettings> findByUserId(UUID userId);

    /** 사용자당 한 행 upsert. */
    void save(NotificationSettings settings, Instant now);
}
