package com.sapari.order;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(basePackages = "com.sapari.order.infrastructure.persistence.repository")
@EntityScan(basePackages = "com.sapari.order.infrastructure.persistence.entity")
public class OrderJpaConfiguration {

}
