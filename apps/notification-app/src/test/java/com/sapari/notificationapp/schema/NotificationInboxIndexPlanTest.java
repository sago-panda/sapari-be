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

    /** 뱃지의 7일 창 하한 대신 쓰는 표본 안의 시각 — 이번 달 시작 + 38,880초(10.8시간). */
    static final String WINDOW_FROM =
            "(date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + interval '38880 seconds'";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static JdbcTemplate jdbc;
    static UUID someUser;
    static UUID heavyUser;
    static UUID badgeUser;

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
        // 브로드캐스트: 방 20,000개 × 2행을 이번 달 시작부터 1초 간격으로 흩는다(약 11시간). 창(WINDOW_FROM)
        // 안에는 뒤쪽 약 1,100행이 든다.
        jdbc.execute("CREATE TABLE public.rooms AS SELECT gen_random_uuid() AS id, r FROM generate_series(1, 20000) r");
        jdbc.execute("""
                INSERT INTO notification_schema.notification_broadcasts
                    (source_event_id, type, audience_kind, audience_ref, title, message, created_at, audience_until)
                SELECT gen_random_uuid(), 'LIVE_STARTING', 'LIVE_ROOM', rooms.id, 't', 'm',
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + (rooms.r * 2 + k) * interval '1 second',
                       (date_trunc('month', now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') + interval '1 day'
                FROM public.rooms CROSS JOIN generate_series(0, 1) k
                """);
        // 뱃지 사용자: 방 1,000개(20개마다 하나)를 구독. 그중 창 안에 든 방은 r = 19,440 … 20,000 의 29개 → 뱃지 58건.
        badgeUser = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, version)
                SELECT id, ?, now() - r * interval '1 minute', 1 FROM public.rooms WHERE r % 20 = 0
                """, badgeUser);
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
        String plan = explain("""
                SELECT audience_ref, audience_until, revoked_at, inserted_at
                FROM notification_schema.notification_broadcasts
                WHERE audience_kind = 'LIVE_ROOM' AND created_at >= """ + WINDOW_FROM);

        assertThat(plan).contains("Index Only Scan").contains("Heap Fetches: 0");
    }

    /**
     * 뱃지 조인은 <b>브로드캐스트 쪽(창 안 행)에서 출발해</b> 내 방 목록을 해시로 맞춘다 — 그래서 비용이 내 방 수가
     * 아니라 창 안 행 수에 묶인다. 해시로 만드는 쪽(Hash 노드 아래)이 live_audiences 인지를 단언한다.
     * audience_ref 가 문자열이면 조인에 캐스트가 필요하고, 캐스트를 room_id 쪽에 걸면 출발이 내 방 쪽으로
     * 뒤집힌다(리뷰어 실측) — 그래서 audience_ref 는 uuid 다.
     *
     * <p>줄인 질의다 — 노출 조건(revoked_at·audience_until)과 broadcast_reads 반조인이 없다. 운영 뱃지 질의의 출발
     * 쪽을 고정한 것이 아니고, 조건을 다 붙인 질의는 따로 잰다.
     */
    @Test
    void 뱃지는_창_안_브로드캐스트에서_출발해_내_방을_해시로_맞춘다() {
        String badge = """
                SELECT count(*) FROM (
                    SELECT 1 FROM notification_schema.notification_broadcasts b
                    JOIN notification_schema.live_audiences a ON a.room_id = b.audience_ref
                    WHERE a.user_id = ? AND b.audience_kind = 'LIVE_ROOM' AND b.created_at >= """ + WINDOW_FROM + """
                    LIMIT 100
                ) t
                """;

        String plan = explain(badge, badgeUser);
        Long count = jdbc.queryForObject(badge, Long.class, badgeUser);

        assertThat(plan).contains("Hash Join");
        String hashed = plan.substring(plan.indexOf("->  Hash  "));
        String probe = plan.substring(plan.indexOf("Hash Join"), plan.indexOf("->  Hash  "));
        assertThat(probe).contains("notification_broadcasts").doesNotContain("live_audiences");
        assertThat(hashed).contains("live_audiences").doesNotContain("notification_broadcasts");
        assertThat(count).isEqualTo(58L);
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
