package com.sapari.notification.command;

import java.util.UUID;

/** {@code cursor} 가 null 이면 첫 페이지. {@code size} 는 정규화 전 값. */
public record InboxQuery(UUID userId, String cursor, Integer size) {
}
