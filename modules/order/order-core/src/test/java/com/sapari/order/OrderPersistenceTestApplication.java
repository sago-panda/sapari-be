package com.sapari.order;

import com.sapari.storage.db.config.JpaAuditConfig;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * order-core 영속 통합 테스트 전용 부트스트랩. 스캔은 영속 어댑터({@code infrastructure})로 한정한다 — 서비스는 Mockito 로 검증한다.
 * 루트 패키지의 {@link OrderJpaConfiguration} 과 db-core 의 {@link JpaAuditConfig} 는 좁힌 스캔에 안 잡혀 명시 import 한다.
 */
@SpringBootApplication(scanBasePackages = "com.sapari.order.infrastructure")
@Import({OrderJpaConfiguration.class, JpaAuditConfig.class})
public class OrderPersistenceTestApplication {
}
