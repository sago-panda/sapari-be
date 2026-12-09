package com.sapari.notification.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.sapari.notification.domain.model.InboxEntry;
import com.sapari.notification.domain.model.InboxPosition;
import com.sapari.notification.domain.model.ReadMarks;

public interface InboxRepository {

    /**
     * 개인 알림을 {@code (created_at, id) < upper} 이고 {@code created_at >= lowerBound} 인 것 중 최신 {@code limit} 개.
     * 하한이 없으면 에포크를 준다.
     */
    List<InboxEntry> findPersonal(UUID userId, InboxPosition upper, Instant lowerBound, int limit);

    /** 내가 볼 수 있는 브로드캐스트. 상한·하한은 {@link #findPersonal} 과 같다. */
    List<InboxEntry> findBroadcasts(UUID userId, InboxPosition upper, Instant lowerBound, int limit);

    ReadMarks findReadMarks(UUID userId);

    /** {@code broadcastIds} 중 하나씩 읽은 것. */
    Set<UUID> findReadBroadcastIds(UUID userId, Collection<UUID> broadcastIds);
}
