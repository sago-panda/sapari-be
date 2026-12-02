package com.sapari.liveapp.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.liveapp.support.LiveAppContextFixture;
import com.sapari.liveapp.support.LiveSchemaFixture;

import com.sapari.live.application.port.LiveChatCounter;
import com.sapari.live.application.port.LiveMediaManager;
import com.sapari.live.infrastructure.persistence.entity.LiveRoomEntity;
import com.sapari.live.infrastructure.persistence.repository.LiveRoomJpaRepository;
import com.sapari.live.port.SettleChatCountsUseCase;

/**
 * 채팅 수 확정이 실제 DB 에서 고르는 방과 쓰는 값(SPR-229). 채팅 저장소는 목으로 바꾼다 — 세는 규칙은 chat 쪽 포트가
 * 가진다. 확정 잡은 내려 두고 유스케이스를 직접 부른다.
 */
@SpringBootTest(properties = {
        "live.chat-count.settle.enabled=false",
        "live.reconcile.enabled=false",
        "live.list.refresh.enabled=false"})
@Testcontainers
@DisplayName("채팅 수 확정 — 종료된 방만, 한 번만, 엔티티 저장에 지워지지 않게")
class ChatCountSettleIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16.15");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4").withExposedPorts(6379);

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @DynamicPropertySource
    static void requiredConfig(DynamicPropertyRegistry registry) {
        LiveAppContextFixture.register(registry);
    }

    @BeforeAll
    static void createSchema() throws Exception {
        LiveSchemaFixture.apply(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    @MockitoBean
    LiveMediaManager liveMediaManager;

    @MockitoBean
    LiveChatCounter liveChatCounter;

    @Autowired
    SettleChatCountsUseCase settleChatCountsUseCase;

    @Autowired
    LiveRoomJpaRepository liveRoomJpaRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private final Instant now = Instant.now();

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE live_schema.live_rooms CASCADE");
        given(liveChatCounter.countMessages(any())).willReturn(7L);
    }

    @Test
    @DisplayName("방송했던 Ended·Cancelled 방 중 종료 DELAY 가 지난 미확정 방만 센다")
    void settlesOnlyFinishedBroadcasts() {
        UUID ended = insertRoom("ENDED", now.minusSeconds(3600), now.minusSeconds(600), null);
        UUID adminCancelled = insertRoom("CANCELLED", now.minusSeconds(3600), now.minusSeconds(400), null);
        UUID cancelledBeforeStart = insertRoom("CANCELLED", null, now.minusSeconds(600), null);
        UUID justEnded = insertRoom("ENDED", now.minusSeconds(3600), now.minusSeconds(200), null);
        UUID live = insertRoom("LIVE", now.minusSeconds(3600), null, null);
        UUID alreadySettled = insertRoom("ENDED", now.minusSeconds(7200), now.minusSeconds(3600), now.minusSeconds(3000));

        assertThat(settleChatCountsUseCase.settle()).isEqualTo(2);

        assertThat(chatCount(ended)).isEqualTo(7);
        assertThat(chatCount(adminCancelled)).isEqualTo(7);
        assertThat(countedAt(ended)).isNotNull();
        assertThat(countedAt(cancelledBeforeStart)).isNull();
        assertThat(countedAt(justEnded)).isNull();
        assertThat(countedAt(live)).isNull();
        assertThat(chatCount(alreadySettled)).isZero();
    }

    @Test
    @DisplayName("한 번 확정한 방은 다시 쓰지 않고, updated_at 도 건드리지 않는다")
    void settlesOnceWithoutTouchingUpdatedAt() {
        UUID ended = insertRoom("ENDED", now.minusSeconds(3600), now.minusSeconds(600), null);
        Timestamp updatedBefore = updatedAt(ended);

        settleChatCountsUseCase.settle();
        given(liveChatCounter.countMessages(ended)).willReturn(99L);

        assertThat(settleChatCountsUseCase.settle()).isZero();
        assertThat(chatCount(ended)).isEqualTo(7);
        assertThat(updatedAt(ended)).isEqualTo(updatedBefore);
    }

    @Test
    @DisplayName("확정 뒤 엔티티로 방을 저장해도 채팅 수가 0 으로 되돌아가지 않는다")
    void entitySaveDoesNotOverwriteChatCount() {
        UUID ended = insertRoom("ENDED", now.minusSeconds(3600), now.minusSeconds(600), null);
        LiveRoomEntity loadedBeforeSettle = liveRoomJpaRepository.findById(ended).orElseThrow();

        settleChatCountsUseCase.settle();
        loadedBeforeSettle.updateTitle("제목 수정");
        liveRoomJpaRepository.save(loadedBeforeSettle);

        assertThat(chatCount(ended)).isEqualTo(7);
    }

    private UUID insertRoom(String status, Instant startedAt, Instant endedAt, Instant chatCountedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO live_schema.live_rooms
                    (id, seller_id, title, seller_nickname, status, started_at, ended_at, chat_counted_at,
                     created_at, updated_at)
                VALUES (?, ?, '방', '판매자', ?, ?, ?, ?, ?, ?)
                """, id, UUID.randomUUID(), status, ts(startedAt), ts(endedAt), ts(chatCountedAt),
                ts(now.minusSeconds(86400)), ts(now.minusSeconds(86400)));
        return id;
    }

    private int chatCount(UUID id) {
        return jdbcTemplate.queryForObject("SELECT chat_count FROM live_schema.live_rooms WHERE id = ?", Integer.class, id);
    }

    private Timestamp countedAt(UUID id) {
        return row(id).get("chat_counted_at") instanceof Timestamp t ? t : null;
    }

    private Timestamp updatedAt(UUID id) {
        return (Timestamp) row(id).get("updated_at");
    }

    private Map<String, Object> row(UUID id) {
        return jdbcTemplate.queryForMap("SELECT chat_counted_at, updated_at FROM live_schema.live_rooms WHERE id = ?", id);
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
