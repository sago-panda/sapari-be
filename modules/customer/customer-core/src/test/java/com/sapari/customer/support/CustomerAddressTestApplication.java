package com.sapari.customer.support;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import com.sapari.customer.application.service.CustomerAddressService;
import com.sapari.customer.infrastructure.persistence.CustomerPersistenceConfig;
import com.sapari.storage.db.config.JpaAuditConfig;

/**
 * 배송지 통합 테스트 전용 부트스트랩. customer-core 는 라이브러리라 {@code @SpringBootApplication} 이 없다.
 * 스캔은 영속 어댑터·암호기로 한정하고, 서비스는 배송지 것만 import 한다 — 인증 서비스들은 이 컨텍스트에 없는
 * 의존(user-api, JWT …)을 요구해 컨텍스트 로드를 깨뜨린다.
 */
@SpringBootApplication(scanBasePackages = {
        "com.sapari.customer.infrastructure.persistence",
        "com.sapari.customer.infrastructure.crypto"
})
@EnableJpaRepositories(basePackages = "com.sapari.customer.infrastructure.persistence")
@EntityScan(basePackages = "com.sapari.customer.infrastructure.persistence")
@Import({CustomerPersistenceConfig.class, JpaAuditConfig.class, CustomerAddressService.class})
public class CustomerAddressTestApplication {
}
