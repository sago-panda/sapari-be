package com.sapari.notification.domain.model;

import java.time.Instant;

import com.sapari.notification.view.InboxSource;

/**
 * "전체 읽음" 워터마크 둘. 그 시각까지 <b>들어온</b>(inserted_at) 행을 읽은 것으로 본다 — created_at 은 이벤트
 * 시각이라 늦게 들어온 행을 워터마크가 삼킨다. null 은 한 번도 누르지 않음.
 */
public record ReadMarks(Instant personalReadThrough, Instant broadcastsReadThrough) {

    public static final ReadMarks NONE = new ReadMarks(null, null);

    Instant readThrough(InboxSource source) {
        return source == InboxSource.PERSONAL
                ? personalReadThrough : broadcastsReadThrough;
    }
}
