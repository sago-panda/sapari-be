package com.sapari.notification.command;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 라이브 T-10 에 시작 알림을 미리 준비한다(묶음 경계까지).
 *
 * @param scheduledAt 예약 시작 시각 — 계획 id 의 재료라 시작 이벤트가 같은 값을 실어야 같은 계획을 찾는다
 * @param payload     렌더링된 푸시 페이로드(JSON). 4KB 를 넘으면 명령을 만들 수 없다
 */
public record PrepareLiveStartCommand(UUID roomId, Instant scheduledAt, String payload) {

    public PrepareLiveStartCommand {
        Objects.requireNonNull(roomId, "roomId");
        Objects.requireNonNull(scheduledAt, "scheduledAt");
        PushPayloads.requireWithinLimit(payload);
    }
}
