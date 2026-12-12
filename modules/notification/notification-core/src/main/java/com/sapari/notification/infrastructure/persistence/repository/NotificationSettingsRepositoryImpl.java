package com.sapari.notification.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.sapari.notification.domain.model.NotificationSettings;
import com.sapari.notification.domain.repository.NotificationSettingsRepository;
import com.sapari.notification.infrastructure.persistence.mapper.NotificationSettingsMapper;

@Repository
@RequiredArgsConstructor
public class NotificationSettingsRepositoryImpl implements NotificationSettingsRepository {

    private final NotificationSettingsJpaRepository jpaRepository;
    private final NotificationSettingsMapper mapper;

    @Override
    public Optional<NotificationSettings> findByUserId(UUID userId) {
        return jpaRepository.findByUserId(userId).map(mapper::toDomain);
    }

    @Override
    public void save(NotificationSettings settings, Instant now) {
        jpaRepository.upsert(settings.userId(), settings.restockEnabled(), settings.couponExpiryEnabled(),
                settings.gradeChangeEnabled(), settings.marketingEnabled(), settings.marketingConsentedAt(), now);
    }
}
