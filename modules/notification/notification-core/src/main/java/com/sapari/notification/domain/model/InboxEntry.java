package com.sapari.notification.domain.model;

import java.time.Instant;
import java.util.UUID;

import com.sapari.notification.view.InboxSource;

/**
 * 알림함 한 줄의 원자료. {@code readIndividually} 는 하나씩 읽은 표시(개인 행의 is_read · 브로드캐스트의
 * broadcast_reads 행)이고, 화면의 읽음은 여기에 워터마크·기간 창을 더해 정한다.
 */
public record InboxEntry(
        InboxSource source,
        UUID id,
        String type,
        String title,
        String message,
        UUID referenceId,
        String referenceType,
        Instant createdAt,
        Instant insertedAt,
        boolean readIndividually
) {

    /** 뱃지와 같은 기준 — 하나씩 읽음, 워터마크까지 들어온 행, 뱃지 창 밖. */
    public boolean isRead(ReadMarks marks, Instant now) {
        Instant readThrough = marks.readThrough(source);
        Instant windowFrom = source == InboxSource.PERSONAL
                ? InboxWindow.personalFrom(now) : InboxWindow.broadcastFrom(now);
        return readIndividually
                || (readThrough != null && !insertedAt.isAfter(readThrough))
                || createdAt.isBefore(windowFrom);
    }

    public InboxEntry asReadIndividually() {
        return new InboxEntry(source, id, type, title, message, referenceId, referenceType, createdAt, insertedAt, true);
    }

    public InboxPosition position() {
        return new InboxPosition(createdAt, source, id);
    }
}
