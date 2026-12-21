package com.sapari.notification.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.sapari.notification.domain.model.ActivePlan;
import com.sapari.notification.domain.model.FanoutLane;
import com.sapari.notification.domain.model.LeasedBatch;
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

    @Override
    public List<ActivePlan> findActivePlans(Instant now) {
        return planJpaRepository.findActivePlans(now).stream()
                .map(r -> new ActivePlan((UUID) r[0], FanoutLane.valueOf((String) r[1]), (String) r[2], (UUID) r[3],
                        toInstant(r[4]), (String) r[5], r[6] == null ? null : ((Number) r[6]).intValue(),
                        ((Number) r[7]).intValue()))
                .toList();
    }

    @Override
    public List<Integer> findPickableBatchNos(UUID planId, int limit) {
        return planJpaRepository.findPickableBatchNos(planId, limit);
    }

    @Override
    public Optional<LeasedBatch> lease(UUID planId, int batchNo, Duration lease) {
        return planJpaRepository.lease(planId, batchNo, seconds(lease)).stream()
                .map(r -> new LeasedBatch(((Number) r[0]).intValue(), ((Number) r[1]).intValue(), (UUID) r[2],
                        (UUID) r[3], (UUID) r[4]))
                .findFirst();
    }

    private static double seconds(Duration duration) {
        return duration.toMillis() / 1000.0;
    }

    private static Instant toInstant(Object value) {
        return value instanceof java.sql.Timestamp ts ? ts.toInstant() : (Instant) value;
    }

    @Override
    public Optional<NextBatchSlot> lockNextBatchSlot(UUID planId) {
        return planJpaRepository.lockNextBatchSlot(planId).stream()
                .map(r -> new NextBatchSlot(((Number) r[0]).intValue(), (UUID) r[1]))
                .findFirst();
    }

    @Override
    public void insertLeasedBatch(UUID planId, int batchNo, UUID fromUserId, UUID toUserId, Duration lease,
                                  Integer nextBatchNo) {
        planJpaRepository.insertLeasedBatch(planId, batchNo, fromUserId, toUserId, seconds(lease));
        planJpaRepository.updateNextBatchNo(planId, nextBatchNo);
    }

    @Override
    public List<CompletedPlan> completePlans(Instant now) {
        return planJpaRepository.completePlans(now).stream()
                .map(r -> new CompletedPlan((UUID) r[0], (Boolean) r[1], ((Number) r[2]).intValue()))
                .toList();
    }

    @Override
    public long countAudience(FanoutLane lane, UUID audienceRef) {
        return switch (lane) {
            case FANOUT -> planJpaRepository.countLiveAudience(audienceRef);
            case CAMPAIGN -> planJpaRepository.countMarketingAudience();
        };
    }

    @Override
    public Optional<UUID> nextBoundary(FanoutLane lane, UUID audienceRef, UUID fromUserId, int size) {
        List<UUID> next = switch (lane) {
            case FANOUT -> planJpaRepository.nextLiveBoundary(audienceRef, fromUserId, size);
            case CAMPAIGN -> planJpaRepository.nextMarketingBoundary(fromUserId, size);
        };
        return next.stream().findFirst();
    }
}
