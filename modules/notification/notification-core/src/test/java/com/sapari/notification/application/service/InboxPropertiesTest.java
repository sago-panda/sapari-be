package com.sapari.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** δ_b 는 기본값이 없다 — 키가 없거나 비어 있으면(yml 의 ${ENV:}) 기동하지 않는다. */
class InboxPropertiesTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(InboxConfig.class);

    @Test
    void 브로드캐스트_델타가_없으면_기동하지_않는다() {
        runner.run(context -> assertThat(context).getFailure()
                .rootCause().hasMessageContaining("broadcasts-read-delta 가 필요하다"));
        runner.withPropertyValues("sapari.notification.inbox.broadcasts-read-delta=")
                .run(context -> assertThat(context).getFailure()
                        .rootCause().hasMessageContaining("broadcasts-read-delta 가 필요하다"));
    }

    @Test
    void 개인_델타는_기본_5초다() {
        runner.withPropertyValues("sapari.notification.inbox.broadcasts-read-delta=30s")
                .run(context -> assertThat(context.getBean(InboxProperties.class))
                        .isEqualTo(new InboxProperties(Duration.ofSeconds(5), Duration.ofSeconds(30))));
    }
}
