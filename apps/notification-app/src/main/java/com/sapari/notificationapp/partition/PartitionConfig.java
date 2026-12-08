package com.sapari.notificationapp.partition;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 알림함 월 파티션 관리: 부팅 가드 · 생성 잡 · 남은 개월 수 게이지.
 *
 * <p>가드는 빈 생성 시점에 검사하므로 실패하면 컨텍스트가 뜨지 않는다. 생성 잡은 하루 한 번 돈다 — 3개월 앞까지
 * 만들어 두므로 하루를 놓쳐도 여유가 크고, 이미 있으면 아무것도 하지 않는다.
 */
@Configuration
@EnableScheduling
public class PartitionConfig {

    @Bean
    public PartitionBootGuard partitionBootGuard(JdbcTemplate jdbcTemplate) {
        return new PartitionBootGuard(jdbcTemplate);
    }

    @Bean
    public MonthlyPartitionJob monthlyPartitionJob(JdbcTemplate jdbcTemplate) {
        return new MonthlyPartitionJob(jdbcTemplate);
    }

    @Bean
    public PartitionRunwayGauge partitionRunwayGauge(JdbcTemplate jdbcTemplate) {
        return new PartitionRunwayGauge(jdbcTemplate);
    }

    @Bean
    public PartitionJobSchedule partitionJobSchedule(MonthlyPartitionJob job) {
        return new PartitionJobSchedule(job);
    }

    /** 스케줄 진입점. 잡 클래스는 스케줄을 모른다 — 테스트가 직접 부른다. */
    static class PartitionJobSchedule {

        private final MonthlyPartitionJob job;

        PartitionJobSchedule(MonthlyPartitionJob job) {
            this.job = job;
        }

        @Scheduled(cron = "${notification.partition.cron:0 0 3 * * *}", zone = "UTC")
        void run() {
            job.ensureAhead();
        }
    }
}
