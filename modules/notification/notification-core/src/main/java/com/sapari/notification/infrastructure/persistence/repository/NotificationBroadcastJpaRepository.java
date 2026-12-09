package com.sapari.notification.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.NotificationBroadcastEntity;
import com.sapari.notification.infrastructure.persistence.entity.NotificationId;

public interface NotificationBroadcastJpaRepository extends JpaRepository<NotificationBroadcastEntity, NotificationId> {

    /**
     * 내가 볼 수 있는 브로드캐스트 — 푸시를 받았을 수 있는 사람만 본다.
     * <ul>
     *   <li>라이브: 구독 구간 [subscribed_at, unsubscribed_at) 과 노출 구간 [created_at, audience_until] 이 겹친다.
     *       끝을 서로 다른 컬럼과 비교하는 것이 맞다 — 둘 다 audience_until 로 맞추면 푸시를 받고 끊은 사람이,
     *       둘 다 created_at 으로 맞추면 생긴 뒤 마감 전에 신청한 사람이 사라진다. 구독한 적 있는 방은 묘비까지
     *       본다. audience_until 이 비면 보이지 않는다(과소 노출).</li>
     *   <li>마케팅: 동의 시각이 그 행보다 앞이다. 마케팅을 끄면 동의 시각이 비므로(NotificationSettings.change)
     *       지금 꺼진 사람은 이 조건 하나로 빠진다. 동의 시각은 하나만 남아서 끄고 다시 켜면 그 앞의 것도 안
     *       보인다(과소 노출).</li>
     *   <li>재예약으로 무효가 된 행(revoked_at)은 아무에게도 안 보인다.</li>
     * </ul>
     */
    @Query(nativeQuery = true, value = """
            SELECT b.* FROM notification_schema.notification_broadcasts b
            WHERE (b.created_at, b.id) < (:upperCreatedAt, :upperId)
              AND b.created_at >= :lowerBound
              AND b.revoked_at IS NULL
              AND (
                (b.audience_kind = 'LIVE_ROOM' AND EXISTS (
                    SELECT 1 FROM notification_schema.live_audiences a
                    WHERE a.room_id = b.audience_ref AND a.user_id = :userId
                      AND a.subscribed_at <= b.audience_until
                      AND (a.unsubscribed_at IS NULL OR a.unsubscribed_at > b.created_at)))
                OR (b.audience_kind = 'ALL_MARKETING' AND EXISTS (
                    SELECT 1 FROM notification_schema.notification_settings s
                    WHERE s.user_id = :userId AND s.marketing_consented_at <= b.created_at)))
            ORDER BY b.created_at DESC, b.id DESC
            LIMIT :limit
            """)
    List<NotificationBroadcastEntity> findPage(@Param("userId") UUID userId,
                                               @Param("upperCreatedAt") Instant upperCreatedAt,
                                               @Param("upperId") UUID upperId,
                                               @Param("lowerBound") Instant lowerBound,
                                               @Param("limit") int limit);

    @Query(nativeQuery = true, value = """
            SELECT broadcast_id FROM notification_schema.broadcast_reads
            WHERE user_id = :userId AND broadcast_id IN (:broadcastIds)
            """)
    List<UUID> findReadIds(@Param("userId") UUID userId, @Param("broadcastIds") Collection<UUID> broadcastIds);

    /**
     * 뱃지 — 창 안에서 내가 볼 수 있고(노출 조건은 findPage 와 같다) 안 읽은 브로드캐스트를 {@code cap} 까지만 센다.
     * 라이브 쪽은 평범한 조인이다 — (room_id, user_id) 가 PK 라 행이 불어나지 않는다.
     */
    @Query(nativeQuery = true, value = """
            SELECT count(*) FROM (
                SELECT 1 FROM notification_schema.notification_broadcasts b
                JOIN notification_schema.live_audiences a ON a.room_id = b.audience_ref AND a.user_id = :userId
                WHERE b.audience_kind = 'LIVE_ROOM'
                  AND b.created_at >= :from AND b.revoked_at IS NULL AND b.inserted_at > :readThrough
                  AND a.subscribed_at <= b.audience_until
                  AND (a.unsubscribed_at IS NULL OR a.unsubscribed_at > b.created_at)
                  AND NOT EXISTS (SELECT 1 FROM notification_schema.broadcast_reads r
                                  WHERE r.user_id = :userId AND r.broadcast_id = b.id)
                UNION ALL
                SELECT 1 FROM notification_schema.notification_broadcasts b
                JOIN notification_schema.notification_settings s ON s.user_id = :userId
                WHERE b.audience_kind = 'ALL_MARKETING'
                  AND b.created_at >= :from AND b.revoked_at IS NULL AND b.inserted_at > :readThrough
                  AND s.marketing_consented_at <= b.created_at
                  AND NOT EXISTS (SELECT 1 FROM notification_schema.broadcast_reads r
                                  WHERE r.user_id = :userId AND r.broadcast_id = b.id)
                LIMIT :cap
            ) t
            """)
    int countUnread(@Param("userId") UUID userId, @Param("from") Instant from,
                    @Param("readThrough") Instant readThrough, @Param("cap") int cap);

    /** 있는 브로드캐스트만 읽음 행을 남긴다 — 아무 id 로나 행을 쌓지 못하게. */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.broadcast_reads (user_id, broadcast_id)
            SELECT :userId, :id
            WHERE EXISTS (SELECT 1 FROM notification_schema.notification_broadcasts WHERE id = :id)
            ON CONFLICT (user_id, broadcast_id) DO NOTHING
            """)
    int markRead(@Param("userId") UUID userId, @Param("id") UUID id);
}
