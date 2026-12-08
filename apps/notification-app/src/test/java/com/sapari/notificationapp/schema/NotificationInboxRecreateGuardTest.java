package com.sapari.notificationapp.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.sql.DataSource;

import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * V2 는 {@code notifications} 를 지우고 파티션 테이블로 다시 만든다. V1 테이블에 행이 있는 DB 에서는 지우지 않고 멈춘다.
 */
@Testcontainers
class NotificationInboxRecreateGuardTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    @Test
    void V1_알림_행이_있으면_마이그레이션이_멈추고_행은_남는다() {
        DataSource dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource, "1");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO notification_schema.notifications (user_id, type, title, message, created_at)
                VALUES (gen_random_uuid(), 'ORDER_PAID', 't', 'm', now())
                """);

        assertThatThrownBy(() -> NotificationDatabase.migrate(dataSource))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining("notifications 에 행이 있다");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_schema.notifications", Long.class))
                .isEqualTo(1L);
    }
}
