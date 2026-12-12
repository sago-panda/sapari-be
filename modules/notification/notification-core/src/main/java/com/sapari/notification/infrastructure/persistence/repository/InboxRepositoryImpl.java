package com.sapari.notification.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.sapari.notification.domain.model.InboxEntry;
import com.sapari.notification.domain.model.InboxPosition;
import com.sapari.notification.domain.model.ReadMarks;
import com.sapari.notification.domain.repository.InboxRepository;
import com.sapari.notification.infrastructure.persistence.mapper.InboxEntryMapper;

@Repository
@RequiredArgsConstructor
public class InboxRepositoryImpl implements InboxRepository {

    private final NotificationJpaRepository notificationJpaRepository;
    private final NotificationBroadcastJpaRepository broadcastJpaRepository;
    private final InboxReadMarksJpaRepository readMarksJpaRepository;
    private final InboxEntryMapper mapper;

    @Override
    public List<InboxEntry> findPersonal(UUID userId, InboxPosition upper, Instant lowerBound, int limit) {
        return notificationJpaRepository.findPage(userId, upper.createdAt(), upper.id(), lowerBound, limit).stream()
                .map(mapper::fromPersonal)
                .toList();
    }

    @Override
    public List<InboxEntry> findBroadcasts(UUID userId, InboxPosition upper, Instant lowerBound, int limit) {
        return broadcastJpaRepository.findPage(userId, upper.createdAt(), upper.id(), lowerBound, limit).stream()
                .map(mapper::fromBroadcast)
                .toList();
    }

    @Override
    public ReadMarks findReadMarks(UUID userId) {
        return readMarksJpaRepository.findById(userId).map(mapper::toReadMarks).orElse(ReadMarks.NONE);
    }

    @Override
    public Set<UUID> findReadBroadcastIds(UUID userId, Collection<UUID> broadcastIds) {
        if (broadcastIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(broadcastJpaRepository.findReadIds(userId, broadcastIds));
    }

    @Override
    public int countUnreadPersonal(UUID userId, Instant from, Instant readThrough, int cap) {
        return notificationJpaRepository.countUnread(userId, from, readThrough, cap);
    }

    @Override
    public int countUnreadBroadcasts(UUID userId, Instant from, Instant readThrough, int cap) {
        return broadcastJpaRepository.countUnread(userId, from, readThrough, cap);
    }

    @Override
    public void markPersonalRead(UUID userId, UUID id, Instant createdAt) {
        notificationJpaRepository.markRead(userId, id, createdAt);
    }

    @Override
    public void markBroadcastRead(UUID userId, UUID id, Instant createdAt) {
        broadcastJpaRepository.markRead(userId, id, createdAt);
    }

    @Override
    public void markAllRead(UUID userId, Duration personalDelta, Duration broadcastsDelta) {
        readMarksJpaRepository.markAllRead(userId, personalDelta.toNanos() / 1e9, broadcastsDelta.toNanos() / 1e9);
    }
}
