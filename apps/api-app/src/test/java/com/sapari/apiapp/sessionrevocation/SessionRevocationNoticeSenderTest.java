package com.sapari.apiapp.sessionrevocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.sapari.apiapp.sessionrevocation.SessionRevocationOutbox.Entry;
import com.sapari.common.securityjwt.jwt.JwtProperties;
import com.sapari.common.securityjwt.jwt.JwtTestKeys;
import com.sapari.common.securityjwt.jwt.SessionRevocationNotice;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.global.time.TimeProvider;

@DisplayName("세션 폐기 알림 전송 — 2xx 끝, 3xx·429·5xx·연결 실패는 재시도, 그 밖의 4xx 와 만료된 건은 버린다")
class SessionRevocationNoticeSenderTest {

    private static final String URL = "https://live-app.test/webhooks/session-revocations";
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");
    private static final Duration RETRY = Duration.ofSeconds(5);

    private final TimeProvider timeProvider = new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC));
    private final JwtProperties apiApp = JwtTestKeys.properties("sapari-test", 900, 604_800);
    private final SessionRevocationNoticeCodec codec = new SessionRevocationNoticeCodec(apiApp, timeProvider);
    private final SessionRevocationOutbox outbox = mock(SessionRevocationOutbox.class);

    private final RestClient.Builder builder = RestClient.builder().baseUrl(URL);
    private final MockRestServiceServer liveApp = MockRestServiceServer.bindTo(builder).build();
    private final SessionRevocationNoticeSender sender = new SessionRevocationNoticeSender(
            outbox, codec, builder.build(),
            new SessionRevocationNoticeProperties(URI.create(URL), null, null, RETRY), timeProvider);

    private final Entry entry = new Entry(UUID.randomUUID(), NOW.plusSeconds(900));

    @Test
    @DisplayName("204 → 서명한 알림(sid·exp)을 text/plain 으로 보내고 끝낸다")
    void deliveredNoticeIsDone() {
        dueAndClaimable(entry);
        AtomicReference<String> body = new AtomicReference<>();
        liveApp.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(request -> body.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withNoContent());

        sender.sendDue();

        liveApp.verify();
        SessionRevocationNotice notice = codec.parse(body.get());
        assertThat(notice.sessionId()).isEqualTo(entry.sessionId());
        assertThat(notice.expiresAt()).isEqualTo(entry.expiresAt());
        verify(outbox, never()).schedule(any(), any());
    }

    @Test
    @DisplayName("503 → retryDelay 뒤로 다시 넣고, 이 회차의 나머지는 시도하지 않는다")
    void serverErrorIsRetriedAndStopsTheRound() {
        Entry next = new Entry(UUID.randomUUID(), NOW.plusSeconds(900));
        when(outbox.due(NOW, SessionRevocationNoticeSender.BATCH_SIZE)).thenReturn(List.of(entry, next));
        when(outbox.claim(entry)).thenReturn(true);
        liveApp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        sender.sendDue();

        liveApp.verify();
        verify(outbox).schedule(entry, NOW.plus(RETRY));
        verify(outbox, never()).claim(next);
    }

    @Test
    @DisplayName("3xx → 성공으로 보지 않고 다시 넣는다(POST 는 리다이렉트를 따라가지 않아 알림이 닿지 않았다)")
    void redirectIsNotDelivery() {
        dueAndClaimable(entry);
        liveApp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.PERMANENT_REDIRECT));

        sender.sendDue();

        liveApp.verify();
        verify(outbox).schedule(entry, NOW.plus(RETRY));
    }

    @Test
    @DisplayName("429 → 다시 넣는다(LiveKit 과 같은 레이트리밋 버킷이 찬 경우)")
    void rateLimitedIsRetried() {
        dueAndClaimable(entry);
        liveApp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        sender.sendDue();

        verify(outbox).schedule(entry, NOW.plus(RETRY));
    }

    @Test
    @DisplayName("연결 실패·시간 초과 → 다시 넣는다")
    void connectionFailureIsRetried() {
        dueAndClaimable(entry);
        liveApp.expect(requestTo(URL)).andRespond(withException(new IOException("connect timed out")));

        sender.sendDue();

        verify(outbox).schedule(entry, NOW.plus(RETRY));
    }

    @Test
    @DisplayName("401 → 다시 보내도 같으므로 버린다")
    void unauthorizedIsDropped() {
        dueAndClaimable(entry);
        liveApp.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        sender.sendDue();

        liveApp.verify();
        verify(outbox, never()).schedule(any(), any());
    }

    @Test
    @DisplayName("exp 가 지난 항목은 보내지 않고 버린다")
    void expiredIsNotSent() {
        dueAndClaimable(new Entry(UUID.randomUUID(), NOW));

        sender.sendDue();

        liveApp.verify();
        verify(outbox, never()).schedule(any(), any());
    }

    @Test
    @DisplayName("다른 인스턴스가 먼저 꺼낸 항목은 보내지 않는다")
    void claimedElsewhereIsNotSent() {
        when(outbox.due(NOW, SessionRevocationNoticeSender.BATCH_SIZE)).thenReturn(List.of(entry));
        when(outbox.claim(entry)).thenReturn(false);

        sender.sendDue();

        liveApp.verify();
    }

    private void dueAndClaimable(Entry e) {
        when(outbox.due(NOW, SessionRevocationNoticeSender.BATCH_SIZE)).thenReturn(List.of(e));
        when(outbox.claim(e)).thenReturn(true);
    }
}
