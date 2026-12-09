package com.sapari.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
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
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.support.InboxFixtures;
import com.sapari.notification.view.InboxItemView;

@Import({InboxService.class, InboxConfig.class, TimeProvider.class, InboxServiceTest.FixedClock.class})
@TestPropertySource(properties = "sapari.notification.inbox.broadcasts-read-delta=30s")
class InboxServiceTest extends AbstractNotificationPersistenceTest {

    /** DB 의 timestamptz 정밀도(마이크로초)로 자른 지금. 행 시각은 전부 이 값에서 뺀다. */
    static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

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
    void 개인_알림을_최신순으로_페이지를_넘기며_빠짐도_겹침도_없이_읽는다() {
        List<UUID> ids = List.of(
                fixtures.personal(user, minutesAgo(1), false),
                fixtures.personal(user, minutesAgo(2), false),
                fixtures.personal(user, minutesAgo(3), false),
                fixtures.personal(user, minutesAgo(4), false),
                fixtures.personal(user, minutesAgo(5), false));

        CursorPage<InboxItemView> first = inbox.list(new InboxQuery(user, null, 2));
        CursorPage<InboxItemView> second = inbox.list(new InboxQuery(user, first.nextCursor(), 2));
        CursorPage<InboxItemView> third = inbox.list(new InboxQuery(user, second.nextCursor(), 2));

        assertThat(ids(first)).containsExactly(ids.get(0), ids.get(1));
        assertThat(first.hasNext()).isTrue();
        assertThat(ids(second)).containsExactly(ids.get(2), ids.get(3));
        assertThat(ids(third)).containsExactly(ids.get(4));
        assertThat(third.hasNext()).isFalse();
    }

    /**
     * 같은 시각의 개인 행과 브로드캐스트가 페이지 경계에 걸려도 빠지거나 겹치지 않는다. 두 테이블은 id 공간이
     * 달라서 (created_at, id) 만으로는 순서가 안 정해진다 — 같은 시각이면 개인 행이 먼저다.
     *
     * <p>id 를 고정한다. 개인 행 id 가 브로드캐스트 id 보다 작아야 "커서의 id 를 다른 흐름에 그대로 쓰는" 결함이
     * 드러나고, 브로드캐스트 둘의 첫 hex 가 8 을 사이에 둬야 자바의 부호 있는 UUID 비교와 Postgres 의 바이트
     * 비교가 갈린다(무작위 id 로는 둘 다 운에 따라 통과했다 — 역변이로 확인).
     */
    @Test
    void 같은_시각의_개인_행과_브로드캐스트가_한_줄씩_넘겨도_빠짐도_겹침도_없다() {
        Instant tie = minutesAgo(1);
        Instant until = NOW.plus(1, ChronoUnit.HOURS);
        UUID room = UUID.randomUUID();
        fixtures.subscribe(user, room, minutesAgo(60), null);
        UUID personalAtTie = fixtures.personal(
                UUID.fromString("00000000-0000-4000-8000-" + suffix()), user, tie, tie, false);
        UUID lowBroadcast = fixtures.liveBroadcast(
                UUID.fromString("10000000-0000-4000-8000-" + suffix()), room, tie, until, null);
        UUID highBroadcast = fixtures.liveBroadcast(
                UUID.fromString("90000000-0000-4000-8000-" + suffix()), room, tie, until, null);
        UUID older = fixtures.personal(user, minutesAgo(2), false);

        List<UUID> seen = new java.util.ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 10; page++) {
            CursorPage<InboxItemView> result = inbox.list(new InboxQuery(user, cursor, 1));
            seen.addAll(ids(result));
            if (!result.hasNext()) {
                break;
            }
            cursor = result.nextCursor();
        }

