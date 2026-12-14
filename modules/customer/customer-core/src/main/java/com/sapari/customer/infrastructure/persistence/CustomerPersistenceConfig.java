package com.sapari.customer.infrastructure.persistence;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import com.sapari.customer.infrastructure.crypto.AddressEncryptionProperties;

/** JPA 리포지토리·엔티티 스캔은 각 앱이 한다(ApiAppApplication). 여기는 배송지 암호화 키 설정만 켠다. */
@Configuration
@EnableConfigurationProperties(AddressEncryptionProperties.class)
public class CustomerPersistenceConfig {
}
