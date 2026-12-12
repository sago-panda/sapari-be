package com.sapari.notification.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.sapari.notification.infrastructure.persistence.repository.NotificationBroadcastJpaRepository;
import com.sapari.notification.infrastructure.persistence.repository.NotificationJpaRepository;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.support.InboxFixtures;

/**
 * 알림함 질의의 실행 계획.
 *
 * <p>브로드캐스트 흐름은 <b>내 방에서 출발해</b> 방마다 (audience_kind, audience_ref, created_at DESC) 인덱스를
 * 따라간다 — 비용이 창 안 전체 브로드캐스트 수가 아니라 내 방 수에 묶인다. 브로드캐스트 쪽에서 출발하면 창 안
 * 행마다 구독을 확인하고 (created_at, id) 순서를 받칠 인덱스가 없어 파티션을 순차로 읽고 정렬한다(리뷰어 실측:
 * 같은 픽스처에서 120,759 vs 323 buffers).
 *
 * <p>표본: 방 20,000개 × 2행을 최근 20,000초(약 5.6시간)에 흩는다 · 다른 사용자 구독 20,000행 · 대상 사용자 구독
 * 30개. ANALYZE 뒤 운영 SQL 상수를 그대로 EXPLAIN 한다. 절대 buffers 는 이 표본의 것이라 단언하지 않는다(이 표본에서
 * 브로드캐스트 쪽 출발 80,750 → 내 방 쪽 출발 156) — 노드가 도는 횟수의 최대가 내 방 수 이하인지와 인덱스를 단언한다.
 */
class InboxQueryPlanTest extends AbstractNotificationPersistenceTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NamedParameterJdbcTemplate named;

    static UUID user;

    @BeforeEach
    void seedOnce() {
        if (user != null) {
            return;
        }
        new InboxFixtures(jdbc).createPastPartitions();
        jdbc.execute("CREATE TABLE public.plan_rooms AS SELECT gen_random_uuid() AS id, r FROM generate_series(1, 20000) r");
        jdbc.execute("""
                INSERT INTO notification_schema.notification_broadcasts
                    (source_event_id, type, audience_kind, audience_ref, title, message, created_at, inserted_at,
                     audience_until)
                SELECT gen_random_uuid(), 'LIVE_STARTED', 'LIVE_ROOM', plan_rooms.id, 't', 'm',
                       now() - (plan_rooms.r * 2 + k) * interval '0.5 second',
                       now() - (plan_rooms.r * 2 + k) * interval '0.5 second',
                       now() + interval '1 hour'
                FROM public.plan_rooms CROSS JOIN generate_series(0, 1) k
                """);
        jdbc.execute("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, version)
                SELECT id, gen_random_uuid(), now() - interval '1 day', 1 FROM public.plan_rooms
                """);
        user = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.live_audiences (room_id, user_id, subscribed_at, version)
                SELECT id, ?, now() - interval '1 day', 1 FROM public.plan_rooms WHERE r % 666 = 0
                """, user);
        jdbc.execute("ANALYZE notification_schema.notification_broadcasts");
        jdbc.execute("ANALYZE notification_schema.live_audiences");
    }

    @Test
    void 브로드캐스트_목록은_내_방에서_출발해_방마다_인덱스를_따라간다() {
        String plan = explain(Map.of(
                "userId", user,
                "upperCreatedAt", Timestamp.from(Instant.parse("9999-12-31T00:00:00Z")),
                "upperId", new UUID(-1L, -1L),
                "lowerBound", Timestamp.from(Instant.now().minus(90, ChronoUnit.DAYS)),
                "limit", 21));
        int myRooms = jdbc.queryForObject(
                "SELECT count(*) FROM notification_schema.live_audiences WHERE user_id = ?", Integer.class, user);

        int maxLoops = java.util.regex.Pattern.compile("loops=(\\d+)").matcher(plan).results()
                .mapToInt(match -> Integer.parseInt(match.group(1))).max().orElseThrow();

        assertThat(myRooms).isEqualTo(30);
        // 어떤 노드도 내 방 수보다 많이 돌지 않는다 — 브로드캐스트 쪽 출발이면 구독 확인이 창 안 행 수(40,000)만큼 돈다.
        assertThat(maxLoops).as(plan).isLessThanOrEqualTo(myRooms);
        // 행이 찬 파티션은 방마다 audience 인덱스의 조건으로 찾는다(파티션 자식 인덱스 이름은 63자에서 잘려 이름으로
        // 단언하지 않는다). 비어 있는 달 파티션(0페이지)의 Seq Scan 은 단언하지 않는다.
        assertThat(plan).as(plan)
                .contains("ix_live_audiences_user")
                .containsPattern("Index Cond: \\(.*\\(audience_ref = a\\.room_id\\)");
    }

    /**
     * 하나 읽음은 created_at(파티션 키)으로 그 달 파티션 하나만 건드린다. 없으면 보존 기간의 파티션마다 Update 노드와
     * 잠금이 생긴다(리뷰어 실측: 파티션 8개에 8개). 실행하지 않고 계획만 본다.
     *
     * <p>지키는 것은 프루닝이고, "Update 노드 1개" 는 값이 상수로 계획될 때의 지표다. 바인드 값이 generic plan 으로
     * 계획되면 Update 노드는 파티션 수만큼 남고 스캔이 실행 시작에 잘린다(Subplans Removed) — 운영 계획에서 그
     * 모양을 회귀로 읽지 않는다.
     */
    @Test
    void 하나_읽음은_그_달_파티션만_건드린다() {
        List<String> lines = named.queryForList("EXPLAIN " + NotificationJpaRepository.MARK_READ_SQL, Map.of(
                "id", UUID.randomUUID(),
                "createdAt", Timestamp.from(Instant.now()),
                "userId", UUID.randomUUID()), String.class);
        String plan = String.join("\n", lines);
        long partitions = java.util.regex.Pattern.compile("Update on notifications_\\d{6}").matcher(plan).results().count();

        assertThat(partitions).as(plan).isEqualTo(1);
    }

    private String explain(Map<String, Object> params) {
        List<String> lines = named.queryForList(
                "EXPLAIN (ANALYZE, BUFFERS) " + NotificationBroadcastJpaRepository.PAGE_SQL, params, String.class);
        return String.join("\n", lines);
    }
}
