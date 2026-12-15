package com.sapari.order.support;

import com.sapari.order.OrderPersistenceTestApplication;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 저장소 어댑터 통합 테스트 베이스. Postgres 컨테이너 하나를 전 테스트가 공유하고, 스키마는 운영 마이그레이션(db/migration/order)으로 만든다.
 * 각 테스트는 트랜잭션 롤백으로 격리된다.
 */
@SpringBootTest(classes = OrderPersistenceTestApplication.class)
@Transactional
public abstract class AbstractRepositoryIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine")).withReuse(true);

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void flywayLocation(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.locations", () -> "filesystem:" + locateMigrationDir());
    }

    private static String locateMigrationDir() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("db/migration/order"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("db/migration/order 디렉터리를 찾을 수 없습니다.");
        }
        return dir.resolve("db/migration/order").toString();
    }
}
