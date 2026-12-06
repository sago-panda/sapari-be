package com.sapari.common.securityjwt.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.IncorrectClaimException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MissingClaimException;
import io.jsonwebtoken.UnsupportedJwtException;

import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sapari.global.time.TimeProvider;

@DisplayName("세션 폐기 알림 — 사용자 토큰 키로 서명하되 access 토큰과 서로 대신하지 못한다")
class SessionRevocationNoticeCodecTest {

    private static final String ISSUER = "sapari-test";
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");
    private static final long ACCESS_SECONDS = 900;
    private static final long REFRESH_SECONDS = 604_800;

    private final TimeProvider timeProvider = new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC));
    /** api-app 과 같은 설정(서명키 + 공개키). */
    private final JwtProperties issuing = JwtTestKeys.properties(ISSUER, ACCESS_SECONDS, REFRESH_SECONDS);
    /** live-app 과 같은 설정(공개키만). */
    private final JwtProperties verifyOnly = new JwtProperties(ISSUER, null, issuing.verificationKeys(),
            ACCESS_SECONDS, REFRESH_SECONDS);

    private final SessionRevocationNoticeCodec sender = new SessionRevocationNoticeCodec(issuing, timeProvider);
    private final SessionRevocationNoticeCodec receiver = new SessionRevocationNoticeCodec(verifyOnly, timeProvider);

    private final UUID sessionId = UUID.randomUUID();
    private final Instant accessExpiry = NOW.plusSeconds(ACCESS_SECONDS);

    @Test
    @DisplayName("보낸 sid 와 exp 를 공개키만 가진 쪽이 그대로 읽는다")
    void roundTrip() {
        SessionRevocationNotice notice = receiver.parse(sender.create(sessionId, accessExpiry));

        assertThat(notice.sessionId()).isEqualTo(sessionId);
        assertThat(notice.expiresAt()).isEqualTo(accessExpiry);
    }

    @Test
    @DisplayName("검증 전용 설정으로는 알림을 만들 수 없다")
    void verifyOnlyCannotCreate() {
        assertThatThrownBy(() -> receiver.create(sessionId, accessExpiry))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("access 토큰을 알림으로 보내면 거부한다 — 남의 토큰 한 장으로 그 세션을 끊지 못하게")
    void accessTokenIsNotANotice() {
        String accessToken = new JwtTokenProvider(issuing, timeProvider).createAccessToken(
                new JwtSubject(UUID.randomUUID(), sessionId, "USER", "닉", "a@b.c"));

        assertThatThrownBy(() -> receiver.parse(accessToken))
                .isInstanceOf(MissingClaimException.class);
    }

    @Test
    @DisplayName("알림을 access 토큰으로 보내면 거부한다")
    void noticeIsNotAnAccessToken() {
        String notice = sender.create(sessionId, accessExpiry);

        assertThatThrownBy(() -> new JwtTokenProvider(verifyOnly, timeProvider).parseToken(notice))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("typ 헤더가 다르면 aud 가 맞아도 거부한다")
    void wrongTypeIsRejected() {
        String forged = JwtKeys.from(issuing).signWith(Jwts.builder()
                        .issuer(ISSUER)
                        .audience().add(SessionRevocationNoticeCodec.AUDIENCE).and()
                        .claim("sid", sessionId.toString())
                        .expiration(Date.from(accessExpiry)))
                .compact();

        assertThatThrownBy(() -> receiver.parse(forged)).isInstanceOf(UnsupportedJwtException.class);
    }

    @Test
    @DisplayName("typ 이 맞아도 aud 가 다른 앱이면 거부한다")
    void otherAudienceIsRejected() {
        String forged = JwtKeys.from(issuing).signWith(Jwts.builder()
                        .header().type(SessionRevocationNoticeCodec.TYPE).and()
                        .issuer(ISSUER)
                        .audience().add("streaming-app").and()
                        .claim("sid", sessionId.toString())
                        .expiration(Date.from(accessExpiry)))
                .compact();

        assertThatThrownBy(() -> receiver.parse(forged)).isInstanceOf(IncorrectClaimException.class);
    }

    @Test
    @DisplayName("다른 키로 서명한 알림은 거부한다")
    void otherKeyIsRejected() {
        KeyPair other = JwtTestKeys.generateKeyPair();
        JwtProperties otherIssuer = new JwtProperties(ISSUER,
                new JwtProperties.SigningKey(JwtTestKeys.KID, JwtTestKeys.privateKeyBase64(other)),
                List.of(new JwtProperties.VerificationKey(JwtTestKeys.KID, JwtTestKeys.publicKeyBase64(other))),
                ACCESS_SECONDS, REFRESH_SECONDS);
        String forged = new SessionRevocationNoticeCodec(otherIssuer, timeProvider).create(sessionId, accessExpiry);

        assertThatThrownBy(() -> receiver.parse(forged)).isInstanceOf(io.jsonwebtoken.security.SignatureException.class);
    }

    @Test
    @DisplayName("다른 발급자가 만든 알림은 거부한다")
    void otherIssuerIsRejected() {
        JwtProperties otherIssuer = JwtTestKeys.properties("someone-else", ACCESS_SECONDS, REFRESH_SECONDS);
        String notice = new SessionRevocationNoticeCodec(otherIssuer, timeProvider).create(sessionId, accessExpiry);

        assertThatThrownBy(() -> receiver.parse(notice)).isInstanceOf(IncorrectClaimException.class);
    }

    @Test
    @DisplayName("exp 가 지난 알림은 거부한다")
    void expiredIsRejected() {
        String notice = sender.create(sessionId, NOW.minusSeconds(1));

        assertThatThrownBy(() -> receiver.parse(notice)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("exp 가 access 수명 + 시계 여유보다 멀면 거부하고, 그 안이면 받는다")
    void tooFarExpiryIsRejected() {
        Instant limit = NOW.plusSeconds(ACCESS_SECONDS).plus(SessionRevocationNoticeCodec.MAX_CLOCK_SKEW);

        assertThat(receiver.parse(sender.create(sessionId, limit)).expiresAt()).isEqualTo(limit);
        assertThatThrownBy(() -> receiver.parse(sender.create(sessionId, limit.plus(Duration.ofSeconds(1)))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("sid 가 없으면 거부한다")
    void missingSidIsRejected() {
        String notice = JwtKeys.from(issuing).signWith(Jwts.builder()
                        .header().type(SessionRevocationNoticeCodec.TYPE).and()
                        .issuer(ISSUER)
                        .audience().add(SessionRevocationNoticeCodec.AUDIENCE).and()
                        .expiration(Date.from(accessExpiry)))
                .compact();

        assertThatThrownBy(() -> receiver.parse(notice)).isInstanceOf(IllegalArgumentException.class);
    }
}
