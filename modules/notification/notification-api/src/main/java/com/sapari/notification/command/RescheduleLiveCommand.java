package com.sapari.notification.command;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 라이브 예약 시각이 바뀌었다(ROOM_RESCHEDULED). 옛 예약 시각의 계획을 취소한다.
 *
 * @param previousScheduledAt 바뀌기 전 예약 시각 — 옛 계획 id 의 재료
 * @param rescheduledAt       봉투 occurredAt — 옛 SOON 브로드캐스트의 revoked_at
 */
public record RescheduleLiveCommand(UUID roomId, Instant previousScheduledAt, Instant rescheduledAt) {

    public RescheduleLiveCommand {
        Objects.requireNonNull(roomId, "roomId");
        Objects.requireNonNull(previousScheduledAt, "previousScheduledAt");
        Objects.requireNonNull(rescheduledAt, "rescheduledAt");
    }
}
