package com.sapari.notification.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.sapari.notification.domain.model.NewFanoutPlan;

public interface FanoutPlanRepository {

    /** 계획 행을 쓴다. 같은 plan_id 가 있으면 쓰지 않고 false — 커밋 안 된 같은 행이 있으면 그 끝을 기다린다. */
    boolean insertPlanIfAbsent(NewFanoutPlan plan);

    /** PREPARED 계획을 ACTIVE 로 바꾸고 마감을 고친다. 커밋 안 된 행은 보지 못하고 기다리지도 않는다(0행). */
    boolean activatePrepared(UUID planId, Instant deadline);

    /** PREPARED·ACTIVE 인 계획만 CANCELLED 로 바꾼다. */
    void cancelUnfinished(UUID planId);

    /** 아직 무효가 아닌 브로드캐스트에 revoked_at 을 쓴다. created_at 으로 그 달 파티션만 찾는다. */
    void revokeBroadcast(UUID sourceEventId, Instant createdAt, Instant revokedAt);

    /** {@link #insertLiveBroadcast} 와 같되 같은 (source_event_id, created_at) 이 있으면 쓰지 않는다. */
    void insertLiveBroadcastIfAbsent(UUID sourceEventId, String type, UUID roomId, String title, String message,
                                     Instant createdAt, Instant audienceUntil);

    /**
     * 라이브 방의 브로드캐스트를 쓴다. 평범한 INSERT 라 같은 (source_event_id, created_at) 이 있으면 실패한다 —
     * 부르는 쪽이 계획 행 게이트를 먼저 지난다.
     */
    void insertLiveBroadcast(UUID sourceEventId, String type, UUID roomId, String title, String message,
                             Instant createdAt, Instant audienceUntil);

    /** 묶음 하나를 쓴다. 같은 (plan_id, batch_no) 가 있으면 실패한다 — 겹친 준비가 남긴 구간을 덮지 않게. */
    void insertPendingBatch(UUID planId, int batchNo, UUID fromUserId, UUID toUserId);

    /**
     * 그 방의 구독 중인 사용자를 user_id 순으로 볼 때 {@code fromUserId} 이상에서 {@code size} 명을 건너뛴 다음
     * 사용자 — 크기 {@code size} 인 구간 [from, 그 사용자) 의 끝. 남은 사람이 size 명 이하면 비어 있다.
     */
    Optional<UUID> nextLiveBoundary(UUID roomId, UUID fromUserId, int size);
}
