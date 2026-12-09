package com.sapari.notification.view;

import java.time.Instant;
import java.util.UUID;

/** 알림함 한 줄. {@code read} 는 안 읽은 수(뱃지)와 같은 기준이다. */
public record InboxItemView(
        InboxSource source,
        UUID id,
        String type,
        String title,
        String message,
        UUID referenceId,
        String referenceType,
        Instant createdAt,
        boolean read
) {
}
