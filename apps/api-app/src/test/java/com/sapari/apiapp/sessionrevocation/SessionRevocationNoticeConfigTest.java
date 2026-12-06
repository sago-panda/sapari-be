package com.sapari.apiapp.sessionrevocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.sapari.common.auth.SessionRevocationRedisRepository;
import com.sapari.common.securityjwt.jwt.JwtProperties;
import com.sapari.common.securityjwt.jwt.JwtTestKeys;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.global.time.TimeProvider;

@DisplayName("세션 폐기 알림 설정 — live-app 주소가 있을 때만 켜지고, 그때 폐기 경로가 알림 저장소를 받는다")
class SessionRevocationNoticeConfigTest {

    private static final String URL_KEY = "sapari.session-revocation-notice.url";

    private final JwtProperties jwt = JwtTestKeys.properties("sapari-test", 900, 604_800);
    private final TimeProvider timeProvider = new TimeProvider(Clock.systemUTC());

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, SessionRevocationNoticeConfig.class)
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .withBean(SessionRevocationRedisRepository.class, () -> mock(SessionRevocationRedisRepository.class))
            .withBean(JwtProperties.class, () -> jwt)
            .withBean(TimeProvider.class, () -> timeProvider)
            .withBean(SessionRevocationNoticeCodec.class, () -> new SessionRevocationNoticeCodec(jwt, timeProvider));

    @Test
    @DisplayName("주소 키가 없으면 꺼진다")
    void offWithoutUrl() {
        runner.run(context -> assertThat(context).doesNotHaveBean(SessionRevocationNoticeSender.class)
                .doesNotHaveBean(NotifyingSessionRevocationStore.class));
    }

    @Test
    @DisplayName("주소가 빈 값이면(템플릿 기본) 꺼진다")
    void offWithBlankUrl() {
        runner.withPropertyValues(URL_KEY + "=")
                .run(context -> assertThat(context).doesNotHaveBean(SessionRevocationNoticeSender.class));
    }

    @Test
    @DisplayName("주소가 있으면 켜지고, SessionRevocationStore 주입은 알림 저장소가 된다")
    void onWithUrl() {
        runner.withPropertyValues(URL_KEY + "=https://live.example.test/webhooks/session-revocations")
                .run(context -> {
                    assertThat(context).hasSingleBean(SessionRevocationNoticeSender.class);
                    assertThat(context.getBean(SessionRevocationStore.class))
                            .isInstanceOf(NotifyingSessionRevocationStore.class);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ftp://live.example.test/x",
            "http://live.example.test/webhooks/session-revocations",
            "https:///webhooks/session-revocations",
            "https:live"
    })
    @DisplayName("https 가 아니거나(로컬 외 http 포함) host 가 없는 주소는 기동을 거부한다")
    void rejectsUnusableUrl(String url) {
        runner.withPropertyValues(URL_KEY + "=" + url)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("로컬 시험용 http://localhost 는 받는다")
    void acceptsLoopbackHttp() {
        runner.withPropertyValues(URL_KEY + "=http://localhost:8081/webhooks/session-revocations")
                .run(context -> assertThat(context).hasSingleBean(SessionRevocationNoticeSender.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SessionRevocationNoticeProperties.class)
    static class Properties {
    }
}
