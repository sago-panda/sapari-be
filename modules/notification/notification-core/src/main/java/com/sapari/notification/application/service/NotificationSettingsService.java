package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.ChangeNotificationSettingsCommand;
import com.sapari.notification.domain.model.NotificationSettings;
import com.sapari.notification.domain.repository.NotificationSettingsRepository;
import com.sapari.notification.port.NotificationSettingsUseCase;
import com.sapari.notification.view.NotificationSettingsView;

@Service
@RequiredArgsConstructor
public class NotificationSettingsService implements NotificationSettingsUseCase {

    private final NotificationSettingsRepository notificationSettingsRepository;
    private final TimeProvider timeProvider;

    @Override
    @Transactional(readOnly = true)
    public NotificationSettingsView get(UUID userId) {
        return current(userId).toView();
    }

    @Override
    @Transactional
    public NotificationSettingsView change(ChangeNotificationSettingsCommand command) {
        NotificationSettings changed = current(command.userId()).change(command.restockEnabled(),
                command.couponExpiryEnabled(), command.gradeChangeEnabled(), command.marketingEnabled(),
                timeProvider.now());
        notificationSettingsRepository.save(changed, timeProvider.now());
        return changed.toView();
    }

    private NotificationSettings current(UUID userId) {
        return notificationSettingsRepository.findByUserId(userId).orElseGet(() -> NotificationSettings.defaults(userId));
    }
}
