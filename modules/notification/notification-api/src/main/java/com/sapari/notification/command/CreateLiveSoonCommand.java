package com.sapari.notification.command;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 라이브 T-10 의 "곧 시작" 알림. 계획과 알림함 브로드캐스트를 같이 만든다.
 *
 * @param payload 렌더링된 푸시 페이로드(JSON). 4KB 를 넘으면 명령을 만들 수 없다
 * @param title   알림함 제목
 * @param message 알림함 본문
 */
public record CreateLiveSoonCommand(UUID roomId, Instant scheduledAt, String payload, String title, String message) {

    public CreateLiveSoonCommand {
        Objects.requireNonNull(roomId, "roomId");
        Objects.requireNonNull(scheduledAt, "scheduledAt");
        PushPayloads.requireWithinLimit(payload);
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(message, "message");
    }
}
