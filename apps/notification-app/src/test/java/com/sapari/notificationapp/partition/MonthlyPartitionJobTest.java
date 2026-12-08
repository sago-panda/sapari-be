package com.sapari.notificationapp.partition;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

@Testcontainers
class MonthlyPartitionJobTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    DataSource dataSource;
    JdbcTemplate jdbc;
    String lastMonth;

    @BeforeEach
    void migrateAndDropTheFurthestMonth() {
        dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        // 마이그레이션은 이번 달 + 3개월을 만든다. 가장 먼 달을 지워 "시간이 한 달 흘러 하나가 모자란" 상태를 만든다.
        lastMonth = "%04d%02d".formatted(YearMonth.now(ZoneOffset.UTC).plusMonths(3).getYear(),
                YearMonth.now(ZoneOffset.UTC).plusMonths(3).getMonthValue());
        jdbc.execute("DROP TABLE IF EXISTS notification_schema.notifications_" + lastMonth);
        jdbc.execute("DROP TABLE IF EXISTS notification_schema.notification_broadcasts_" + lastMonth);
    }

    @Test
    void 모자란_달을_두_테이블_모두에_만들고_다시_돌면_아무것도_만들지_않는다() {
        MonthlyPartitionJob job = new MonthlyPartitionJob(jdbc);

        int first = job.ensureAhead();
        int second = job.ensureAhead();

        assertThat(first).isEqualTo(2);
        assertThat(second).isZero();
        assertThat(exists("notifications_" + lastMonth)).isTrue();
        assertThat(exists("notification_broadcasts_" + lastMonth)).isTrue();
    }

    @Test
    void 여러_인스턴스가_동시에_돌아도_오류_없이_한_번만_만든다() throws Exception {
        int instances = 8;
        ExecutorService pool = Executors.newFixedThreadPool(instances);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < instances; i++) {
            MonthlyPartitionJob job = new MonthlyPartitionJob(new JdbcTemplate(dataSource));
            results.add(pool.submit(() -> {
                start.await();
                return job.ensureAhead();
            }));
        }
        start.countDown();

        int created = 0;
        for (Future<Integer> result : results) {
            created += result.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(created).isEqualTo(2);
    }

    private boolean exists(String table) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT to_regclass(?) IS NOT NULL", Boolean.class, "notification_schema." + table));
    }
}
