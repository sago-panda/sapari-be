package com.sapari.notificationapp.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 발송 이력은 개인 알림 또는 브로드캐스트 중 <b>정확히 하나</b>에 붙는다 — 브로드캐스트에는 개인 행이 없어서
 * 개인 알림 id 만 받던 V1 으로는 브로드캐스트 발송 실패를 적을 수 없었다.
 */
@Testcontainers
class PushNotificationLogSchemaTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = NotificationDatabase.dataSource(POSTGRES);
        NotificationDatabase.migrate(dataSource);
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void 브로드캐스트_발송_이력을_적을_수_있다() {
        assertThat(insertLog(null, UUID.randomUUID())).isEqualTo(1);
    }

    @Test
    void 개인_알림_발송_이력을_적을_수_있다() {
        assertThat(insertLog(UUID.randomUUID(), null)).isEqualTo(1);
    }

    @Test
    void 둘_다_비면_거부한다() {
        assertThatThrownBy(() -> insertLog(null, null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 둘_다_있으면_거부한다() {
        assertThatThrownBy(() -> insertLog(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private int insertLog(UUID notificationId, UUID broadcastId) {
        return jdbc.update("""
                INSERT INTO notification_schema.push_notification_logs
                    (notification_id, broadcast_id, device_token_id, created_at)
                VALUES (?, ?, ?, now())
                """, notificationId, broadcastId, UUID.randomUUID());
    }
}
