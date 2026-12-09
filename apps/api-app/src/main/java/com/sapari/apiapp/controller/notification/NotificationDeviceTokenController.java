package com.sapari.apiapp.controller.notification;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.apiapp.controller.notification.dto.RegisterDeviceTokenRequest;
import com.sapari.apiapp.controller.notification.dto.UnregisterDeviceTokenRequest;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.notification.port.DeviceTokenUseCase;

/**
 * 푸시 기기 토큰. 토큰은 본문으로 받는다 — 경로에 두면 접근 로그에 남는다. 해제도 본문이 필요해서
 * DELETE 대신 POST 하위 경로다(DELETE 본문은 중간 장비가 버릴 수 있다).
 */
@RestController
@RequestMapping("/api/v1/notifications/device-tokens")
@RequiredArgsConstructor
public class NotificationDeviceTokenController {

    private final DeviceTokenUseCase deviceTokenUseCase;

    /** 로그인·앱 시작 때 부른다. 같은 토큰을 다시 보내도 된다(upsert). */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void register(@CurrentUserId UUID userId, @Valid @RequestBody RegisterDeviceTokenRequest request) {
        deviceTokenUseCase.register(request.toCommand(userId));
    }

    /** 로그아웃 때 부른다. 이미 다른 계정으로 옮겨 간 토큰이면 아무것도 하지 않고 같은 204 다. */
    @PostMapping("/unregister")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unregister(@CurrentUserId UUID userId, @Valid @RequestBody UnregisterDeviceTokenRequest request) {
        deviceTokenUseCase.unregister(request.toCommand(userId));
    }
}
