package com.sapari.notification;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * notification-core 영속 통합 테스트 전용 부트스트랩. 라이브러리 모듈이라 {@code @SpringBootApplication} 이 없다.
 * 스캔은 영속 어댑터로 한정한다 — 서비스는 {@code TimeProvider} 등 앱 쪽 빈을 요구한다.
 */
@SpringBootApplication(scanBasePackages = "com.sapari.notification.infrastructure.persistence")
@EnableJpaRepositories(basePackages = "com.sapari.notification.infrastructure.persistence")
@EntityScan(basePackages = "com.sapari.notification.infrastructure.persistence")
public class NotificationPersistenceTestApplication {
}
