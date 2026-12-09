package com.sapari.notification.domain.model;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 뱃지가 세는 창(자리값). 창 밖의 행은 뱃지에 없으므로 목록에서도 읽음으로 표시한다 — 둘이 같은 기준이어야
 * "뱃지는 0 인데 목록엔 안 읽음" 이 생기지 않는다. 개인 행의 창은 알림함 첫 페이지의 하한이기도 하다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class InboxWindow {

    static final int PERSONAL_MONTHS = 3;
    static final Duration BROADCAST = Duration.ofDays(7);

    /** 지금으로부터 3개월(UTC 달력). */
    public static Instant personalFrom(Instant now) {
        return now.atZone(ZoneOffset.UTC).minusMonths(PERSONAL_MONTHS).toInstant();
    }

    public static Instant broadcastFrom(Instant now) {
        return now.minus(BROADCAST);
    }
}
