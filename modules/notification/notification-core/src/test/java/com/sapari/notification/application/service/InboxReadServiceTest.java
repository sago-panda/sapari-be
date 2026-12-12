package com.sapari.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import com.sapari.common.page.CursorPage;
import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.command.ReadNotificationCommand;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.support.InboxFixtures;
import com.sapari.notification.view.InboxItemView;
import com.sapari.notification.view.InboxSource;

/**
 * 뱃지·하나 읽음·전체 읽음. 시나리오마다 끝에서 "목록에서 안 읽음으로 보이는 수 = 뱃지" 를 같이 단언한다(I8) —
 * 둘은 SQL 과 자바로 따로 계산되므로, 한쪽만 바뀌면 여기서 갈린다.
 */
@Import({InboxService.class, InboxConfig.class, TimeProvider.class, InboxReadServiceTest.FixedClock.class})
@TestPropertySource(properties = "sapari.notification.inbox.broadcasts-read-delta=30s")
class InboxReadServiceTest extends AbstractNotificationPersistenceTest {

    static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);
    static final Instant UNTIL = NOW.plus(1, ChronoUnit.HOURS);

    @Autowired
    InboxUseCase inbox;

    @Autowired
    JdbcTemplate jdbc;

    InboxFixtures fixtures;
    UUID user;

    @BeforeEach
    void setUp() {
        fixtures = new InboxFixtures(jdbc);
        fixtures.createPastPartitions();
        fixtures.clearMarketingBroadcasts();
        user = UUID.randomUUID();
    }

    @Test
    void 뱃지는_창_안의_안_읽은_개인_행과_내가_볼_수_있는_브로드캐스트를_합쳐_센다() {
        fixtures.readMarks(user, minutesAgo(50), minutesAgo(100));
        fixtures.personal(user, minutesAgo(10), false);                                // 셈
        fixtures.personal(user, minutesAgo(71), minutesAgo(5), false);                 // 늦게 들어옴 — 셈
        fixtures.personal(user, minutesAgo(11), true);                                 // 하나씩 읽음
        fixtures.personal(user, minutesAgo(70), false);                                // 워터마크 전
        fixtures.personal(user, NOW.minus(100, ChronoUnit.DAYS), false);               // 3개월 밖
        fixtures.personal(UUID.randomUUID(), minutesAgo(10), false);                   // 남의 것

        broadcastFor(minutesAgo(12), UNTIL, minutesAgo(300), null, null);              // 셈
        broadcastFor(minutesAgo(70), UNTIL, minutesAgo(300), null, null);              // 두 워터마크 사이 — 셈
        UUID readOne = broadcastFor(minutesAgo(13), UNTIL, minutesAgo(300), null, null);
        fixtures.broadcastRead(user, readOne);                                         // 하나씩 읽음
        broadcastFor(minutesAgo(110), UNTIL, minutesAgo(300), null, null);             // 워터마크 전
        Instant at8Days = NOW.minus(8, ChronoUnit.DAYS);
        broadcastFor(at8Days, at8Days.plus(1, ChronoUnit.HOURS), at8Days.minus(1, ChronoUnit.DAYS), null, null);
        broadcastFor(minutesAgo(14), UNTIL, minutesAgo(300), null, minutesAgo(1));     // 무효
        broadcastFor(minutesAgo(15), minutesAgo(14), minutesAgo(5), null, null);       // 마감 뒤 구독
        fixtures.marketingConsent(user, true, minutesAgo(30));
        fixtures.marketingBroadcast(minutesAgo(20));                                   // 셈
        fixtures.marketingBroadcast(minutesAgo(40));                                   // 동의 전

        assertThat(inbox.unreadCount(user).count()).isEqualTo(5);
        assertBadgeMatchesList();
    }

    /** 워터마크 없이 재서, 창 · 생기기 전에 끊은 구독 · 마케팅 하나씩 읽음이 각각 유일한 이유가 되게 한다. */
    @Test
    void 뱃지는_창_밖과_끊긴_구독과_하나씩_읽은_마케팅을_세지_않는다() {
        fixtures.personal(user, minutesAgo(10), false);                                // 셈
        fixtures.personal(user, NOW.minus(100, ChronoUnit.DAYS), false);               // 3개월 밖
        broadcastFor(minutesAgo(12), UNTIL, minutesAgo(300), null, null);              // 셈
        Instant at8Days = NOW.minus(8, ChronoUnit.DAYS);
        broadcastFor(at8Days, at8Days.plus(1, ChronoUnit.HOURS), at8Days.minus(1, ChronoUnit.DAYS), null, null);
        broadcastFor(minutesAgo(30), UNTIL, minutesAgo(300), minutesAgo(40), null);    // 생기기 전에 끊음
        fixtures.marketingConsent(user, true, NOW.minus(10, ChronoUnit.DAYS));
        fixtures.marketingBroadcast(minutesAgo(20));                                   // 셈
        fixtures.marketingBroadcast(at8Days);                                          // 7일 밖
        UUID readMarketing = fixtures.marketingBroadcast(minutesAgo(21));
        inbox.read(new ReadNotificationCommand(user, InboxSource.BROADCAST, readMarketing, minutesAgo(21)));

        assertThat(inbox.unreadCount(user).count()).isEqualTo(3);
        assertBadgeMatchesList();
    }

    /** 화면은 "99+" — 개인 120 + 브로드캐스트 5 여도 100. */
    @Test
    void 뱃지는_100에서_자른다() {
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (user_id, source_event_id, type, title, message, is_read, created_at, inserted_at)
                SELECT ?, gen_random_uuid(), 'ORDER_PAID', 't', 'm', false,
                       ?::timestamptz - n * interval '1 second', ?::timestamptz - n * interval '1 second'
                FROM generate_series(1, 120) n
                """, user, java.sql.Timestamp.from(NOW), java.sql.Timestamp.from(NOW));
        for (int i = 0; i < 5; i++) {
            broadcastFor(minutesAgo(10 + i), UNTIL, minutesAgo(300), null, null);
        }

        assertThat(inbox.unreadCount(user).count()).isEqualTo(100);
    }

    @Test
    void 하나_읽으면_뱃지가_줄고_목록에_읽음으로_보인다() {
        UUID personal = fixtures.personal(user, minutesAgo(10), false);
        UUID other = fixtures.personal(user, minutesAgo(11), false);
        UUID broadcast = broadcastFor(minutesAgo(12), UNTIL, minutesAgo(300), null, null);

        inbox.read(new ReadNotificationCommand(user, InboxSource.PERSONAL, personal, minutesAgo(10)));
        inbox.read(new ReadNotificationCommand(user, InboxSource.BROADCAST, broadcast, minutesAgo(12)));
        inbox.read(new ReadNotificationCommand(user, InboxSource.BROADCAST, broadcast, minutesAgo(12)));   // 두 번 읽어도 된다

        assertThat(inbox.unreadCount(user).count()).isEqualTo(1);
        assertThat(firstPage(user).content())
                .filteredOn(item -> !item.read()).extracting(InboxItemView::id).containsExactly(other);
        assertBadgeMatchesList();
    }

    @Test
    void 남의_알림이나_없는_브로드캐스트는_읽음으로_바뀌지_않는다() {
        UUID stranger = UUID.randomUUID();
        UUID theirs = fixtures.personal(stranger, minutesAgo(10), false);

        inbox.read(new ReadNotificationCommand(user, InboxSource.PERSONAL, theirs, minutesAgo(10)));
        inbox.read(new ReadNotificationCommand(user, InboxSource.BROADCAST, UUID.randomUUID(), minutesAgo(10)));

        assertThat(inbox.unreadCount(stranger).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notification_schema.broadcast_reads WHERE user_id = ?", Long.class, user))
                .isZero();
    }

    /**
     * 읽음은 id 와 created_at(파티션 키)으로 찾는다 — 목록이 준 값을 그대로 돌려받는다. 다른 created_at 이면 그 행이
     * 아니므로 아무 일도 없다.
     */
    @Test
    void 생성_시각이_다르면_읽음으로_바뀌지_않는다() {
        UUID personal = fixtures.personal(user, minutesAgo(10), false);
        UUID broadcast = broadcastFor(minutesAgo(12), UNTIL, minutesAgo(300), null, null);

        inbox.read(new ReadNotificationCommand(user, InboxSource.PERSONAL, personal, minutesAgo(11)));
        inbox.read(new ReadNotificationCommand(user, InboxSource.BROADCAST, broadcast, minutesAgo(13)));

        assertThat(inbox.unreadCount(user).count()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notification_schema.broadcast_reads WHERE user_id = ?", Long.class, user))
                .isZero();
    }

    /**
     * 전체 읽음은 워터마크(DB now() − δ)까지 <b>들어온</b> 행을 읽음으로 만든다. 그 뒤에 들어온 행은 created_at 이
     * 옛날이어도 안 읽음이다 — 파이프라인이 늦게 넣은 알림을 워터마크가 삼키지 않는다.
     */
    @Test
    void 전체_읽음_뒤에는_그_뒤에_들어온_행만_안_읽음이다() {
        fixtures.personal(user, minutesAgo(10), false);
        broadcastFor(minutesAgo(12), UNTIL, minutesAgo(300), null, null);
        fixtures.marketingConsent(user, true, minutesAgo(30));
        fixtures.marketingBroadcast(minutesAgo(20));

        inbox.readAll(user);

        assertThat(inbox.unreadCount(user).count()).isZero();
        assertBadgeMatchesList();

        UUID late = fixtures.personal(user, minutesAgo(70), dbNow(), false);
        assertThat(inbox.unreadCount(user).count()).isEqualTo(1);
        assertThat(firstPage(user).content())
                .filteredOn(item -> !item.read()).extracting(InboxItemView::id).containsExactly(late);
    }

    /** 워터마크는 출처마다 δ 를 뺀다 — δ 안에 들어온 행은 안 읽음으로 남는다(과다 표시, 안전한 쪽). */
    @Test
    void 전체_읽음의_워터마크는_DB_시각에서_출처별_델타를_뺀_값이다() {
        inbox.readAll(user);

        var marks = jdbc.queryForMap("""
                SELECT extract(epoch FROM now() - personal_read_through) AS p,
                       extract(epoch FROM now() - broadcasts_read_through) AS b
                FROM notification_schema.inbox_read_marks WHERE user_id = ?
                """, user);
        // 쓴 뒤 다음 문장까지 흐른 시간이 더해진다 — 1초 안이면 δ 를 뺀 값이다.
        assertThat(((Number) marks.get("p")).doubleValue()).isBetween(5.0, 6.0);
        assertThat(((Number) marks.get("b")).doubleValue()).isBetween(30.0, 31.0);
    }

    private void assertBadgeMatchesList() {
        long unreadInList = 0;
        String cursor = null;
        for (int page = 0; page < 50; page++) {
            CursorPage<InboxItemView> result = inbox.list(new InboxQuery(user, cursor, 7));
            unreadInList += result.content().stream().filter(item -> !item.read()).count();
            if (!result.hasNext()) {
                break;
            }
            cursor = result.nextCursor();
        }
        assertThat(inbox.unreadCount(user).count()).as("뱃지 = 목록의 안 읽음 수(I8)").isEqualTo(unreadInList);
    }

    private CursorPage<InboxItemView> firstPage(UUID userId) {
        return inbox.list(new InboxQuery(userId, null, 50));
    }

    private UUID broadcastFor(Instant created, Instant until, Instant subscribedAt, Instant unsubscribedAt,
                              Instant revokedAt) {
        UUID room = UUID.randomUUID();
        fixtures.subscribe(user, room, subscribedAt, unsubscribedAt);
        return fixtures.liveBroadcast(room, created, until, revokedAt);
    }

    private Instant dbNow() {
        return jdbc.queryForObject("SELECT now()", java.sql.Timestamp.class).toInstant();
    }

    static Instant minutesAgo(long minutes) {
        return NOW.minus(minutes, ChronoUnit.MINUTES);
    }

    @TestConfiguration
    static class FixedClock {

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
