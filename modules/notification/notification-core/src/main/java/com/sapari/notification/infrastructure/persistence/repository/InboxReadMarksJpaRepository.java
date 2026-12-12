package com.sapari.notification.infrastructure.persistence.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.notification.infrastructure.persistence.entity.InboxReadMarksEntity;

public interface InboxReadMarksJpaRepository extends JpaRepository<InboxReadMarksEntity, UUID> {

    /** 워터마크 둘을 DB 시각 기준으로 한 문장에 쓴다 — 쓰는 쪽(inserted_at DEFAULT now())과 같은 시계다. */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO notification_schema.inbox_read_marks
                (user_id, personal_read_through, broadcasts_read_through, updated_at)
            VALUES (:userId, now() - make_interval(secs => :personalDeltaSeconds),
                    now() - make_interval(secs => :broadcastsDeltaSeconds), now())
            ON CONFLICT (user_id) DO UPDATE SET
                personal_read_through = EXCLUDED.personal_read_through,
                broadcasts_read_through = EXCLUDED.broadcasts_read_through,
                updated_at = EXCLUDED.updated_at
            """)
    void markAllRead(@Param("userId") UUID userId, @Param("personalDeltaSeconds") double personalDeltaSeconds,
                     @Param("broadcastsDeltaSeconds") double broadcastsDeltaSeconds);
}
