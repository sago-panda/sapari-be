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

    /** 생성 잡이 한동안 안 돌았던 DB(긴 중단·늦은 첫 배포). 앱이 스스로 고칠 수 있으니 고치고 뜬다. */
    @Test
    void 다음_달_파티션이_없으면_만들고_뜬다() {
        YearMonth next = YearMonth.now(ZoneOffset.UTC).plusMonths(1);
        String table = "notification_schema.notifications_%04d%02d".formatted(next.getYear(), next.getMonthValue());
        jdbc.execute("DROP TABLE " + table);

        try (ConfigurableApplicationContext context = start()) {
            assertThat(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table)).isTrue();
        }
    }

    /** 고칠 수 없는 상태 — 마이그레이션이 안 돈 DB(같은 컨테이너의 빈 데이터베이스)에서는 뜨지 않는다. */
    @Test
    void 마이그레이션이_안_돈_DB_에서는_뜨지_않는다() {
        jdbc.execute("DROP DATABASE IF EXISTS unmigrated");
        jdbc.execute("CREATE DATABASE unmigrated");
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/unmigrated");

        assertThatThrownBy(() -> start(url))
                .hasStackTraceContaining("알림함 파티션을 만들 수 없다")
                .rootCause().hasMessageContaining("schema \"notification_schema\" does not exist");
    }

    private ConfigurableApplicationContext start() {
        return start(POSTGRES.getJdbcUrl());
    }

    private ConfigurableApplicationContext start(String url) {
        return new SpringApplicationBuilder(NotificationAppApplication.class)
                .properties(
                        "spring.datasource.url=" + url,
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "server.port=0")
                .run();
    }
}
