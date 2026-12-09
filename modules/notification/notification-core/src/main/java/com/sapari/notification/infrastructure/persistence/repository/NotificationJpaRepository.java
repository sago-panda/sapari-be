package com.sapari.notification.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.NotificationEntity;
import com.sapari.notification.infrastructure.persistence.entity.NotificationId;

public interface NotificationJpaRepository extends JpaRepository<NotificationEntity, NotificationId> {

    /** 커서 인덱스 (user_id, created_at DESC, id DESC) 의 순서와 같은 정렬이다. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM notification_schema.notifications
            WHERE user_id = :userId
              AND (created_at, id) < (:upperCreatedAt, :upperId)
              AND created_at >= :lowerBound
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
            """)
    List<NotificationEntity> findPage(@Param("userId") UUID userId, @Param("upperCreatedAt") Instant upperCreatedAt,
                                      @Param("upperId") UUID upperId, @Param("lowerBound") Instant lowerBound,
                                      @Param("limit") int limit);

    /** 뱃지 — 창 안의 안 읽은 행을 {@code cap} 까지만 센다. 하한은 앱이 계산한 값이라 파티션을 줄인다. */
    @Query(nativeQuery = true, value = """
            SELECT count(*) FROM (
                SELECT 1 FROM notification_schema.notifications
                WHERE user_id = :userId AND is_read = false
                  AND created_at >= :from AND inserted_at > :readThrough
                LIMIT :cap
            ) t
            """)
    int countUnread(@Param("userId") UUID userId, @Param("from") Instant from,
                    @Param("readThrough") Instant readThrough, @Param("cap") int cap);

    /** created_at(파티션 키)으로 그 달 파티션만 건드린다. 실행 계획 테스트가 같은 문장을 EXPLAIN 한다. */
    String MARK_READ_SQL = """
            UPDATE notification_schema.notifications SET is_read = true
            WHERE id = :id AND created_at = :createdAt AND user_id = :userId AND is_read = false
            """;

    @Modifying
    @Query(nativeQuery = true, value = MARK_READ_SQL)
    int markRead(@Param("userId") UUID userId, @Param("id") UUID id, @Param("createdAt") Instant createdAt);
}
