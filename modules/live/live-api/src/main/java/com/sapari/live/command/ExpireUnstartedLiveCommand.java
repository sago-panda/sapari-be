package com.sapari.live.command;

import java.time.Instant;
import java.util.UUID;

/**
 * @param scheduledBefore 예약 시각이 이 시각 이하인 Scheduled 방만 만료한다 — 후보를 고를 때 쓴 기준을 그대로 넘긴다.
 */
public record ExpireUnstartedLiveCommand(
        UUID roomId,
        Instant scheduledBefore
) {
}
