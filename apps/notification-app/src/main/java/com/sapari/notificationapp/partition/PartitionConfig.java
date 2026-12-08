package com.sapari.notificationapp.partition;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 알림함 월 파티션 관리: 부팅 가드 · 생성 잡 · 남은 개월 수 게이지.
 *
 * <p>가드는 빈 생성 시점에 검사하므로 실패하면 컨텍스트가 뜨지 않는다. 가드 앞에서 생성 잡을 한 번 돌린다 —
 * 잡이 한동안 안 돌았던 DB(긴 중단·늦은 첫 배포)는 앱이 스스로 고칠 수 있으니 배포를 멈출 이유가 아니다. 그래서
 * 가드가 울리는 것은 고칠 수 없는 경우뿐이다. 잡이 실패하면(함수가 없다 = 마이그레이션이 안 돌았다, 권한이 없다)
 * 확인할 것을 적은 예외로 바꿔 기동을 멈춘다(원인 예외를 싣는다).
 *
 * <p>생성 잡은 그 뒤 하루 한 번 돈다 — 3개월 앞까지 만들어 두므로 하루를 놓쳐도 여유가 크고, 이미 있으면 아무것도
 * 하지 않는다.
 */
@Configuration
@EnableScheduling
public class PartitionConfig {

    @Bean
    public PartitionBootGuard partitionBootGuard(JdbcTemplate jdbcTemplate, MonthlyPartitionJob job) {
        try {
            job.ensureAhead();
        } catch (DataAccessException e) {
            throw new IllegalStateException("알림함 파티션을 만들 수 없다 — 앱보다 먼저 마이그레이션"
                    + "(db/migration/notification)을 돌렸는지, 앱 계정에 notification_schema CREATE 권한이 있는지 확인할 것", e);
        }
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
