package com.sapari.notificationapp.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 캠페인 계획의 묶음 경계·대상 수가 마케팅 동의자 부분 인덱스를 타는지 실행 계획으로 고정한다. 질의는
 * FanoutPlanJpaRepository 의 nextMarketingBoundary · countMarketingAudience 와 같다.
 *
 * <p>표본: 설정 300,000행 중 10% 동의(동의자가 user_id 공간에 흩어져 있다), VACUUM ANALYZE 뒤. 인덱스가 없으면
 * 경계 하나가 user_id 유니크 인덱스로 순서를 받으며 비동의자 힙까지 찍는다(리뷰 실측: 12,040 vs 7 buffers).
 * 동의율이 높으면 격차가 줄어 플래너가 다른 길을 고를 수 있다 — 단언은 이 표본(10%)의 것이다. 절대 buffers 는
 * 단언하지 않는다.
 */
@Testcontainers
class CampaignAudienceIndexPlanTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static JdbcTemplate jdbc;

    @BeforeAll
    static void seed() {
        var dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
                INSERT INTO notification_schema.notification_settings
                    (user_id, marketing_enabled, marketing_consented_at, created_at, updated_at)
                SELECT gen_random_uuid(), n % 10 = 0, CASE WHEN n % 10 = 0 THEN now() END, now(), now()
                FROM generate_series(1, 300000) n
                """);
        jdbc.execute("VACUUM ANALYZE notification_schema.notification_settings");
    }

    @Test
    void 묶음_경계는_동의자_부분_인덱스를_탄다() {
        String plan = explain("""
                SELECT user_id FROM notification_schema.notification_settings
                WHERE marketing_consented_at IS NOT NULL AND user_id >= '%s'
                ORDER BY user_id
                OFFSET 1200 LIMIT 1
                """.formatted(new UUID(0, 0)));

        assertThat(plan).contains("ix_notification_settings_marketing");
    }

    @Test
    void 대상_수는_동의자_부분_인덱스를_탄다() {
        String plan = explain("""
                SELECT count(*) FROM notification_schema.notification_settings WHERE marketing_consented_at IS NOT NULL
                """);

        assertThat(plan).contains("ix_notification_settings_marketing");
    }

    private static String explain(String sql) {
        return String.join("\n", jdbc.queryForList("EXPLAIN " + sql, String.class));
    }
}
