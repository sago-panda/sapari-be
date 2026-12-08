package com.sapari.notificationapp.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 알림함 V2 마이그레이션이 세운 파티션 테이블의 동작 — 운영 마이그레이션 파일을 Flyway 로 그대로 돌린 DB 에서 잰다.
 */
@Testcontainers
class NotificationPartitionSchemaTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void 이번_달_알림은_그_달_파티션에_들어간다() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        UUID id = insertNotification(now);

        String partition = jdbc.queryForObject(
                "SELECT tableoid::regclass::text FROM notification_schema.notifications WHERE id = ?",
                String.class, id);
        assertThat(partition).isEqualTo("notification_schema.notifications_%04d%02d"
                .formatted(now.getYear(), now.getMonthValue()));
    }

    @Test
    void 파티션이_없는_달의_알림은_INSERT_가_실패한다() {
        OffsetDateTime farFuture = OffsetDateTime.now(ZoneOffset.UTC).plusYears(2);

        assertThatThrownBy(() -> insertNotification(farFuture))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("no partition of relation");
    }

    @Test
    void 같은_이벤트가_같은_사용자에게_다시_오면_두번째_INSERT_는_0행이다() {
        UUID userId = UUID.randomUUID();
        UUID sourceEventId = UUID.randomUUID();
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

        int first = insertIgnoringDuplicate(userId, sourceEventId, createdAt);
        int second = insertIgnoringDuplicate(userId, sourceEventId, createdAt);

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
    }

    @Test
    void 이번_달_브로드캐스트는_그_달_파티션에_들어가고_같은_이벤트는_한_행이다() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UUID sourceEventId = UUID.randomUUID();

        int first = insertBroadcast(sourceEventId, now);
        int second = insertBroadcast(sourceEventId, now);

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        String partition = jdbc.queryForObject(
                "SELECT tableoid::regclass::text FROM notification_schema.notification_broadcasts WHERE source_event_id = ?",
                String.class, sourceEventId);
        assertThat(partition).isEqualTo("notification_schema.notification_broadcasts_%04d%02d"
                .formatted(now.getYear(), now.getMonthValue()));
    }

    private int insertBroadcast(UUID sourceEventId, OffsetDateTime createdAt) {
        return jdbc.update("""
                INSERT INTO notification_schema.notification_broadcasts
                    (source_event_id, type, audience_kind, audience_ref, title, message, created_at, audience_until)
                VALUES (?, 'LIVE_STARTING', 'LIVE_ROOM', ?, 't', 'm', ?, ?)
                ON CONFLICT DO NOTHING
                """, sourceEventId, UUID.randomUUID().toString(), createdAt, createdAt.plusMinutes(30));
    }

    private int insertIgnoringDuplicate(UUID userId, UUID sourceEventId, OffsetDateTime createdAt) {
        return jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (user_id, source_event_id, type, title, message, created_at)
                VALUES (?, ?, 'ORDER_PAID', 't', 'm', ?)
                ON CONFLICT DO NOTHING
                """, userId, sourceEventId, createdAt);
    }

    private UUID insertNotification(OffsetDateTime createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (id, user_id, source_event_id, type, title, message, created_at)
                VALUES (?, ?, ?, 'ORDER_PAID', 't', 'm', ?)
                """, id, UUID.randomUUID(), UUID.randomUUID(), createdAt);
        return id;
    }
}
