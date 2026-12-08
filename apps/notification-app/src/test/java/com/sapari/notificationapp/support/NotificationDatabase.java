package com.sapari.notificationapp.support;

import java.nio.file.Path;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 테스트 DB 에 {@code notification_schema} 를 운영과 같은 러너·같은 파일로 세운다.
 *
 * <p>Flyway 를 직접 돌린다 — 손수 SQL 을 읽는 로더를 두면 "전부, 버전 순서대로" 라는 규칙을 이 자리가 또
 * 구현하게 된다. 스키마·히스토리 테이블 위치도 {@code infra/migration/migrate.sh} 와 같게 둔다.
 */
public final class NotificationDatabase {

    public static final String SCHEMA = "notification_schema";

    private NotificationDatabase() {
    }

    public static PostgreSQLContainer<?> container() {
        return new PostgreSQLContainer<>("postgres:16");
    }

    public static DataSource dataSource(PostgreSQLContainer<?> postgres) {
        return new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    public static void migrate(DataSource dataSource) {
        migrate(dataSource, "latest");
    }

    /** {@code target} 버전까지만 적용한다 — 이전 버전 위에서 다음 마이그레이션이 하는 일을 잴 때 쓴다. */
    public static void migrate(DataSource dataSource, String target) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .locations("filesystem:" + migrationDir())
                .target(target)
                .load()
                .migrate();
    }

    /**
     * 컨테이너를 테스트끼리 공유하므로, 앞 테스트가 지운 파티션을 되살려 다음 테스트를 마이그레이션 직후 상태로 둔다.
     * 마이그레이션이 만드는 범위(이번 달 + 3개월)와 같다.
     */
    public static void restorePartitions(DataSource dataSource) {
        new JdbcTemplate(dataSource)
                .queryForObject("SELECT notification_schema.ensure_monthly_partitions(3)", Integer.class);
    }

    /** 작업 디렉터리는 모듈(apps/notification-app)이라 저장소 루트로 두 단계 올라간다. */
    private static Path migrationDir() {
        return Path.of("..", "..", "db", "migration", "notification").toAbsolutePath().normalize();
    }
}
