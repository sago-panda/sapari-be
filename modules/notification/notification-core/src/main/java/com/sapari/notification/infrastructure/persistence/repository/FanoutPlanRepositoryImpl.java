package com.sapari.notification.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.sapari.notification.domain.model.NewFanoutPlan;
import com.sapari.notification.domain.repository.FanoutPlanRepository;

@Repository
@RequiredArgsConstructor
public class FanoutPlanRepositoryImpl implements FanoutPlanRepository {

    private final FanoutPlanJpaRepository planJpaRepository;
    private final NotificationBroadcastJpaRepository broadcastJpaRepository;

    @Override
    public boolean insertPlanIfAbsent(NewFanoutPlan plan) {
        return !planJpaRepository.insertIfAbsent(plan.planId(), plan.lane().name(), plan.type(), plan.audienceRef(),
                plan.status().name(), plan.deadline(), plan.payload(), plan.nextBatchNo()).isEmpty();
    }

    @Override
    public boolean activatePrepared(UUID planId, Instant deadline) {
        return planJpaRepository.activatePrepared(planId, deadline) == 1;
    }

    @Override
    public void cancelUnfinished(UUID planId) {
        planJpaRepository.cancelUnfinished(planId);
    }

    @Override
    public void revokeBroadcast(UUID sourceEventId, Instant createdAt, Instant revokedAt) {
        broadcastJpaRepository.revoke(sourceEventId, createdAt, revokedAt);
    }

    @Override
    public void insertLiveBroadcastIfAbsent(UUID sourceEventId, String type, UUID roomId, String title,
                                            String message, Instant createdAt, Instant audienceUntil) {
        broadcastJpaRepository.insertLiveIfAbsent(sourceEventId, type, roomId, title, message, createdAt,
                audienceUntil);
    }

    @Override
    public void insertLiveBroadcast(UUID sourceEventId, String type, UUID roomId, String title, String message,
                                    Instant createdAt, Instant audienceUntil) {
        broadcastJpaRepository.insertLive(sourceEventId, type, roomId, title, message, createdAt, audienceUntil);
    }

    @Override
    public void insertPendingBatch(UUID planId, int batchNo, UUID fromUserId, UUID toUserId) {
        planJpaRepository.insertPendingBatch(planId, batchNo, fromUserId, toUserId);
    }

    @Override
    public Optional<UUID> nextLiveBoundary(UUID roomId, UUID fromUserId, int size) {
        return planJpaRepository.nextLiveBoundary(roomId, fromUserId, size).stream().findFirst();
    }
}
