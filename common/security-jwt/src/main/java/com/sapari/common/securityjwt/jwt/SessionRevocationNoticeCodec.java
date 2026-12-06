package com.sapari.common.securityjwt.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.sapari.global.time.TimeProvider;

/**
 * 세션 폐기 알림을 만들고 읽는다. 발급 앱(api-app)이 로그인 세션을 폐기했다는 사실을, Redis 를 공유하지 않는
 * 검증 앱(live-app)에 알리는 서명 메시지다.
 *
 * <p>사용자 토큰과 <b>같은 RS256 키</b>로 서명한다. 검증 앱은 이미 공개키를 갖고 있어 새 비밀값이 필요 없고,
 * 검증 앱이 새어도 공개키뿐이라 알림을 위조할 수 없다. 키를 함께 쓰는 대가로 두 종류가 서로를 대신하지 못하게
 * 갈라 둔다.
 * <ul>
 *   <li>알림을 access 토큰으로 쓰기: 알림에는 {@code sub}·{@code jti}·{@code role}·{@code tokenType} 이 없어
 *       {@link JwtTokenProvider#parseToken} 이 거부한다.</li>
 *   <li>access 토큰을 알림으로 쓰기: 여기서 헤더 {@code typ} 와 {@code aud} 를 요구한다. access 토큰에는 둘 다 없다.
 *       (그대로 받으면 남의 access 토큰 한 장으로 그 사람 세션을 끊을 수 있다.)</li>
 * </ul>
 *
 * <p>{@code exp} 는 폐기할 세션의 access 토큰이 모두 만료되는 시각이다. 그 뒤엔 알릴 것이 없으므로 알림도 그때
 * 만료된다. 읽을 때 {@code exp} 가 지금 + access 수명 + 시계 여유({@link #MAX_CLOCK_SKEW})보다 멀면 거부한다 —
 * 그런 알림은 정상 발신자가 만들지 않고, 받아 주면 재전송할 수 있는 기간이 그만큼 늘어난다.
 *
 * <p>재전송은 막지 않는다. 같은 {@code sid} 를 다시 폐기할 뿐이라 결과가 같고, {@code sid} 는 로그인마다 새로
 * 만드는 UUID 라 폐기된 세션이 되살아날 일이 없다.
 */
@Component
public class SessionRevocationNoticeCodec {

    /** 헤더 {@code typ}. access·refresh 토큰은 이 헤더를 싣지 않는다. */
    public static final String TYPE = "session-revocation+jwt";

    /** 받는 쪽. 지금은 live-app 하나다. */
    public static final String AUDIENCE = "live-app";

    /** 두 존(홈랩·클라우드) 사이 시계 차이로 정상 알림이 "너무 먼 exp" 로 거부되지 않게 두는 여유. */
    static final Duration MAX_CLOCK_SKEW = Duration.ofSeconds(60);

    private static final String SESSION_ID_CLAIM = "sid";

    private final String issuer;
    private final JwtKeys keys;
    private final Duration accessTokenLifetime;
    private final TimeProvider timeProvider;

    public SessionRevocationNoticeCodec(JwtProperties jwtProperties, TimeProvider timeProvider) {
        this.issuer = jwtProperties.issuer();
        this.keys = JwtKeys.from(jwtProperties);
        this.accessTokenLifetime = Duration.ofSeconds(jwtProperties.accessTokenExpirationSeconds());
        this.timeProvider = timeProvider;
    }

    /**
     * {@code sessionId} 를 폐기하라는 알림을 만든다. 서명키가 없는(검증 전용) 앱에서는 실패한다.
     *
     * @param expiresAt 그 세션의 access 토큰이 모두 만료되는 시각
     */
    public String create(UUID sessionId, Instant expiresAt) {
        return keys.signWith(Jwts.builder()
                        .header().type(TYPE).and()
                        .issuer(issuer)
                        .audience().add(AUDIENCE).and()
                        .claim(SESSION_ID_CLAIM, sessionId.toString())
                        .issuedAt(Date.from(timeProvider.now()))
                        .expiration(Date.from(expiresAt)))
                .compact();
    }

    /**
     * 알림을 검증하고 읽는다. 서명·{@code typ}·{@code iss}·{@code aud}·{@code exp}·{@code sid} 중 하나라도
     * 틀리면 {@link io.jsonwebtoken.JwtException} 또는 {@link IllegalArgumentException} 을 던진다.
     */
    public SessionRevocationNotice parse(String notice) {
        Jws<Claims> jws = keys.verifyWith(Jwts.parser())
                .requireIssuer(issuer)
                .requireAudience(AUDIENCE)
                .clock(() -> Date.from(timeProvider.now()))
                .build()
                .parseSignedClaims(notice);

        if (!TYPE.equals(jws.getHeader().getType())) {
            throw new UnsupportedJwtException("세션 폐기 알림이 아닙니다(typ).");
        }
        Claims claims = jws.getPayload();
        Date expiration = claims.getExpiration();
        if (expiration == null) {
            throw new IllegalArgumentException("세션 폐기 알림에 exp 가 없습니다.");
        }
        Instant expiresAt = expiration.toInstant();
        if (expiresAt.isAfter(timeProvider.now().plus(accessTokenLifetime).plus(MAX_CLOCK_SKEW))) {
            throw new IllegalArgumentException("세션 폐기 알림의 exp 가 access 수명보다 멉니다.");
        }
        String sessionId = claims.get(SESSION_ID_CLAIM, String.class);
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("세션 폐기 알림에 sid 가 없습니다.");
        }
        return new SessionRevocationNotice(UUID.fromString(sessionId), expiresAt);
    }
}
