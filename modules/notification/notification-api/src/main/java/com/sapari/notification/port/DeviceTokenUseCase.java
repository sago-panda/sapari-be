package com.sapari.notification.port;

import com.sapari.notification.command.RegisterDeviceTokenCommand;
import com.sapari.notification.command.UnregisterDeviceTokenCommand;

public interface DeviceTokenUseCase {

    /** 토큰 기준 upsert. 같은 토큰이 다른 사용자에게 있으면 이 사용자로 옮기고, 해제됐던 토큰은 다시 켠다. */
    void register(RegisterDeviceTokenCommand command);

    /** 로그아웃. 이 사용자의 토큰일 때만 끈다 — 이미 다른 사용자에게로 옮겨 간 토큰이면 아무것도 하지 않는다. */
    void unregister(UnregisterDeviceTokenCommand command);
}
