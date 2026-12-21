package com.sapari.notification.domain.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.sapari.notification.domain.model.ActivePlan;
import com.sapari.notification.domain.model.FanoutLane;
import com.sapari.notification.domain.model.LeasedBatch;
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

    /**
     * 계획 대상 수 — FANOUT 은 그 방을 구독 중인 사람, CAMPAIGN 은 마케팅 동의자. 진행기가 계획을 처음 볼 때 한 번
     * 센다.
     */
    long countAudience(FanoutLane lane, UUID audienceRef);

    /** {@link #nextLiveBoundary} 를 레인의 대상으로 — CAMPAIGN 은 마케팅 동의자를 user_id 순으로 본다. */
    Optional<UUID> nextBoundary(FanoutLane lane, UUID audienceRef, UUID fromUserId, int size);

    /** ACTIVE 이고 마감 전인 계획. PREPARED 는 넣지 않는다 — 묶음이 PENDING 이어도 방이 아직 시작 전이다. */
    List<ActivePlan> findActivePlans(Instant now);

    /**
     * 꺼낼 수 있는 묶음 번호(PENDING, 또는 리스가 끝난 PUBLISHED)를 번호 순으로 limit 개. 리스 조건은 빼면 안 된다 —
     * 리스 중이거나 펼친 묶음은 낮은 번호에 쌓이므로 LIMIT 이 그것으로 차서 아무것도 꺼내지 못한다.
     *
     * <p>같은 조건이 {@link #lease} 에도 있고 각자 다른 이유로 필요하다(여기: LIMIT 을 꺼낼 수 있는 후보로 채운다 /
     * 저기: 겹친 리더를 막는다). 한쪽을 지워도 진행기 회차의 결과는 다른 쪽이 지켜 주므로, 테스트는 둘을 따로 잰다.
     */
    List<Integer> findPickableBatchNos(UUID planId, int limit);

    /**
     * 조건부로 리스를 잡는다 — 그 사이 다른 리더가 먼저 잡았으면 비어 있다. 잡으면 attempt 를 올린다.
     *
     * <p>리스 시각은 DB 시계(now())다. 진행기가 쓰고 펼치는 쪽이 늘리고 진행기가 다시 비교하는 값이라, 쓰는 주체가
     * 여럿이어도 시계는 하나여야 한다.
     */
    Optional<LeasedBatch> lease(UUID planId, int batchNo, Duration lease);

    /**
     * 미리 만들지 않은 계획의 다음 묶음을 만들 차례를 잡는다 — 계획 행을 FOR UPDATE 로 잠그고 next_batch_no 와
     * 앞 묶음의 끝(첫 묶음이면 비어 있다)을 돌려준다. 묶음이 다 있으면(next_batch_no NULL) 비어 있다.
     */
    Optional<NextBatchSlot> lockNextBatchSlot(UUID planId);

    /** 리스를 잡은 상태(PUBLISHED, attempt 1)로 묶음을 쓰고 계획의 next_batch_no 를 고친다(null = 다 만들었다). */
    void insertLeasedBatch(UUID planId, int batchNo, UUID fromUserId, UUID toUserId, Duration lease,
                           Integer nextBatchNo);

    /**
     * ACTIVE 계획 중 ⓐ 열린 끝 묶음이 있고 모든 묶음을 펼쳤거나 ⓑ 마감이 지난 것을 DONE 으로 바꾼다.
     */
    List<CompletedPlan> completePlans(Instant now);

    /**
     * @param expired           ⓑ(마감) 로 끝났다
     * @param undispatchedBatches 끝낸 순간 펼치지 못한 묶음 수
     */
    record CompletedPlan(UUID planId, boolean expired, int undispatchedBatches) {
    }

    /**
     * @param previousTo 앞 묶음의 끝. 첫 묶음이면 null
     */
    record NextBatchSlot(int batchNo, UUID previousTo) {
    }
}
