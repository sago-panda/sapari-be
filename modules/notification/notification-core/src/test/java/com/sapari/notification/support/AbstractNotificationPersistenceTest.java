package com.sapari.notification.support;

import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.sapari.notification.NotificationPersistenceTestApplication;

/**
 * 영속 어댑터 통합 테스트 베이스. 컨테이너 하나를 JVM 안에서 공유하고, 스키마는 운영 마이그레이션
 * (db/migration/notification)을 Flyway 로 그대로 돌려 세운다 — migrate.sh 와 같은 스키마 설정.
 *
 * <p>트랜잭션 롤백 격리를 쓰지 않는다 — 동시 등록처럼 커밋을 재야 하는 테스트가 있어서다. 대신 테스트마다
 * 사용자·토큰 값을 새로 만들어 서로 겹치지 않게 한다.
 */
@SpringBootTest(classes = NotificationPersistenceTestApplication.class)
public abstract class AbstractNotificationPersistenceTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:16"));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void flyway(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.locations", () -> "filesystem:" + migrationDir());
        registry.add("spring.flyway.schemas", () -> "notification_schema");
        registry.add("spring.flyway.default-schema", () -> "notification_schema");
        // api-app 과 같은 검증 — 엔티티가 운영 마이그레이션 컬럼과 어긋나면 컨텍스트가 뜨지 않는다.
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    private static String migrationDir() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("db/migration/notification"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("db/migration/notification 을 찾을 수 없다: " + Path.of("").toAbsolutePath());
        }
        return dir.resolve("db/migration/notification").toString();
    }
}
