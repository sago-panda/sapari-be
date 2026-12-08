package com.sapari.notificationapp.partition;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

@Testcontainers
class PartitionBootGuardTest {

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
    void 마이그레이션만_돌린_DB_에서도_뜬다() {
        assertThatCode(() -> new PartitionBootGuard(jdbc)).doesNotThrowAnyException();
    }

    @Test
    void 다음_달_파티션이_하나라도_없으면_뜨지_않고_빠진_테이블을_말한다() {
        String nextMonth = suffix(YearMonth.now(ZoneOffset.UTC).plusMonths(1));
        jdbc.execute("DROP TABLE notification_schema.notification_broadcasts_" + nextMonth);

        assertThatThrownBy(() -> new PartitionBootGuard(jdbc))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("notification_broadcasts_" + nextMonth);
    }

    private static String suffix(YearMonth month) {
        return "%04d%02d".formatted(month.getYear(), month.getMonthValue());
    }
}
