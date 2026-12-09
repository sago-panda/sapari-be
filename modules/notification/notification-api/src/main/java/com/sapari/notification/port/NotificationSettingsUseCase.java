package com.sapari.notification.port;

import java.util.UUID;

import com.sapari.notification.command.ChangeNotificationSettingsCommand;
import com.sapari.notification.view.NotificationSettingsView;

public interface NotificationSettingsUseCase {

    /** 저장한 적 없으면 기본값(마케팅만 꺼짐). */
    NotificationSettingsView get(UUID userId);

    NotificationSettingsView change(ChangeNotificationSettingsCommand command);
}
