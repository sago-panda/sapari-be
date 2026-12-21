package com.sapari.notification.command;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 라이브가 시작했다(ROOM_STARTED).
 *
 * @param scheduledAt 봉투에 실린 예약 시각 — 준비한 계획을 이 값으로 찾는다. 사본을 읽어 계산하면 재예약보다
 *                    시작이 먼저 도착했을 때 옛 시각으로 엉뚱한 계획을 찾는다
 * @param eventId     봉투 eventId — 브로드캐스트의 source_event_id(재배달 중복 제거)
 * @param startedAt   봉투 occurredAt — 브로드캐스트의 created_at, 만료의 기준
 * @param payload     렌더링된 푸시 페이로드(JSON). 준비 없이 시작했을 때 계획에 쓴다
 */
public record StartLiveCommand(UUID roomId, Instant scheduledAt, UUID eventId, Instant startedAt, String payload,
                               String title, String message) {

    public StartLiveCommand {
        Objects.requireNonNull(roomId, "roomId");
        Objects.requireNonNull(scheduledAt, "scheduledAt");
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(startedAt, "startedAt");
        PushPayloads.requireWithinLimit(payload);
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(message, "message");
    }
}
