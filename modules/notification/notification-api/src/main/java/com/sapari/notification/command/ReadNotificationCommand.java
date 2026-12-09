package com.sapari.notification.command;

import java.time.Instant;
import java.util.UUID;

import com.sapari.notification.view.InboxSource;

/**
 * 알림 하나 읽음. 두 테이블은 id 공간이 달라서 출처를 같이 받고, 파티션 키(created_at)도 같이 받는다 — 없으면
 * 보존 기간의 파티션 전부를 찾아야 한다. 값은 목록 항목의 createdAt 을 그대로 쓴다.
 */
public record ReadNotificationCommand(UUID userId, InboxSource source, UUID id, Instant createdAt) {
}
