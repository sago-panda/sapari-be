package com.sapari.notificationapp.partition;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.time.ZoneOffset;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * "남은 파티션 개월 수" — 이번 달 뒤로 두 테이블 모두에 파티션이 이어져 있는 달 수. 생성 잡이 멈추면 한 달에
 * 하나씩 줄어든다. 스크레이프마다 DB 카탈로그를 읽는다(잡이 마지막에 본 값을 들고 있으면 잡이 죽어도 줄지 않는다).
 */
@Testcontainers
class PartitionRunwayGaugeTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    JdbcTemplate jdbc;
    SimpleMeterRegistry registry;

    @BeforeEach
    void setUp() {
        var dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        NotificationDatabase.restorePartitions(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        registry = new SimpleMeterRegistry();
        new PartitionRunwayGauge(jdbc).bindTo(registry);
    }

    @Test
    void 마이그레이션_직후에는_앞으로_3개월이다() {
        assertThat(monthsAhead()).isEqualTo(3.0);
    }

    @Test
    void 중간_달이_한_테이블에서_빠지면_그_앞까지만_센다() {
        jdbc.execute("DROP TABLE notification_schema.notifications_" + suffix(YearMonth.now(ZoneOffset.UTC).plusMonths(2)));

        assertThat(monthsAhead()).isEqualTo(1.0);
    }

    @Test
    void 이번_달부터_없으면_마이너스_1() {
        jdbc.execute("DROP TABLE notification_schema.notification_broadcasts_" + suffix(YearMonth.now(ZoneOffset.UTC)));

        assertThat(monthsAhead()).isEqualTo(-1.0);
    }

    private double monthsAhead() {
        return registry.get(PartitionRunwayGauge.NAME).gauge().value();
    }

    private static String suffix(YearMonth month) {
        return "%04d%02d".formatted(month.getYear(), month.getMonthValue());
    }
}
