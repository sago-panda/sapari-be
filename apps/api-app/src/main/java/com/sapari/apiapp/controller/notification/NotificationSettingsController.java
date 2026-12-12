package com.sapari.apiapp.controller.notification;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.apiapp.controller.notification.dto.ChangeNotificationSettingsRequest;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.notification.port.NotificationSettingsUseCase;
import com.sapari.notification.view.NotificationSettingsView;

@RestController
@RequestMapping("/api/v1/notifications/settings")
@RequiredArgsConstructor
public class NotificationSettingsController {

    private final NotificationSettingsUseCase notificationSettingsUseCase;

    @GetMapping
    public ResponseEnvelope<NotificationSettingsView> get(@CurrentUserId UUID userId) {
        return ResponseEnvelope.success(notificationSettingsUseCase.get(userId));
    }

    /** 네 값을 모두 받아 바꾼다. 마케팅을 켜면 그 시각이 수신 동의 시각이 된다. */
    @PutMapping
    public ResponseEnvelope<NotificationSettingsView> change(
            @CurrentUserId UUID userId, @Valid @RequestBody ChangeNotificationSettingsRequest request) {
        return ResponseEnvelope.success(notificationSettingsUseCase.change(request.toCommand(userId)));
    }
}
