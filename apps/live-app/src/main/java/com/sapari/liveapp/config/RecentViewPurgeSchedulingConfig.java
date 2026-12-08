package com.sapari.liveapp.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 최근 본 라이브 기록 정리 스케줄링. {@link SchedulingConfig} 는 {@code live.reconcile.enabled} 에 묶여 있어, 정리 잡을
 * 내려도 이 잡은 돌아야 하므로 따로 켠다({@link ChatCountSchedulingConfig} 와 같은 이유).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "live.recent-view.purge.enabled", havingValue = "true", matchIfMissing = true)
public class RecentViewPurgeSchedulingConfig {
}
