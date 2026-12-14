package com.sapari.customer.support;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 배송지 통합 테스트 베이스. Postgres 컨테이너는 static 으로 한 번만 띄우고, 스키마는 실제 Flyway
 * 마이그레이션(db/migration/customer)으로 만든다. 테스트 간 격리는 테스트마다 다른 userId 로 한다 —
 * advisory lock·부분 유니크 인덱스를 실제 커밋 경계에서 보려고 {@code @Transactional} 롤백을 쓰지 않는다.
 */
@SpringBootTest(classes = CustomerAddressTestApplication.class)
public abstract class AbstractCustomerAddressIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine")).withReuse(true);

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.locations", () -> "filesystem:" + locateMigrationDir());
        registry.add("spring.flyway.schemas", () -> "customer_schema");
        registry.add("spring.data.redis.repositories.enabled", () -> "false");
        registry.add("customer.address.encryption.active-key-id", () -> "v1");
        registry.add("customer.address.encryption.keys.v1",
                () -> Base64.getEncoder().encodeToString(new byte[32]));
    }

    private static String locateMigrationDir() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("db/migration/customer"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("db/migration/customer 디렉터리를 찾을 수 없습니다.");
        }
        return dir.resolve("db/migration/customer").toString();
    }
}
