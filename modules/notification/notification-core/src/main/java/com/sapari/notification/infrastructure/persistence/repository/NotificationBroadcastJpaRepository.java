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
     * findPage 의 SQL. <b>내 방에서 출발한다</b> — 구독한 적 있는 방(묘비 포함, ix_live_audiences_user)마다
     * (audience_kind, audience_ref, created_at DESC) 인덱스를 따라 노출 조건을 통과한 행을 limit 개까지 읽고,
     * 마케팅 흐름(창 인덱스)과 합쳐 다시 limit 개로 자른다. 비용은 내 방 수에 비례하고 창 안 전체 브로드캐스트
     * 수와는 무관하다. 브로드캐스트 쪽에서 출발하면 창 안 행마다 구독을 확인하고, (created_at, id) 순서를 받칠
     * 인덱스가 없어 파티션을 순차로 읽고 정렬한다(InboxBroadcastPagePlanTest).
     *
     * <p>노출 조건은 방마다 자르기 전에 건다 — 자른 뒤에 걸면 안 보이는 행이 자리를 차지해 보일 행이 밀려난다.
     * {@code created_at <= :upperCreatedAt} 은 행 비교와 겹치지만 인덱스 조건으로 쓰이게 따로 둔다.
     * 실행 계획 테스트가 같은 문장을 EXPLAIN 한다.
     */
    String PAGE_SQL = """
            SELECT * FROM (
                (SELECT b.* FROM notification_schema.live_audiences a
                 CROSS JOIN LATERAL (
                     SELECT bb.* FROM notification_schema.notification_broadcasts bb
                     WHERE bb.audience_kind = 'LIVE_ROOM' AND bb.audience_ref = a.room_id
                       AND bb.created_at <= :upperCreatedAt
                       AND (bb.created_at, bb.id) < (:upperCreatedAt, :upperId)
                       AND bb.created_at >= :lowerBound
                       AND bb.revoked_at IS NULL
                       AND a.subscribed_at <= bb.audience_until
                       AND (a.unsubscribed_at IS NULL OR a.unsubscribed_at > bb.created_at)
                     ORDER BY bb.created_at DESC, bb.id DESC
                     LIMIT :limit
                 ) b
                 WHERE a.user_id = :userId)
                UNION ALL
                (SELECT b.* FROM notification_schema.notification_broadcasts b
                 WHERE b.audience_kind = 'ALL_MARKETING'
                   AND b.created_at <= :upperCreatedAt
                   AND (b.created_at, b.id) < (:upperCreatedAt, :upperId)
                   AND b.created_at >= :lowerBound
                   AND b.revoked_at IS NULL
                   AND b.created_at >= (SELECT s.marketing_consented_at FROM notification_schema.notification_settings s
                                        WHERE s.user_id = :userId)
                 ORDER BY b.created_at DESC, b.id DESC
                 LIMIT :limit)
            ) page
            ORDER BY page.created_at DESC, page.id DESC
            LIMIT :limit
            """;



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
    @Query(nativeQuery = true, value = PAGE_SQL)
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

    /**
     * 있는 브로드캐스트만 읽음 행을 남긴다 — 아무 id 로나 행을 쌓지 못하게. 확인하는 것은 <b>존재</b>이지 노출이
     * 아니다: 내가 못 보는 브로드캐스트에도 행을 만들 수 있다. 내용은 새지 않고(목록과 뱃지가 노출 조건을 다시
     * 본다) 행 수는 실재 브로드캐스트 수로 묶인다. created_at(파티션 키)으로 그 달 파티션만 찾는다.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.broadcast_reads (user_id, broadcast_id)
            SELECT :userId, :id
            WHERE EXISTS (SELECT 1 FROM notification_schema.notification_broadcasts
                          WHERE id = :id AND created_at = :createdAt)
            ON CONFLICT (user_id, broadcast_id) DO NOTHING
            """)
    int markRead(@Param("userId") UUID userId, @Param("id") UUID id, @Param("createdAt") Instant createdAt);

    /**
     * 라이브 방 브로드캐스트. inserted_at 은 DEFAULT now()(이 트랜잭션의 시작 시각)로 둔다 — δ_b 가 그 값을
     * 전제한다. reference 는 방이다(딥링크).
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.notification_broadcasts
                (source_event_id, type, audience_kind, audience_ref, title, message, reference_id, reference_type,
                 created_at, audience_until)
            VALUES (:sourceEventId, :type, 'LIVE_ROOM', :roomId, :title, :message, :roomId, 'LIVE_ROOM',
                    :createdAt, :audienceUntil)
            """)
    int insertLive(@Param("sourceEventId") UUID sourceEventId, @Param("type") String type,
                   @Param("roomId") UUID roomId, @Param("title") String title, @Param("message") String message,
                   @Param("createdAt") Instant createdAt, @Param("audienceUntil") Instant audienceUntil);

    /** {@link #insertLive} 와 같되 이벤트 재배달로 같은 행이 다시 오면 쓰지 않는다. */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.notification_broadcasts
                (source_event_id, type, audience_kind, audience_ref, title, message, reference_id, reference_type,
                 created_at, audience_until)
            VALUES (:sourceEventId, :type, 'LIVE_ROOM', :roomId, :title, :message, :roomId, 'LIVE_ROOM',
                    :createdAt, :audienceUntil)
            ON CONFLICT (source_event_id, created_at) DO NOTHING
            """)
    int insertLiveIfAbsent(@Param("sourceEventId") UUID sourceEventId, @Param("type") String type,
                           @Param("roomId") UUID roomId, @Param("title") String title,
                           @Param("message") String message, @Param("createdAt") Instant createdAt,
                           @Param("audienceUntil") Instant audienceUntil);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE notification_schema.notification_broadcasts SET revoked_at = :revokedAt
            WHERE source_event_id = :sourceEventId AND created_at = :createdAt AND revoked_at IS NULL
            """)
    int revoke(@Param("sourceEventId") UUID sourceEventId, @Param("createdAt") Instant createdAt,
               @Param("revokedAt") Instant revokedAt);
}
