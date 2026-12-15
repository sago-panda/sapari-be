package com.sapari.apiapp.controller.cart;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sapari.apiapp.ApiAppApplication;
import com.sapari.common.securityjwt.jwt.JwtTestKeys;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 장바구니 통합 시나리오. api-app 전체 컨텍스트(product-core·order-core 연결)를 실제 Postgres 로 띄우고
 * 담기 → 합산 → 재고 상한 → 수량 변경 → 선택 삭제 → 전체 삭제를 HTTP 로 한 번 돈다. 인증은 D(컨트롤러 슬라이스)가 보므로 여기선 {@code user()} 로 대신한다.
 */
@SpringBootTest(classes = ApiAppApplication.class)
@AutoConfigureMockMvc
@DisplayName("장바구니 통합 시나리오 (api-app 전체 컨텍스트)")
class CartFlowIntegrationTest {

    private static final List<String> SCHEMAS = List.of("user", "customer", "seller", "product", "order");
    private static final UUID SELLER = UUID.randomUUID();
    private static final String BUYER = UUID.randomUUID().toString();

    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine")).withReuse(true);
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
    static final KeyPair JWT_KEYS = JwtTestKeys.generateKeyPair();

    static {
        POSTGRES.start();
        REDIS.start();
        migrate();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");   // 운영과 같게(application.yml.example)
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        // 아래는 이 시나리오가 쓰지 않는 기능의 필수 설정 — 기동만 되게 자리표시자를 넣는다
        registry.add("spring.security.oauth2.client.registration.naver.client-id", () -> "test");
        registry.add("spring.security.oauth2.client.registration.naver.client-secret", () -> "test");
        registry.add("spring.security.oauth2.client.registration.naver.redirect-uri", () -> "http://localhost/naver");
        registry.add("spring.security.oauth2.client.registration.naver.authorization-grant-type", () -> "authorization_code");
        registry.add("spring.security.oauth2.client.provider.naver.authorization-uri", () -> "http://localhost/authorize");
        registry.add("spring.security.oauth2.client.provider.naver.token-uri", () -> "http://localhost/token");
        registry.add("spring.security.oauth2.client.provider.naver.user-info-uri", () -> "http://localhost/me");
        registry.add("spring.security.oauth2.client.provider.naver.user-name-attribute", () -> "id");
        registry.add("jwt.issuer", () -> "sapari-test");
        registry.add("jwt.signing-key.kid", () -> JwtTestKeys.KID);
        registry.add("jwt.signing-key.private-key", () -> JwtTestKeys.privateKeyBase64(JWT_KEYS));
        registry.add("jwt.verification-keys[0].kid", () -> JwtTestKeys.KID);
        registry.add("jwt.verification-keys[0].public-key", () -> JwtTestKeys.publicKeyBase64(JWT_KEYS));
        registry.add("jwt.access-token-expiration-seconds", () -> "900");
        registry.add("jwt.refresh-token-expiration-seconds", () -> "1209600");
        registry.add("customer.oauth2.redirect.login-success-url", () -> "http://localhost/success");
        registry.add("customer.oauth2.redirect.signup-url", () -> "http://localhost/signup");
        registry.add("customer.oauth2.redirect.failure-url", () -> "http://localhost/failure");
        registry.add("customer.oauth2.authorization-request-cookie.encryption-key",
                () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("customer.address.encryption.active-key-id", () -> "v1");
        registry.add("customer.address.encryption.keys.v1", () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("sapari.storage.object.s3.endpoint", () -> "http://localhost:9000");
        registry.add("sapari.storage.object.s3.region", () -> "ap-northeast-2");
        registry.add("sapari.storage.object.s3.access-key", () -> "test");
        registry.add("sapari.storage.object.s3.secret-key", () -> "test");
        registry.add("sapari.storage.object.s3.path-style-access-enabled", () -> "true");
        registry.add("sapari.storage.object.s3.bucket", () -> "test");
        registry.add("sapari.storage.object.s3.public-base-url", () -> "http://localhost:9000/test");
        registry.add("sapari.signup-verification.security.hmac-secret", () -> "test-hmac-secret-test-hmac-secret");
        registry.add("sapari.customer.social-signup.attempt.max-attempts", () -> "5");
        registry.add("sapari.customer.social-signup.attempt.window", () -> "10m");
        registry.add("sapari.customer.social-signup.attempt.lock-ttl", () -> "30s");
        registry.add("sapari.notification.email.from", () -> "test@example.com");
        registry.add("sapari.notification.email.signup-verification-template-id", () -> "test");
        registry.add("sapari.notification.email.resend.api-key", () -> "test");
        registry.add("sapari.notification.sms.solapi.api-key", () -> "test");
        registry.add("sapari.notification.sms.solapi.api-secret", () -> "test");
        registry.add("sapari.notification.sms.solapi.from", () -> "01000000000");
    }

    @Autowired
    private MockMvc mockMvc;

    private JdbcTemplate jdbc;

    @Autowired
    void setDataSource(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    @DisplayName("담기·합산·재고 상한·수량 변경·선택 삭제·전체 삭제")
    void cartFlow() throws Exception {
        UUID shirt = seedProduct("반팔 티셔츠", 25000, 5);
        UUID socks = seedProduct("양말", 3000, 10);
        UUID shirtCombo = defaultCombination(shirt);
        UUID socksCombo = defaultCombination(socks);

        // 담기 → 같은 조합 다시 담기(합산) → 재고 초과(5개까지로 맞춤)
        String lineId = JsonPath.read(add(shirt, shirtCombo, 2).andExpect(jsonPath("$.data.quantity").value(2))
                .andReturn().getResponse().getContentAsString(), "$.data.cartItemId");
        add(shirt, shirtCombo, 2).andExpect(jsonPath("$.data.quantity").value(4))
                .andExpect(jsonPath("$.data.cartItemId").value(lineId));
        add(shirt, shirtCombo, 9).andExpect(jsonPath("$.data.quantity").value(5));
        add(socks, socksCombo, 1);

        mockMvc.perform(get("/api/v1/customers/me/cart").with(buyer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalLineCount").value(2))
                .andExpect(jsonPath("$.data.groups.length()").value(1))
                .andExpect(jsonPath("$.data.groups[0].sellerId").value(SELLER.toString()))
                .andExpect(jsonPath("$.data.summary.totalProductAmount").value(5 * 25000 + 3000));

        // 수량 변경
        mockMvc.perform(patch("/api/v1/customers/me/cart/{id}", lineId).with(buyer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(3));

        // 선택 삭제 → 양말만 남는다
        mockMvc.perform(delete("/api/v1/customers/me/cart").with(buyer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cartItemIds\":[\"%s\"]}".formatted(lineId)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/customers/me/cart").with(buyer()))
                .andExpect(jsonPath("$.data.totalLineCount").value(1))
                .andExpect(jsonPath("$.data.groups[0].items[0].productName").value("양말"));

        // 전체 삭제
        mockMvc.perform(delete("/api/v1/customers/me/cart/all").with(buyer()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/customers/me/cart").with(buyer()))
                .andExpect(jsonPath("$.data.totalLineCount").value(0))
                .andExpect(jsonPath("$.data.groups").isEmpty());
    }

    private org.springframework.test.web.servlet.ResultActions add(UUID product, UUID combo, int quantity)
            throws Exception {
        return mockMvc.perform(post("/api/v1/customers/me/cart").with(buyer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"%s\",\"combinationId\":\"%s\",\"quantity\":%d}"
                                .formatted(product, combo, quantity)))
                .andExpect(status().isOk());
    }

    private static RequestPostProcessor buyer() {
        return user(BUYER).roles("USER");
    }

    private UUID seedProduct(String name, int price, int stock) {
        UUID productId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO product_schema.products
                       (id, seller_id, category_id, name, base_price, status, created_at, updated_at)
                VALUES (?, ?, 1, ?, ?, 'ON_SALE', now(), now())
                """, productId, SELLER, name, price);
        jdbc.update("""
                INSERT INTO product_schema.product_option_combinations
                       (id, product_id, combination_key, price, stock, is_available, created_at, updated_at)
                VALUES (?, ?, 'DEFAULT', ?, ?, true, now(), now())
                """, UUID.randomUUID(), productId, price, stock);
        return productId;
    }

    private UUID defaultCombination(UUID productId) {
        return jdbc.queryForObject(
                "SELECT id FROM product_schema.product_option_combinations WHERE product_id = ?", UUID.class, productId);
    }

    /**
     * infra/migration/migrate.sh 와 같은 방식 — 스키마마다 자기 history 와 독립 버전 시퀀스.
     */
    private static void migrate() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("db/migration"))) {
            root = root.getParent();
        }
        if (root == null) {
            throw new IllegalStateException("db/migration 디렉터리를 찾을 수 없습니다.");
        }
        for (String folder : SCHEMAS) {
            String schema = folder + "_schema";
            Flyway.configure()
                    .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                    .schemas(schema)
                    .defaultSchema(schema)
                    .table("flyway_schema_history")
                    .locations("filesystem:" + root.resolve("db/migration/" + folder))
                    .outOfOrder(true)
                    .load()
                    .migrate();
        }
    }
}
