package com.sapari.common.auth;

import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Repository;

import com.sapari.common.securityjwt.jwt.JwtProperties;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.common.securityjwt.store.TokenStoreKeys;
import com.sapari.global.time.TimeProvider;

@Repository
@RequiredArgsConstructor
public class SessionRevocationRedisRepository implements SessionRevocationStore, SessionRevocationChecker {

    private static final String REVOKED_VALUE = "revoked";

    private final StringRedisTemplate stringRedisTemplate;
    private final JwtProperties jwtProperties;
    private final TimeProvider timeProvider;

    /**
     * 로그인 세션을 Access Token 최대 수명 동안 폐기 상태로 저장한다.
     */
    @Override
    public void revoke(UUID sessionId) {
        stringRedisTemplate.opsForValue()
                .set(
                        createKey(sessionId),
                        REVOKED_VALUE,
                        Duration.ofSeconds(jwtProperties.accessTokenExpirationSeconds())
                );
    }

    /**
     * access 수명과 {@code until} 까지 남은 시간 중 긴 쪽 동안 폐기 상태로 저장한다.
     */
    @Override
    public void revokeUntil(UUID sessionId, Instant until) {
        Duration accessLifetime = Duration.ofSeconds(jwtProperties.accessTokenExpirationSeconds());
        Duration untilExpiry = Duration.between(timeProvider.now(), until);
        stringRedisTemplate.opsForValue()
                .set(createKey(sessionId), REVOKED_VALUE,
                        untilExpiry.compareTo(accessLifetime) > 0 ? untilExpiry : accessLifetime);
    }

    @Override
    public List<UUID> revokeAll(UUID userId) {
        String userSessionsKey = TokenStoreKeys.REFRESH_TOKEN_USER_SESSIONS_PREFIX + userId;
        ZSetOperations<String, String> zSetOperations = stringRedisTemplate.opsForZSet();
        zSetOperations.removeRangeByScore(
                userSessionsKey,
                Double.NEGATIVE_INFINITY,
                timeProvider.now().toEpochMilli()
        );

        Set<String> sessionIds = zSetOperations.range(userSessionsKey, 0, -1);
        if (sessionIds == null || sessionIds.isEmpty()) {
            return List.of();
        }

        List<UUID> revoked = sessionIds.stream().map(UUID::fromString).toList();
        revoked.forEach(this::revoke);
        return revoked;
    }

    /**
     * 로그인 세션 폐기 마커가 있으면 폐기된 세션으로 판단한다.
     */
    @Override
    public boolean isRevoked(UUID sessionId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(createKey(sessionId)));
    }

    private String createKey(UUID sessionId) {
        return TokenStoreKeys.REVOKED_SESSION_PREFIX + sessionId;
    }
}
