package com.sapari.notification.command;

import java.util.UUID;

import com.sapari.notification.view.InboxSource;

/** 알림 하나 읽음. 두 테이블은 id 공간이 달라서 출처를 같이 받는다. */
public record ReadNotificationCommand(UUID userId, InboxSource source, UUID id) {
}
