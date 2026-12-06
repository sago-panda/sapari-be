package com.sapari.apiapp.sessionrevocation;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

import com.sapari.common.auth.SessionRevocationRedisRepository;
import com.sapari.common.securityjwt.jwt.JwtProperties;
import com.sapari.common.securityjwt.jwt.SessionRevocationNoticeCodec;
import com.sapari.common.securityjwt.store.SessionRevocationStore;
import com.sapari.global.time.TimeProvider;

/**
 * 세션 폐기를 live-app 에 알리는 빈들(SPR-231). live-app 주소가 없으면 하나도 뜨지 않는다 — 그때 폐기는 이 앱
 * Redis 에만 기록되고, 큐도 쌓이지 않는다.
 *
 * <p>({@code @ConditionalOnProperty} 는 빈 문자열을 "있음" 으로 본다. 템플릿이 {@code ${LIVE_APP_...:}} 로 빈 값을
 * 넣으므로 식으로 비교한다.)
 */
@Configuration
@EnableScheduling
@ConditionalOnExpression("'${sapari.session-revocation-notice.url:}' != ''")
public class SessionRevocationNoticeConfig {

    @Bean
    public SessionRevocationOutbox sessionRevocationOutbox(StringRedisTemplate redisTemplate) {
        return new SessionRevocationOutbox(redisTemplate);
    }

    /** 폐기 경로(로그아웃·재사용 감지·탈퇴)가 주입받는 저장소를 이것으로 바꾼다. Redis 저장소는 그대로 아래에 둔다. */
    @Bean
    @Primary
    public SessionRevocationStore notifyingSessionRevocationStore(
            SessionRevocationRedisRepository redisRepository,
            SessionRevocationOutbox outbox,
            JwtProperties jwtProperties,
            TimeProvider timeProvider
    ) {
        return new NotifyingSessionRevocationStore(redisRepository, outbox,
                Duration.ofSeconds(jwtProperties.accessTokenExpirationSeconds()), timeProvider);
    }

    @Bean
    public SessionRevocationNoticeSender sessionRevocationNoticeSender(
            SessionRevocationOutbox outbox,
            SessionRevocationNoticeCodec codec,
            SessionRevocationNoticeProperties properties,
            TimeProvider timeProvider
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        RestClient restClient = RestClient.builder()
                .baseUrl(properties.url().toString())
                .requestFactory(requestFactory)
                .build();

        return new SessionRevocationNoticeSender(outbox, codec, restClient, properties, timeProvider);
    }
}
