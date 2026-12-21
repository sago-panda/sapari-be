package com.sapari.notification.command;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** 렌더링된 푸시 페이로드의 검사. FCM 메시지 크기 상한이 4KB 라 넘는 것은 계획으로 만들지 않는다. */
public final class PushPayloads {

    public static final int MAX_BYTES = 4096;

    private PushPayloads() {
    }

    public static String requireWithinLimit(String payload) {
        Objects.requireNonNull(payload, "payload");
        int bytes = payload.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) {
            throw new IllegalArgumentException("푸시 페이로드가 " + bytes + "바이트다(상한 " + MAX_BYTES + ")");
        }
        return payload;
    }
}
