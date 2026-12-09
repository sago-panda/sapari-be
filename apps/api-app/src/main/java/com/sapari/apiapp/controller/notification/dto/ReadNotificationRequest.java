package com.sapari.apiapp.controller.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import com.sapari.notification.command.ReadNotificationCommand;
import com.sapari.notification.view.InboxSource;

/** 목록 항목의 source·id 를 그대로 보낸다 — 두 테이블은 id 공간이 달라서 출처가 필요하다. */
public record ReadNotificationRequest(@NotNull InboxSource source, @NotNull UUID id) {

    public ReadNotificationCommand toCommand(UUID userId) {
        return new ReadNotificationCommand(userId, source, id);
    }
}
