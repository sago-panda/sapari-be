package com.sapari.notificationapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;
import java.time.ZoneOffset;

import io.micrometer.core.instrument.MeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.partition.PartitionRunwayGauge;
import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 앱을 실제로 띄워 배선을 잰다 — 파티션이 모자란 DB 에서는 뜨지 않고, 뜨면 게이지가 레지스트리에 있다.
 */
@Testcontainers
class NotificationAppBootTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    JdbcTemplate jdbc;

    @BeforeEach
    void migrate() {
        var dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        NotificationDatabase.restorePartitions(dataSource);
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void 뜨면_남은_파티션_개월_수_게이지가_있다() {
        try (ConfigurableApplicationContext context = start()) {
            MeterRegistry registry = context.getBean(MeterRegistry.class);

            assertThat(registry.get(PartitionRunwayGauge.NAME).gauge().value()).isEqualTo(3.0);
        }
    }

    @Test
    void 다음_달_파티션이_없으면_뜨지_않는다() {
        YearMonth next = YearMonth.now(ZoneOffset.UTC).plusMonths(1);
        jdbc.execute("DROP TABLE notification_schema.notifications_%04d%02d".formatted(next.getYear(), next.getMonthValue()));

        assertThatThrownBy(this::start).rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("알림함 파티션이 없다");
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(NotificationAppApplication.class)
                .properties(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "server.port=0")
                .run();
    }
}
