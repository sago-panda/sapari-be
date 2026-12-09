package com.sapari.notification.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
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
}
