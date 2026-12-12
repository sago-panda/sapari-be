package com.sapari.notification.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.sapari.notification.command.DevicePlatform;
import com.sapari.notification.domain.model.DeviceToken;
import com.sapari.notification.domain.repository.DeviceTokenRepository;
import com.sapari.notification.infrastructure.persistence.mapper.DeviceTokenMapper;

@Repository
@RequiredArgsConstructor
public class DeviceTokenRepositoryImpl implements DeviceTokenRepository {

    private final DeviceTokenJpaRepository jpaRepository;
    private final DeviceTokenMapper mapper;

    @Override
    public void register(UUID userId, String token, DevicePlatform platform, String deviceName, Instant now) {
        jpaRepository.upsert(userId, token, platform.name(), deviceName, now);
    }

    @Override
    public int deactivate(UUID userId, String token, Instant now) {
        return jpaRepository.deactivate(userId, token, now);
    }

    @Override
    public List<DeviceToken> findActiveByUserId(UUID userId) {
        return jpaRepository.findByUserIdAndActiveTrue(userId).stream().map(mapper::toDomain).toList();
    }
}
