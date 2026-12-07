package com.sapari.apiapp.sessionrevocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.sapari.apiapp.sessionrevocation.SessionRevocationOutbox.Entry;

/**
 * 실제 Redis 로 알림 큐를 본다 — 보낼 시각이 된 것만 보이고, 한 항목은 한 번만 꺼내진다(여러 인스턴스).
 * Docker 가 없으면 건너뛴다.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("세션 폐기 알림 큐 — 시각이 된 것만, 한 번만 꺼낸다")
class SessionRevocationOutboxRedisTest {

    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");

    private GenericContainer<?> redis;
    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redisTemplate;
    private SessionRevocationOutbox outbox;

    @BeforeAll
    void setUpRedis() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker를 사용할 수 없어 실제 Redis 테스트를 건너뜁니다.");
        redis = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
        redis.start();
        connectionFactory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        connectionFactory.afterPropertiesSet();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();
        outbox = new SessionRevocationOutbox(redisTemplate);
    }

    @AfterAll
    void tearDownRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (redis != null) {
            redis.stop();
        }
    }

    @BeforeEach
    void flush() {
        try (var connection = connectionFactory.getConnection()) {
            connection.serverCommands().flushDb();
        }
    }

    @Test
    @DisplayName("넣은 항목을 sid·exp 그대로 읽는다")
    void roundTrip() {
        UUID sessionId = UUID.randomUUID();
        Instant expiresAt = NOW.plusSeconds(900);

        outbox.enqueue(sessionId, expiresAt, NOW);

        assertThat(outbox.due(NOW, 10)).containsExactly(new Entry(sessionId, expiresAt));
    }

    @Test
    @DisplayName("다시 보낼 시각이 아직이면 보이지 않는다")
    void notDueIsHidden() {
        Entry entry = new Entry(UUID.randomUUID(), NOW.plusSeconds(900));

        outbox.schedule(entry, NOW.plusSeconds(5));

        assertThat(outbox.due(NOW, 10)).isEmpty();
        assertThat(outbox.due(NOW.plusSeconds(5), 10)).containsExactly(entry);
    }

    @Test
    @DisplayName("형식이 깨진 항목은 지우고, 뒤의 정상 항목은 그대로 보인다 — 한 건이 큐 전체를 막지 않게")
    void malformedMemberIsDroppedNotBlocking() {
        Entry entry = new Entry(UUID.randomUUID(), NOW.plusSeconds(900));
        redisTemplate.opsForZSet().add(SessionRevocationOutbox.KEY, "garbage", NOW.minusSeconds(1).toEpochMilli());
        redisTemplate.opsForZSet().add(SessionRevocationOutbox.KEY, UUID.randomUUID() + "|abc", NOW.minusSeconds(1).toEpochMilli());
        outbox.schedule(entry, NOW);

        assertThat(outbox.due(NOW, 10)).containsExactly(entry);
        assertThat(redisTemplate.opsForZSet().size(SessionRevocationOutbox.KEY)).isEqualTo(1L);
    }

    @Test
    @DisplayName("같은 항목은 한 번만 꺼내진다 — 두 인스턴스가 같이 봐도 하나만 보낸다")
    void claimOnce() {
        Entry entry = new Entry(UUID.randomUUID(), NOW.plusSeconds(900));
        outbox.schedule(entry, NOW);

        assertThat(outbox.claim(entry)).isTrue();
        assertThat(outbox.claim(entry)).isFalse();
        assertThat(outbox.due(NOW, 10)).isEmpty();
    }
}
