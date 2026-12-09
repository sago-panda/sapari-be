package com.sapari.notification.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.UUID;

import com.sapari.common.page.Cursor;
import com.sapari.common.page.CursorCodec;
import com.sapari.common.page.InvalidCursorException;
import com.sapari.notification.view.InboxSource;

/**
 * 알림함의 한 자리 — 정렬 (created_at, source, id) 내림차순, 같은 시각이면 PERSONAL 이 먼저.
 *
 * <p>커서 코덱이 두 칸(정렬키 · id)이라 정렬키에 created_at(에포크 마이크로초), id 칸에 출처 접두와 id 를 싣는다.
 */
public record InboxPosition(Instant createdAt, InboxSource source, UUID id) {

    /** 내림차순으로 앞에 오는 것이 작다. */
    public static final Comparator<InboxPosition> NEWEST_FIRST = Comparator
            .comparing(InboxPosition::createdAt)
            .thenComparing(position -> position.source() == InboxSource.PERSONAL ? 1 : 0)
            .thenComparing(InboxPosition::id, InboxPosition::compareAsPostgres)
            .reversed();

    /** 행이 하나도 없는 위치 — 첫 페이지의 상한. */
    static final Instant FAR_FUTURE = Instant.parse("9999-12-31T00:00:00Z");

    /** 가장 작은 uuid. 이 id 를 상한으로 주면 그 시각의 행은 하나도 들지 않는다. */
    static final UUID MIN_ID = new UUID(0L, 0L);

    /** 가장 큰 uuid. 버전 니블이 있는 uuid(v4·v7)는 이 값이 될 수 없어 그 시각의 행이 전부 든다. */
    static final UUID MAX_ID = new UUID(-1L, -1L);

    public String encode() {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, createdAt);
        String prefix = source == InboxSource.PERSONAL ? "P_" : "B_";
        return CursorCodec.encode(Long.toString(micros), prefix + id);
    }

    public static InboxPosition decode(String cursor) {
        Cursor decoded = CursorCodec.decode(cursor);
        Instant createdAt = Instant.EPOCH.plus(decoded.sortKeyAsLong(), ChronoUnit.MICROS);
        String id = decoded.id();
        InboxSource source;
        if (id.startsWith("P_")) {
            source = InboxSource.PERSONAL;
        } else if (id.startsWith("B_")) {
            source = InboxSource.BROADCAST;
        } else {
            throw new InvalidCursorException("알림함 커서 출처 접두가 없다");
        }
        try {
            return new InboxPosition(createdAt, source, UUID.fromString(id.substring(2)));
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException("알림함 커서 id 파싱 실패", e);
        }
    }

    /**
     * 이 위치 다음의 행을 한 흐름에서 읽을 때의 상한 {@code (created_at, id) < (upper.createdAt, upper.id)}.
     * 같은 시각에서 PERSONAL 이 BROADCAST 보다 앞이므로, 커서가 BROADCAST 이면 그 시각의 개인 행은 이미 다 나갔고
     * 커서가 PERSONAL 이면 그 시각의 브로드캐스트는 아직 하나도 안 나갔다.
     */
    public InboxPosition upperBoundFor(InboxSource flow) {
        if (flow == source) {
            return this;
        }
        UUID boundary = flow == InboxSource.PERSONAL ? MIN_ID : MAX_ID;
        return new InboxPosition(createdAt, flow, boundary);
    }

    public static InboxPosition firstPage(InboxSource flow) {
        return new InboxPosition(FAR_FUTURE, flow, MAX_ID);
    }

    /** Postgres 의 uuid 비교(바이트 순서, 부호 없음). {@link UUID#compareTo} 는 부호 있는 long 비교라 다르다. */
    static int compareAsPostgres(UUID a, UUID b) {
        int high = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return high != 0 ? high : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }
}
