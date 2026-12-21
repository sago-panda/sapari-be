package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * 펼치는 쪽에 보내는 묶음 하나. attempt 는 펼치는 쪽 진행 갱신의 조건(CAS)이라 같이 싣는다.
 *
 * @param toUserId       null 이면 끝이 열린 마지막 묶음
 * @param progressUserId 앞 처리자가 마친 위치(null = 처음부터)
 */
public record BatchMessage(UUID planId, int batchNo, int attempt, FanoutLane lane, String type, UUID audienceRef,
                           UUID fromUserId, UUID toUserId, UUID progressUserId, Instant deadline, String payload) {
}
