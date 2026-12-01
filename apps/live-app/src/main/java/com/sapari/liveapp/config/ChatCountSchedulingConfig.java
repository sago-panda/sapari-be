package com.sapari.liveapp.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 채팅 수 확정 스케줄링. {@link SchedulingConfig} 는 {@code live.reconcile.enabled} 에 묶여 있어, 정리 잡을 내려도
 * 확정은 돌아야 하므로 따로 켠다({@link LiveListSchedulingConfig} 와 같은 이유).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "live.chat-count.settle.enabled", havingValue = "true", matchIfMissing = true)
public class ChatCountSchedulingConfig {
}
