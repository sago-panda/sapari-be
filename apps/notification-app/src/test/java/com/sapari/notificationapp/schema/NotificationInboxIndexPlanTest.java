package com.sapari.notificationapp.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 알림함이 기대는 인덱스 둘을 실행 계획으로 고정한다.
 *
 * <p>표본: 사용자 300명 × 40행 + 행이 많은 사용자 1명 × 5,000행, 전부 이번 달(UTC — 파티션 경계가 UTC 다)
 * 파티션, 행의 1/4 이 안 읽음. ANALYZE·VACUUM 뒤에 잰다. 커서 조회는 행이 많은 사용자로 잰다 — 40행이면 정렬이
 * 더 싸서 플래너가 Sort 를 고르고(실측), 그건 결함이 아니다. 앞으로의 달 파티션은 비어 있어(0페이지) Seq Scan 이
 * 계획에 남으므로 그 노드는 단언하지 않는다. 절대 buffers 값도 이 표본의 것이라 단언하지 않는다.
 */
@Testcontainers
class NotificationInboxIndexPlanTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static JdbcTemplate jdbc;
    static UUID someUser;
    static UUID heavyUser;

    @BeforeAll
    static void seed() {
        DataSource dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
                INSERT INTO notification_schema.notifications
                    (user_id, source_event_id, type, title, message, is_read, created_at)
                SELECT u.id, gen_random_uuid(), 'ORDER_PAID', 't', 'm', (n % 4 <> 0),
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + n * interval '1 minute'
                FROM (SELECT gen_random_uuid() AS id FROM generate_series(1, 300)) u
                CROSS JOIN generate_series(1, 40) n
                """);
        heavyUser = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (user_id, source_event_id, type, title, message, is_read, created_at)
                SELECT ?, gen_random_uuid(), 'ORDER_PAID', 't', 'm', true,
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + n * interval '1 second'
                FROM generate_series(1, 5000) n
                """, heavyUser);
        // 브로드캐스트: 방 2,000개 × 2행을 이번 달 첫 시간대에 흩는다.
        jdbc.execute("""
                INSERT INTO notification_schema.notification_broadcasts
                    (source_event_id, type, audience_kind, audience_ref, title, message, created_at, audience_until)
                SELECT gen_random_uuid(), 'LIVE_STARTING', 'LIVE_ROOM', 'room-' || r, 't', 'm',
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + (r * 2 + k) * interval '1 second',
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + interval '1 day'
                FROM generate_series(1, 2000) r CROSS JOIN generate_series(0, 1) k
                """);
        // 라이브 구독 사본: 사용자 300명 × 방 30개, 그중 1/5 은 구독을 끊은 묘비 행.
        jdbc.execute("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, unsubscribed_at, version)
                SELECT gen_random_uuid(), u.user_id, now() - r * interval '1 hour',
                       CASE WHEN r % 5 = 0 THEN now() ELSE NULL END, 1
                FROM (SELECT DISTINCT user_id FROM notification_schema.notifications) u
                CROSS JOIN generate_series(1, 30) r
                """);
        jdbc.execute("VACUUM ANALYZE notification_schema.live_audiences");
        jdbc.execute("VACUUM ANALYZE notification_schema.notifications");
        jdbc.execute("VACUUM ANALYZE notification_schema.notification_broadcasts");
        someUser = jdbc.queryForObject(
                "SELECT user_id FROM notification_schema.notifications WHERE user_id <> ? LIMIT 1", UUID.class, heavyUser);
    }

    @Test
    void 알림함_한_페이지는_정렬_없이_커서_인덱스로_읽는다() {
        String plan = explain("""
                SELECT id, created_at FROM notification_schema.notifications
                WHERE user_id = ? AND created_at >= ?
                ORDER BY created_at DESC, id DESC
                LIMIT 20
                """, heavyUser, monthsAgo(3));

        assertThat(plan).contains("_user_id_created_at_id_idx").doesNotContain("Sort");
    }

    @Test
    void 안_읽은_수는_힙을_읽지_않는다() {
        String plan = explain("""
                SELECT count(*) FROM (
                    SELECT 1 FROM notification_schema.notifications
                    WHERE user_id = ? AND is_read = false AND created_at >= ? AND inserted_at > ?
                    LIMIT 100
                ) t
                """, someUser, monthsAgo(3), Timestamp.from(Instant.EPOCH));

        assertThat(plan).contains("Index Only Scan").contains("Heap Fetches: 0");
    }

    @Test
    void 뱃지의_브로드캐스트_창은_힙을_읽지_않는다() {
        // 창 하한을 이번 달 시작 + 1시간으로 둔다 — 표본 4,000행 중 뒤쪽 일부만 창 안에 든다.
        String plan = explain("""
                SELECT audience_ref, audience_until, revoked_at, inserted_at
                FROM notification_schema.notification_broadcasts
                WHERE audience_kind = 'LIVE_ROOM'
                  AND created_at >= (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + interval '1 hour'
                """);

        assertThat(plan).contains("Index Only Scan").contains("Heap Fetches: 0");
    }

    @Test
    void 내가_구독한_적_있는_방은_묘비까지_힙_없이_찾는다() {
        String plan = explain("""
                SELECT room_id, unsubscribed_at FROM notification_schema.live_audiences
                WHERE user_id = ?
                ORDER BY subscribed_at DESC
                """, someUser);
        Long rooms = jdbc.queryForObject(
                "SELECT count(*) FROM notification_schema.live_audiences WHERE user_id = ?", Long.class, someUser);

        assertThat(plan).contains("Index Only Scan").contains("Heap Fetches: 0").doesNotContain("Sort");
        assertThat(rooms).isEqualTo(30L);
    }

    private static Timestamp monthsAgo(int months) {
        return Timestamp.from(Instant.now().minus(months * 31L, ChronoUnit.DAYS));
    }

    private static String explain(String sql, Object... args) {
        List<String> lines = jdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS) " + sql, String.class, args);
        return String.join("\n", lines);
    }
}
