package com.sapari.notification.command;

import java.time.Instant;
import java.util.UUID;

import com.sapari.notification.view.InboxSource;

/**
 * 알림 하나 읽음. 두 테이블은 id 공간이 달라서 출처를 같이 받고, 파티션 키(created_at)도 같이 받는다 — 없으면
 * 보존 기간의 파티션 전부를 찾아야 한다. 값은 목록 항목의 createdAt 을 그대로 쓴다.
 *
 * <p>찾는 조건이 created_at 일치라서, 목록 응답으로 나간 값이 손실 없이 되돌아와야 한다. 깨지면 조용히 실패한다 —
 * 0행이어도 204 라(남의 알림 존재를 알리지 않으려고) 그 알림은 눌러도 안 읽음으로 남는다. created_at 정밀도를
 * 바꾸는 생산자를 들일 때 이 왕복을 다시 본다.
 */
public record ReadNotificationCommand(UUID userId, InboxSource source, UUID id, Instant createdAt) {
}
