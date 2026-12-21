package com.sapari.notification.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.FanoutPlanEntity;

public interface FanoutPlanJpaRepository extends JpaRepository<FanoutPlanEntity, UUID> {

    /** 0행이면 같은 plan_id 가 이미 있다. 커밋 안 된 같은 행이 있으면 그 트랜잭션이 끝날 때까지 기다린다. */
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.fanout_plans
                (plan_id, lane, type, audience_ref, status, deadline, payload, next_batch_no)
            VALUES (:planId, :lane, :type, :audienceRef, :status, :deadline, CAST(:payload AS jsonb), :nextBatchNo)
            ON CONFLICT (plan_id) DO NOTHING
            RETURNING plan_id
            """)
    List<UUID> insertIfAbsent(@Param("planId") UUID planId, @Param("lane") String lane, @Param("type") String type,
                              @Param("audienceRef") UUID audienceRef, @Param("status") String status,
                              @Param("deadline") Instant deadline, @Param("payload") String payload,
                              @Param("nextBatchNo") Integer nextBatchNo);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.fanout_plans SET status = 'ACTIVE', deadline = :deadline, updated_at = now()
            WHERE plan_id = :planId AND status = 'PREPARED'
            """)
    int activatePrepared(@Param("planId") UUID planId, @Param("deadline") Instant deadline);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.fanout_plans SET status = 'CANCELLED', updated_at = now()
            WHERE plan_id = :planId AND status IN ('PREPARED', 'ACTIVE')
            """)
    int cancelUnfinished(@Param("planId") UUID planId);

    /** 부분 인덱스 ix_live_audiences_active (room_id, user_id) WHERE unsubscribed_at IS NULL 을 따라 읽는다. */
    @Query(nativeQuery = true, value = """
            SELECT user_id FROM notification_schema.live_audiences
            WHERE room_id = :roomId AND unsubscribed_at IS NULL AND user_id >= :fromUserId
            ORDER BY user_id
            OFFSET :size LIMIT 1
            """)
    List<UUID> nextLiveBoundary(@Param("roomId") UUID roomId, @Param("fromUserId") UUID fromUserId,
                                @Param("size") int size);

    /** 평범한 INSERT 다 — ON CONFLICT 를 붙이지 않는다(I16: 겹친 준비가 서로 다른 경계로 구간을 덮어 틈을 만든다). */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.fanout_batches (plan_id, batch_no, from_user_id, to_user_id, status)
            VALUES (:planId, :batchNo, :fromUserId, :toUserId, 'PENDING')
            """)
    int insertPendingBatch(@Param("planId") UUID planId, @Param("batchNo") int batchNo,
                           @Param("fromUserId") UUID fromUserId, @Param("toUserId") UUID toUserId);

    /** 계획마다 펼치기를 마친 묶음 수를 같이 센다. ix_fanout_plans_active 를 따라 읽는다. */
    @Query(nativeQuery = true, value = """
            SELECT p.plan_id, p.lane, p.type, p.audience_ref, p.deadline, CAST(p.payload AS text), p.next_batch_no,
                   (SELECT count(*) FROM notification_schema.fanout_batches b
                    WHERE b.plan_id = p.plan_id AND b.status = 'DISPATCHED')
            FROM notification_schema.fanout_plans p
            WHERE p.status = 'ACTIVE' AND p.deadline > :now
            ORDER BY p.deadline, p.plan_id
            """)
    List<Object[]> findActivePlans(@Param("now") Instant now);

    @Query(nativeQuery = true, value = """
            SELECT batch_no FROM notification_schema.fanout_batches
            WHERE plan_id = :planId
              AND (status = 'PENDING' OR (status = 'PUBLISHED' AND lease_until < now()))
            ORDER BY batch_no
            LIMIT :limit
            """)
    List<Integer> findPickableBatchNos(@Param("planId") UUID planId, @Param("limit") int limit);

    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.fanout_batches
            SET status = 'PUBLISHED', lease_until = now() + make_interval(secs => :leaseSeconds),
                attempt = attempt + 1
            WHERE plan_id = :planId AND batch_no = :batchNo
              AND (status = 'PENDING' OR (status = 'PUBLISHED' AND lease_until < now()))
            RETURNING batch_no, attempt, from_user_id, to_user_id, progress_user_id
            """)
    List<Object[]> lease(@Param("planId") UUID planId, @Param("batchNo") int batchNo,
                         @Param("leaseSeconds") double leaseSeconds);

    /** 펜싱이 없어 리더 둘이 겹칠 수 있다 — 계획 행을 잠가 두 리더가 같은 커서로 경계를 다시 세지 않게 한다. */
    @Query(nativeQuery = true, value = """
            SELECT p.next_batch_no,
                   (SELECT b.to_user_id FROM notification_schema.fanout_batches b
                    WHERE b.plan_id = p.plan_id AND b.batch_no = p.next_batch_no - 1)
            FROM notification_schema.fanout_plans p
            WHERE p.plan_id = :planId AND p.next_batch_no IS NOT NULL
            FOR UPDATE OF p
            """)
    List<Object[]> lockNextBatchSlot(@Param("planId") UUID planId);

    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.fanout_batches
                (plan_id, batch_no, from_user_id, to_user_id, status, lease_until, attempt)
            VALUES (:planId, :batchNo, :fromUserId, :toUserId, 'PUBLISHED',
                    now() + make_interval(secs => :leaseSeconds), 1)
            """)
    int insertLeasedBatch(@Param("planId") UUID planId, @Param("batchNo") int batchNo,
                          @Param("fromUserId") UUID fromUserId, @Param("toUserId") UUID toUserId,
                          @Param("leaseSeconds") double leaseSeconds);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.fanout_plans SET next_batch_no = :nextBatchNo, updated_at = now()
            WHERE plan_id = :planId
            """)
    int updateNextBatchNo(@Param("planId") UUID planId, @Param("nextBatchNo") Integer nextBatchNo);

    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.fanout_plans p SET status = 'DONE', updated_at = now()
            WHERE p.status = 'ACTIVE'
              AND (p.deadline <= :now
                   OR (EXISTS (SELECT 1 FROM notification_schema.fanout_batches b
                               WHERE b.plan_id = p.plan_id AND b.to_user_id IS NULL)
                       AND NOT EXISTS (SELECT 1 FROM notification_schema.fanout_batches b
                                       WHERE b.plan_id = p.plan_id AND b.status <> 'DISPATCHED')))
            RETURNING p.plan_id, p.deadline <= :now,
                      (SELECT count(*) FROM notification_schema.fanout_batches b
                       WHERE b.plan_id = p.plan_id AND b.status <> 'DISPATCHED')
            """)
    List<Object[]> completePlans(@Param("now") Instant now);

    @Query(nativeQuery = true, value = """
            SELECT count(*) FROM notification_schema.live_audiences
            WHERE room_id = :roomId AND unsubscribed_at IS NULL
            """)
    long countLiveAudience(@Param("roomId") UUID roomId);

    /** 마케팅을 끄면 동의 시각을 비우므로(설정 서비스) 동의 시각이 있는 행이 곧 동의자다. */
    @Query(nativeQuery = true, value = """
            SELECT count(*) FROM notification_schema.notification_settings WHERE marketing_consented_at IS NOT NULL
            """)
    long countMarketingAudience();

    @Query(nativeQuery = true, value = """
            SELECT user_id FROM notification_schema.notification_settings
            WHERE marketing_consented_at IS NOT NULL AND user_id >= :fromUserId
            ORDER BY user_id
            OFFSET :size LIMIT 1
            """)
    List<UUID> nextMarketingBoundary(@Param("fromUserId") UUID fromUserId, @Param("size") int size);
}
