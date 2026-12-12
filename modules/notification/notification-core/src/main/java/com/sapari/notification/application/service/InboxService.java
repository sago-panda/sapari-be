package com.sapari.notification.application.service;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.common.page.CursorPage;
import com.sapari.common.page.PageSupport;
import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.command.ReadNotificationCommand;
import com.sapari.notification.domain.model.InboxEntry;
import com.sapari.notification.domain.model.InboxPosition;
import com.sapari.notification.domain.model.InboxWindow;
import com.sapari.notification.domain.model.ReadMarks;
import com.sapari.notification.domain.repository.InboxRepository;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.view.InboxItemView;
import com.sapari.notification.view.InboxSource;
import com.sapari.notification.view.UnreadCountView;

@Service
@RequiredArgsConstructor
public class InboxService implements InboxUseCase {

    private final InboxRepository inboxRepository;
    private final TimeProvider timeProvider;
    private final InboxProperties inboxProperties;

    /**
     * 첫 페이지는 개인 행의 뱃지 창(3개월)을 하한으로 읽는다 — 하한이 없으면 파티션 전부를 훑는다. 하한 안이
     * 비면 하한 없이 다시 읽는다(오래 알림이 없던 사용자의 알림함이 비어 보이지 않게). 하한 안에서 한 페이지가
     * 안 차면 그 밖에 더 오래된 행이 있을 수 있어 다음 페이지가 있다고 답한다 — 다음 페이지는 커서부터 하한 없이
     * 읽으므로, 마지막에 빈 페이지 하나가 더 올 수 있다.
     */
    @Override
    @Transactional(readOnly = true)
    public CursorPage<InboxItemView> list(InboxQuery query) {
        int size = PageSupport.normalizeSize(query.size());
        Instant now = timeProvider.now();
        List<InboxEntry> rows;
        boolean mayHaveOlder = false;
        if (query.cursor() != null) {
            rows = merged(query.userId(), InboxPosition.decode(query.cursor()), Instant.EPOCH, size + 1);
        } else {
            rows = merged(query.userId(), null, InboxWindow.personalFrom(now), size + 1);
            if (rows.isEmpty()) {
                rows = merged(query.userId(), null, Instant.EPOCH, size + 1);
            } else {
                mayHaveOlder = true;
            }
        }

        boolean hasNext = rows.size() > size || (mayHaveOlder && !rows.isEmpty());
        List<InboxEntry> content = rows.size() > size ? rows.subList(0, size) : rows;
        String nextCursor = hasNext ? content.get(content.size() - 1).position().encode() : null;
        return new CursorPage<>(withReadFlags(query.userId(), content, now), nextCursor, hasNext);
    }

    /** 두 흐름에서 각각 limit 개를 읽어 합치고 앞의 limit 개를 남긴다(k-way merge). */
    private List<InboxEntry> merged(UUID userId, InboxPosition after, Instant lowerBound, int limit) {
        List<InboxEntry> personal = inboxRepository.findPersonal(userId, upperBound(after, InboxSource.PERSONAL),
                lowerBound, limit);
        List<InboxEntry> broadcasts = inboxRepository.findBroadcasts(userId, upperBound(after, InboxSource.BROADCAST),
                lowerBound, limit);
        return Stream.concat(personal.stream(), broadcasts.stream())
                .sorted(Comparator.comparing(InboxEntry::position, InboxPosition.NEWEST_FIRST))
                .limit(limit)
                .toList();
    }

    private static InboxPosition upperBound(InboxPosition after, InboxSource flow) {
        return after == null ? InboxPosition.firstPage(flow) : after.upperBoundFor(flow);
    }

    /** 브로드캐스트의 하나씩 읽음은 다른 테이블(broadcast_reads)이라 페이지 단위로 한 번 묻는다. */
    private List<InboxItemView> withReadFlags(UUID userId, List<InboxEntry> content, Instant now) {
        if (content.isEmpty()) {
            return List.of();
        }
        ReadMarks marks = inboxRepository.findReadMarks(userId);
        Set<UUID> readBroadcasts = inboxRepository.findReadBroadcastIds(userId, content.stream()
                .filter(entry -> entry.source() == InboxSource.BROADCAST)
                .map(InboxEntry::id)
                .toList());
        return content.stream()
                .map(entry -> entry.source() == InboxSource.BROADCAST && readBroadcasts.contains(entry.id())
                        ? entry.asReadIndividually() : entry)
                .map(entry -> toView(entry, entry.isRead(marks, now)))
                .toList();
    }

    private static InboxItemView toView(InboxEntry entry, boolean read) {
        return new InboxItemView(entry.source(), entry.id(), entry.type(), entry.title(), entry.message(),
                entry.referenceId(), entry.referenceType(), entry.createdAt(), read);
    }

    /** 뱃지 상한 — 화면은 "99+". */
    static final int BADGE_CAP = 100;

    /**
     * 목록의 행마다 읽음 표시(InboxEntry.isRead)와 같은 기준을 SQL 로 센다: 창 안 · 하나씩 안 읽음 · 워터마크 뒤에
     * 들어옴. 워터마크가 없으면 에포크를 넘긴다 — null 과 비교하면 아무 행도 안 남는다.
     */
    @Override
    @Transactional(readOnly = true)
    public UnreadCountView unreadCount(UUID userId) {
        Instant now = timeProvider.now();
        ReadMarks marks = inboxRepository.findReadMarks(userId);
        int personal = inboxRepository.countUnreadPersonal(userId, InboxWindow.personalFrom(now),
                orEpoch(marks.personalReadThrough()), BADGE_CAP);
        int broadcasts = inboxRepository.countUnreadBroadcasts(userId, InboxWindow.broadcastFrom(now),
                orEpoch(marks.broadcastsReadThrough()), BADGE_CAP);
        return new UnreadCountView(Math.min(personal + broadcasts, BADGE_CAP));
    }

    @Override
    @Transactional
    public void read(ReadNotificationCommand command) {
        if (command.source() == InboxSource.PERSONAL) {
            inboxRepository.markPersonalRead(command.userId(), command.id(), command.createdAt());
        } else {
            inboxRepository.markBroadcastRead(command.userId(), command.id(), command.createdAt());
        }
    }

    @Override
    @Transactional
    public void readAll(UUID userId) {
        inboxRepository.markAllRead(userId, inboxProperties.personalReadDelta(), inboxProperties.broadcastsReadDelta());
    }

    private static Instant orEpoch(Instant instant) {
        return instant == null ? Instant.EPOCH : instant;
    }
}