        // 같은 시각 브로드캐스트끼리는 id 내림차순(Postgres 바이트 순서: 9… > 1…).
        assertThat(seen).containsExactly(personalAtTie, highBroadcast, lowBroadcast, older);
    }

    /**
     * 노출 불변식 — 푸시를 받았을 수 있는 사람만 본다. 구독 구간 [subscribed_at, unsubscribed_at) 과 노출 구간
     * [created_at, audience_until] 이 겹쳐야 한다. 무효가 된 행(revoked_at)은 누구에게도 안 보인다.
     */
    @Test
    void 라이브_브로드캐스트는_구독_구간과_노출_구간이_겹칠_때만_보인다() {
        Instant created = minutesAgo(30);
        Instant until = minutesAgo(20);

        UUID shown = broadcastFor(created, until, minutesAgo(60), null, null);
        UUID lateSubscriber = broadcastFor(created, until, minutesAgo(25), null, null);
        UUID unsubscribedAfter = broadcastFor(created, until, minutesAgo(60), minutesAgo(10), null);
        UUID unsubscribedBeforeUntil = broadcastFor(created, until, minutesAgo(60), minutesAgo(25), null);
        broadcastFor(created, until, minutesAgo(15), null, null);              // 마감 뒤 구독
        broadcastFor(created, until, minutesAgo(60), minutesAgo(40), null);    // 생기기 전에 끊음
        broadcastFor(created, until, minutesAgo(60), null, minutesAgo(5));     // 무효가 된 행
        fixtures.liveBroadcast(UUID.randomUUID(), created, until);             // 구독한 적 없는 방

        assertThat(ids(inbox.list(new InboxQuery(user, null, 20))))
                .containsExactlyInAnyOrder(shown, lateSubscriber, unsubscribedAfter, unsubscribedBeforeUntil);
    }

    /**
     * 방마다 페이지 크기만큼 자르기 전에 노출 조건을 건다 — 끊은 뒤에 생긴 행이나 무효가 된 행이 그 방의 최신
     * 자리를 다 차지해도, 그 앞의 보이는 행이 밀려나지 않는다.
     */
    @Test
    void 한_방의_최신_행이_전부_안_보여도_그_앞의_보이는_행이_나온다() {
        UUID room = UUID.randomUUID();
        fixtures.subscribe(user, room, minutesAgo(300), minutesAgo(100));
        UUID visible = fixtures.liveBroadcast(room, minutesAgo(200), minutesAgo(190));
        for (int i = 0; i < 5; i++) {
            fixtures.liveBroadcast(room, minutesAgo(10 + i), NOW.plus(1, ChronoUnit.HOURS));
        }
        UUID revokedRoom = UUID.randomUUID();
        fixtures.subscribe(user, revokedRoom, minutesAgo(300), null);
        UUID notRevoked = fixtures.liveBroadcast(revokedRoom, minutesAgo(210), NOW.plus(1, ChronoUnit.HOURS));
        for (int i = 0; i < 5; i++) {
            fixtures.liveBroadcast(revokedRoom, minutesAgo(20 + i), NOW.plus(1, ChronoUnit.HOURS), minutesAgo(1));
        }

        assertThat(ids(inbox.list(new InboxQuery(user, null, 2)))).containsExactly(visible, notRevoked);
    }

    /** 마케팅 흐름도 하한·무효·커서를 지킨다. */
    @Test
    void 마케팅_흐름도_하한과_무효와_커서를_지킨다() {
        fixtures.marketingConsent(user, true, NOW.minus(200, ChronoUnit.DAYS));
        UUID old = fixtures.marketingBroadcast(NOW.minus(100, ChronoUnit.DAYS));
        UUID second = fixtures.marketingBroadcast(minutesAgo(2));
        UUID first = fixtures.marketingBroadcast(minutesAgo(1));
        jdbc.update("UPDATE notification_schema.notification_broadcasts SET revoked_at = now() WHERE id = ?",
                fixtures.marketingBroadcast(minutesAgo(3)));

        CursorPage<InboxItemView> firstPage = inbox.list(new InboxQuery(user, null, 5));
        CursorPage<InboxItemView> secondPage = inbox.list(new InboxQuery(user, firstPage.nextCursor(), 5));

        assertThat(ids(firstPage)).containsExactly(first, second);
        assertThat(ids(secondPage)).containsExactly(old);
        assertThat(secondPage.hasNext()).isFalse();
    }

    /**
     * 흐름 안의 행이 페이지보다 많고 두 달 파티션에 걸치면, 흐름마다 자르기 전에 최신순으로 정렬해야 한다 — 정렬이
     * 없으면 파티션을 오래된 달부터 이어 붙인 순서에서 잘라 오래된 행이 남는다. 지난달 행을 먼저 넣고 이번 달 행을
     * 뒤에 둔다. 라이브(한 방)와 마케팅 두 흐름 모두.
     */
    @Test
    void 흐름_안의_행이_두_달에_걸쳐도_최신부터_나온다() {
        UUID room = UUID.randomUUID();
        fixtures.subscribe(user, room, NOW.minus(60, ChronoUnit.DAYS), null);
        fixtures.marketingConsent(user, true, NOW.minus(60, ChronoUnit.DAYS));
        // 지난달 행이 흐름의 limit(페이지 3 + 1)보다 많아야, 정렬 없이 자르면 이번 달 행이 하나도 안 남는다.
        for (int i = 0; i < 5; i++) {
            Instant lastMonth = NOW.minus(40, ChronoUnit.DAYS).plus(i, ChronoUnit.MINUTES);
            fixtures.liveBroadcast(room, lastMonth, lastMonth.plus(1, ChronoUnit.HOURS));
            fixtures.marketingBroadcast(lastMonth.plus(30, ChronoUnit.SECONDS));
        }
        UUID newestLive = fixtures.liveBroadcast(room, minutesAgo(1), NOW.plus(1, ChronoUnit.HOURS));
        UUID nextLive = fixtures.liveBroadcast(room, minutesAgo(3), NOW.plus(1, ChronoUnit.HOURS));
        fixtures.liveBroadcast(room, minutesAgo(5), NOW.plus(1, ChronoUnit.HOURS));
        UUID newestMarketing = fixtures.marketingBroadcast(minutesAgo(2));
        fixtures.marketingBroadcast(minutesAgo(4));
        fixtures.marketingBroadcast(minutesAgo(6));

        assertThat(ids(inbox.list(new InboxQuery(user, null, 3))))
                .containsExactly(newestLive, newestMarketing, nextLive);
    }

    /** 방 하나에 브로드캐스트 하나. 방마다 구독 구간을 따로 둔다. */
    private UUID broadcastFor(Instant created, Instant until, Instant subscribedAt, Instant unsubscribedAt,
                              Instant revokedAt) {
        UUID room = UUID.randomUUID();
        fixtures.subscribe(user, room, subscribedAt, unsubscribedAt);
        return fixtures.liveBroadcast(room, created, until, revokedAt);
    }

    /** 마케팅 브로드캐스트는 그 시각에 동의 상태였던 사람만 본다. 지금 꺼져 있으면 지난 것도 안 보인다(과소 노출). */
    @Test
    void 마케팅_브로드캐스트는_동의_시각_뒤에_생긴_것만_보인다() {
        fixtures.marketingConsent(user, true, minutesAgo(30));
        UUID afterConsent = fixtures.marketingBroadcast(minutesAgo(10));
        fixtures.marketingBroadcast(minutesAgo(40));
        UUID optedOut = UUID.randomUUID();
        fixtures.marketingConsent(optedOut, false, null);

        assertThat(ids(inbox.list(new InboxQuery(user, null, 20)))).containsExactly(afterConsent);
        assertThat(ids(inbox.list(new InboxQuery(optedOut, null, 20)))).isEmpty();
        assertThat(ids(inbox.list(new InboxQuery(UUID.randomUUID(), null, 20)))).isEmpty();
    }

    /**
     * 첫 페이지는 최근 3개월만 읽는다(파티션 프루닝). 그 안에서 한 페이지가 안 차도 더 오래된 행이 있을 수 있으므로
     * 다음 페이지가 있다고 답하고, 다음 페이지는 커서부터 하한 없이 읽는다 — 아니면 오래된 행에 영영 못 간다.
     */
    @Test
    void 첫_페이지가_하한_안에서_안_차도_더_오래된_행까지_넘겨_읽는다() {
        UUID recent = fixtures.personal(user, minutesAgo(1), false);
        UUID old1 = fixtures.personal(user, NOW.minus(200, ChronoUnit.DAYS), false);
        UUID old2 = fixtures.personal(user, NOW.minus(201, ChronoUnit.DAYS), false);
        Instant oldBroadcastAt = NOW.minus(202, ChronoUnit.DAYS);
        UUID oldBroadcast = broadcastFor(oldBroadcastAt, oldBroadcastAt.plus(1, ChronoUnit.HOURS),
                NOW.minus(300, ChronoUnit.DAYS), null, null);

        CursorPage<InboxItemView> first = inbox.list(new InboxQuery(user, null, 20));
        CursorPage<InboxItemView> second = inbox.list(new InboxQuery(user, first.nextCursor(), 20));

        assertThat(ids(first)).containsExactly(recent);
        assertThat(first.hasNext()).isTrue();
        assertThat(ids(second)).containsExactly(old1, old2, oldBroadcast);
        assertThat(second.hasNext()).isFalse();
    }

    /** 3개월 동안 알림이 없던 사용자의 알림함이 비어 보이지 않는다. */
    @Test
    void 하한_안에_행이_없으면_하한_없이_읽는다() {
        UUID old = fixtures.personal(user, NOW.minus(200, ChronoUnit.DAYS), false);

        CursorPage<InboxItemView> first = inbox.list(new InboxQuery(user, null, 20));

        assertThat(ids(first)).containsExactly(old);
        assertThat(first.hasNext()).isFalse();
    }

    /** 빈 알림함은 빈 페이지 하나로 끝난다. */
    @Test
    void 알림이_하나도_없으면_빈_마지막_페이지다() {
        CursorPage<InboxItemView> first = inbox.list(new InboxQuery(user, null, 20));

        assertThat(first.content()).isEmpty();
        assertThat(first.hasNext()).isFalse();
    }

    /**
     * 행마다 읽음 표시는 뱃지와 같은 기준이다 — 하나씩 읽음 · 전체 읽음 워터마크 · 뱃지 창 밖. 워터마크는 created_at
     * 이 아니라 inserted_at 과 비교한다 — 늦게 들어온 행(created_at 은 옛날, inserted_at 은 방금)은 전체 읽음 뒤에
     * 왔으므로 안 읽음이다. 두 워터마크를 다른 값으로 둬서, 출처마다 제 워터마크를 쓰는지도 가른다.
     */
    @Test
    void 행마다_읽음_표시는_하나씩_읽음과_출처별_워터마크를_본다() {
        fixtures.readMarks(user, minutesAgo(50), minutesAgo(100));
        UUID unread = fixtures.personal(user, minutesAgo(10), false);
        UUID readOne = fixtures.personal(user, minutesAgo(11), true);
        UUID beforePersonalMark = fixtures.personal(user, minutesAgo(70), false);
        UUID lateArrival = fixtures.personal(user, minutesAgo(71), minutesAgo(5), false);

        Instant until = NOW.plus(1, ChronoUnit.HOURS);
        UUID broadcastUnread = broadcastFor(minutesAgo(12), until, minutesAgo(300), null, null);
        UUID broadcastReadOne = broadcastFor(minutesAgo(13), until, minutesAgo(300), null, null);
        fixtures.broadcastRead(user, broadcastReadOne);
        UUID broadcastBetweenMarks = broadcastFor(minutesAgo(70), until, minutesAgo(300), null, null);
        UUID broadcastBeforeMark = broadcastFor(minutesAgo(110), until, minutesAgo(300), null, null);

        assertThat(readFlags(user)).containsExactlyInAnyOrderEntriesOf(Map.of(
                unread, false, readOne, true, beforePersonalMark, true, lateArrival, false,
                broadcastUnread, false, broadcastReadOne, true, broadcastBetweenMarks, false,
                broadcastBeforeMark, true));
    }

    /**
     * 뱃지 창 밖은 읽음 — 개인 행은 3개월, 브로드캐스트는 7일. 워터마크 없이 재서 창만이 이유가 되게 한다.
     * 30일 전 행은 두 창 사이라서 출처마다 제 창을 쓰는지 가른다.
     */
    @Test
    void 뱃지_창_밖은_읽음이고_창은_출처마다_다르다() {
        UUID personalRecent = fixtures.personal(user, minutesAgo(10), false);
        UUID personal30Days = fixtures.personal(user, NOW.minus(30, ChronoUnit.DAYS), false);
        UUID personal100Days = fixtures.personal(user, NOW.minus(100, ChronoUnit.DAYS), false);
        Instant at30 = NOW.minus(30, ChronoUnit.DAYS);
        UUID broadcastRecent = broadcastFor(minutesAgo(12), NOW.plus(1, ChronoUnit.HOURS), minutesAgo(90), null, null);
        UUID broadcast30Days = broadcastFor(at30, at30.plus(1, ChronoUnit.HOURS), at30.minus(1, ChronoUnit.DAYS),
                null, null);

        assertThat(readFlags(user)).containsExactlyInAnyOrderEntriesOf(Map.of(
                personalRecent, false, personal30Days, false, personal100Days, true,
                broadcastRecent, false, broadcast30Days, true));
    }

    /** 사용자의 알림함 전체를 페이지로 넘기며 id → 읽음 표시. */
    private Map<UUID, Boolean> readFlags(UUID userId) {
        Map<UUID, Boolean> flags = new java.util.LinkedHashMap<>();
        String cursor = null;
        for (int page = 0; page < 20; page++) {
            CursorPage<InboxItemView> result = inbox.list(new InboxQuery(userId, cursor, 3));
            result.content().forEach(item -> flags.put(item.id(), item.read()));
            if (!result.hasNext()) {
                break;
            }
            cursor = result.nextCursor();
        }
        return flags;
    }

    /** 테스트마다 겹치지 않는 uuid 꼬리 12자리. */
    static String suffix() {
        return UUID.randomUUID().toString().substring(24);
    }

    static Instant minutesAgo(long minutes) {
        return NOW.minus(minutes, ChronoUnit.MINUTES);
    }

    static List<UUID> ids(CursorPage<InboxItemView> page) {
        return page.content().stream().map(InboxItemView::id).toList();
    }

    @TestConfiguration
    static class FixedClock {

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
