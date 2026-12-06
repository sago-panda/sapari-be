package com.sapari.liveapp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.common.securityjwt.jwt.JwtProperties;
import com.sapari.common.securityjwt.jwt.JwtSubject;
import com.sapari.common.securityjwt.jwt.JwtTestKeys;
import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.common.securityjwt.store.TokenStoreKeys;
import com.sapari.global.time.TimeProvider;
import com.sapari.live.application.port.LiveMediaManager;
import com.sapari.liveapp.support.LiveAppContextFixture;
import com.sapari.liveapp.support.LiveSchemaFixture;

/**
 * api-app 의 세션 폐기 알림을 받으면, 그 세션의 access 토큰이 이 앱에서 바로 막히는지(SPR-230).
 * 실제 Redis·보안 체인 위에서 본다 — 알림은 api-app 과 같은 키 설정으로 이 테스트가 만든다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@DisplayName("세션 폐기 알림 수신 — 서명이 맞는 알림만 기록하고, 그 세션 토큰은 그때부터 막힌다")
class SessionRevocationWebhookIntegrationTest {

    private static final String URI = "/webhooks/session-revocations";
    /** SELLER 만 부를 수 있는 경로 — 폐기된 토큰이면 인증이 거둬져 401 이 된다. */
    private static final String SELLER_ONLY = "/api/v1/lives/seller/rooms";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16.15");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4").withExposedPorts(6379);

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @DynamicPropertySource
    static void requiredConfig(DynamicPropertyRegistry registry) {
        LiveAppContextFixture.register(registry);
    }

    @BeforeAll
    static void createSchema() throws Exception {
        LiveSchemaFixture.apply(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    @MockitoBean
    LiveMediaManager liveMediaManager;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    StringRedisTemplate redisTemplate;

    @MockitoSpyBean
    SessionRevocationStore sessionRevocationStore;

    /** api-app 과 같은 설정 — LiveAppContextFixture 의 공개키와 짝인 서명키를 가진다. */
    private final JwtProperties apiApp = JwtTestKeys.properties("sapari-test", 1800, 604_800);
    private final TimeProvider timeProvider = new TimeProvider(Clock.systemUTC());
    private final SessionRevocationNoticeCodec sender = new SessionRevocationNoticeCodec(apiApp, timeProvider);
    private final JwtTokenProvider tokens = new JwtTokenProvider(apiApp, timeProvider);

    @Test
    @DisplayName("정상 알림 → 204, 그 세션의 토큰은 그때부터 401")
    void revokedSessionIsBlocked() throws Exception {
        UUID sessionId = UUID.randomUUID();
        String accessToken = sellerToken(sessionId);
        mockMvc.perform(get(SELLER_ONLY).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        send(sender.create(sessionId, timeProvider.now().plusSeconds(1800)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(SELLER_ONLY).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("exp 가 이 앱의 access 수명보다 멀면(발신 쪽 시계가 앞섬) 폐기 키를 exp 까지 남긴다")
    void revocationLastsUntilNoticeExpiry() throws Exception {
        UUID sessionId = UUID.randomUUID();

        send(sender.create(sessionId, timeProvider.now().plusSeconds(1800 + 50)))
                .andExpect(status().isNoContent());

        assertThat(redisTemplate.getExpire(TokenStoreKeys.REVOKED_SESSION_PREFIX + sessionId))
                .isGreaterThan(1800L);
    }

    @Test
    @DisplayName("저장에 실패하면 5xx — 발신 쪽이 재시도하도록 성공으로 삼키지 않는다")
    void storeFailureIsServerError() throws Exception {
        doThrow(new RedisConnectionFailureException("down"))
                .when(sessionRevocationStore).revokeUntil(any(), any());

        send(sender.create(UUID.randomUUID(), timeProvider.now().plusSeconds(1800)))
                .andExpect(status().is5xxServerError());
    }

    @Test
    @DisplayName("다른 키로 서명한 알림 → 401, 기록하지 않는다")
    void forgedNoticeIsRejected() throws Exception {
        UUID sessionId = UUID.randomUUID();
        var otherKeys = JwtTestKeys.generateKeyPair();
        JwtProperties forger = new JwtProperties("sapari-test",
                new JwtProperties.SigningKey(JwtTestKeys.KID, JwtTestKeys.privateKeyBase64(otherKeys)),
                java.util.List.of(new JwtProperties.VerificationKey(JwtTestKeys.KID,
                        JwtTestKeys.publicKeyBase64(otherKeys))),
                1800L, 604_800L);

        send(new SessionRevocationNoticeCodec(forger, timeProvider)
                .create(sessionId, timeProvider.now().plusSeconds(1800)))
                .andExpect(status().isUnauthorized());

        assertThat(isRevoked(sessionId)).isFalse();
    }

    @Test
    @DisplayName("access 토큰을 알림으로 보내면 → 401, 그 세션을 끊지 않는다")
    void accessTokenAsNoticeIsRejected() throws Exception {
        UUID sessionId = UUID.randomUUID();

        send(sellerToken(sessionId)).andExpect(status().isUnauthorized());

        assertThat(isRevoked(sessionId)).isFalse();
    }

    @Test
    @DisplayName("상한을 넘는 본문 → 413")
    void oversizedBodyIsRejected() throws Exception {
        send("a".repeat(8 * 1024)).andExpect(status().isPayloadTooLarge());
    }

    private org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mockMvc.perform(post(URI).contentType(MediaType.TEXT_PLAIN).content(body));
    }

    private String sellerToken(UUID sessionId) {
        return tokens.createAccessToken(new JwtSubject(UUID.randomUUID(), sessionId, "SELLER", "판매자", "s@e.ll"));
    }

    private boolean isRevoked(UUID sessionId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(TokenStoreKeys.REVOKED_SESSION_PREFIX + sessionId));
    }
}
