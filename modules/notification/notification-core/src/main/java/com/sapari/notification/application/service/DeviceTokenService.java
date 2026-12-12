package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.RegisterDeviceTokenCommand;
import com.sapari.notification.command.UnregisterDeviceTokenCommand;
import com.sapari.notification.domain.repository.DeviceTokenRepository;
import com.sapari.notification.port.DeviceTokenUseCase;

@Service
@RequiredArgsConstructor
public class DeviceTokenService implements DeviceTokenUseCase {

    private final DeviceTokenRepository deviceTokenRepository;
    private final TimeProvider timeProvider;

    @Override
    @Transactional
    public void register(RegisterDeviceTokenCommand command) {
        deviceTokenRepository.register(command.userId(), command.token(), command.platform(), command.deviceName(),
                timeProvider.now());
    }

    @Override
    @Transactional
    public void unregister(UnregisterDeviceTokenCommand command) {
        deviceTokenRepository.deactivate(command.userId(), command.token(), timeProvider.now());
    }
}
