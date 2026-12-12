package com.sapari.notification.application.service;

import static com.sapari.notification.support.FanoutFixtures.MIN_UUID;
import static com.sapari.notification.support.FanoutFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import com.sapari.notification.command.CreateLiveSoonCommand;
import com.sapari.notification.command.PrepareLiveStartCommand;
import com.sapari.notification.domain.model.LivePlanIds;
import com.sapari.notification.port.LivePlanUseCase;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.support.FanoutFixtures;
import com.sapari.notification.support.FanoutFixtures.Batch;

/** 라이브 계획 — T-10 의 SOON·START 준비, 시작, 재예약. */
@Import({LivePlanService.class, FanoutConfig.class})
@TestPropertySource(properties = "sapari.notification.fanout.batch-size=3")
class LivePlanServiceTest extends AbstractNotificationPersistenceTest {

    static final String PAYLOAD = "{\"title\":\"곧 시작\"}";

    @Autowired
    LivePlanUseCase plans;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    com.sapari.notification.domain.repository.FanoutPlanRepository planRepository;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactionManager;

    FanoutFixtures fixtures;
    UUID room;
    Instant scheduledAt;

    @BeforeEach
    void setUp() {
        fixtures = new FanoutFixtures(jdbc);
        room = UUID.randomUUID();
        scheduledAt = Instant.now().plus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
    }

    /** 끊은 사람은 경계 계산에서 빠지고, 마지막 묶음은 끝이 열려 있다(그 뒤 신청자도 들어간다). */
    @Test
    void START_준비는_구독자를_묶음_크기로_나눠_빈틈없이_덮는다() {
        for (int n = 1; n <= 8; n++) {
            fixtures.subscribe(room, user(room, n), n == 2 ? Instant.now() : null);   // 2번은 끊음 — 세지 않는다
        }

        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));

        UUID planId = LivePlanIds.start(room, scheduledAt);
        assertThat(fixtures.batches(planId)).containsExactly(
                new Batch(1, MIN_UUID, user(room, 5), "PENDING", 0),
                new Batch(2, user(room, 5), user(room, 8), "PENDING", 0),
                new Batch(3, user(room, 8), null, "PENDING", 0));
        FanoutFixtures.Plan plan = fixtures.plan(planId);
        assertThat(plan.status()).isEqualTo("PREPARED");
        assertThat(plan.nextBatchNo()).isNull();
        assertThat(plan.type()).isEqualTo("LIVE_STARTING");
    }

    @Test
    void 구독자가_없어도_열린_묶음_하나를_만든다() {
        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));

        assertThat(fixtures.batches(LivePlanIds.start(room, scheduledAt)))
                .containsExactly(new Batch(1, MIN_UUID, null, "PENDING", 0));
    }

    /** 다시 불려도(겹친 ④·재시도) 계획 행이 이미 있으면 아무것도 쓰지 않는다. */
    @Test
    void 이미_준비한_계획은_다시_준비하지_않는다() {
        fixtures.subscribe(room, user(room, 1), null);
        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));
        for (int n = 2; n <= 7; n++) {
            fixtures.subscribe(room, user(room, n), null);
        }

        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));

        assertThat(fixtures.batches(LivePlanIds.start(room, scheduledAt)))
                .containsExactly(new Batch(1, MIN_UUID, null, "PENDING", 0));
    }

    /**
     * 다른 준비가 같은 계획 행을 쓰고 아직 커밋하지 않았으면 기다린다. 앞이 커밋하면 이쪽은 명단을 읽지 않고
     * 끝난다(앞이 쓴 것만 남는다), 롤백하면 이쪽이 준비한다.
     */
    @Test
    void 겹친_준비는_앞_준비가_커밋하면_아무것도_쓰지_않는다() throws Exception {
        fixtures.subscribe(room, user(room, 1), null);
        UUID planId = LivePlanIds.start(room, scheduledAt);
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            insertPreparedPlan(other, planId);

            CompletableFuture<Void> mine = CompletableFuture.runAsync(
                    () -> plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD)));
            Thread.sleep(300);
            assertThat(mine).isNotDone();

            other.commit();
            mine.get(5, TimeUnit.SECONDS);
        }

        assertThat(fixtures.batches(planId)).isEmpty();
    }

    @Test
    void 겹친_준비는_앞_준비가_롤백하면_이쪽이_준비한다() throws Exception {
        fixtures.subscribe(room, user(room, 1), null);
        UUID planId = LivePlanIds.start(room, scheduledAt);
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            insertPreparedPlan(other, planId);

            CompletableFuture<Void> mine = CompletableFuture.runAsync(
                    () -> plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD)));
            Thread.sleep(300);
            assertThat(mine).isNotDone();

            other.rollback();
            mine.get(5, TimeUnit.SECONDS);
        }

        assertThat(fixtures.batches(planId)).containsExactly(new Batch(1, MIN_UUID, null, "PENDING", 0));
        assertThat(fixtures.plan(planId).status()).isEqualTo("PREPARED");
    }

    /**
     * 묶음은 평범한 INSERT 다(I16). 게이트를 지나간 준비가 둘이면 서로 다른 경계로 같은 번호를 쓰는데, 뒤쪽이
     * 실패해 통째로 롤백돼야 앞쪽 구간이 온전히 남는다. 덮어쓰거나 건너뛰면 두 경계 사이가 어느 묶음에도 없다.
     */
    @Test
    void 같은_번호의_묶음은_두_번_쓸_수_없다() {
        UUID planId = LivePlanIds.start(room, scheduledAt);
        jdbc.update("""
                INSERT INTO notification_schema.fanout_plans (plan_id, lane, type, status, deadline, payload)
                VALUES (?, 'FANOUT', 'LIVE_STARTING', 'PREPARED', now(), '{}')
                """, planId);
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(s -> planRepository.insertPendingBatch(planId, 1, MIN_UUID, user(room, 4)));

        assertThatThrownBy(() -> tx.executeWithoutResult(
                s -> planRepository.insertPendingBatch(planId, 1, MIN_UUID, user(room, 5))))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    private static void insertPreparedPlan(Connection connection, UUID planId) throws Exception {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO notification_schema.fanout_plans (plan_id, lane, type, status, deadline, payload)
                VALUES (?, 'FANOUT', 'LIVE_STARTING', 'PREPARED', now(), '{}')
                """)) {
            insert.setObject(1, planId);
            insert.executeUpdate();
        }
    }

    /** SOON 은 바로 진행한다 — 묶음은 진행기가 만든다(next_batch_no = 1). 알림함에는 브로드캐스트 1행. */
    @Test
    void SOON_은_진행할_계획과_브로드캐스트를_쓴다() {
        plans.createSoon(soon());

        UUID planId = LivePlanIds.soon(room, scheduledAt);
        FanoutFixtures.Plan plan = fixtures.plan(planId);
        assertThat(plan.status()).isEqualTo("ACTIVE");
        assertThat(plan.nextBatchNo()).isEqualTo(1);
        assertThat(plan.deadline()).isEqualTo(scheduledAt);
        assertThat(fixtures.batches(planId)).isEmpty();
        assertThat(fixtures.broadcasts(planId)).singleElement().satisfies(b -> {
            assertThat(b.type()).isEqualTo("LIVE_STARTING_SOON");
            assertThat(b.audienceRef()).isEqualTo(room);
            assertThat(b.createdAt()).isEqualTo(scheduledAt.minus(10, ChronoUnit.MINUTES));
            assertThat(b.audienceUntil()).isEqualTo(scheduledAt);
        });
    }

    /** 겹친 ④·재시도는 오류 없이 조용히 끝난다 — 브로드캐스트 유니크 위반까지 가지 않는다. */
    @Test
    void SOON_을_다시_만들면_아무것도_쓰지_않는다() {
        plans.createSoon(soon());

        plans.createSoon(soon());

        assertThat(fixtures.broadcasts(LivePlanIds.soon(room, scheduledAt))).hasSize(1);
    }

    @Test
    void 겹친_SOON_은_앞이_커밋하면_브로드캐스트를_쓰지_않는다() throws Exception {
        UUID planId = LivePlanIds.soon(room, scheduledAt);
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            insertPreparedPlan(other, planId);

            CompletableFuture<Void> mine = CompletableFuture.runAsync(() -> plans.createSoon(soon()));
            Thread.sleep(300);
            assertThat(mine).isNotDone();

            other.commit();
            mine.get(5, TimeUnit.SECONDS);
        }

        assertThat(fixtures.broadcasts(planId)).isEmpty();
    }

    private CreateLiveSoonCommand soon() {
        return new CreateLiveSoonCommand(room, scheduledAt, PAYLOAD, "곧 시작", "10분 뒤 시작합니다");
    }

    @Test
    void 페이로드가_4KB_를_넘으면_명령을_만들_수_없다() {
        String big = "{\"title\":\"" + "가".repeat(1366) + "\"}";   // 3바이트 × 1366 + 12 = 4,110바이트

        assertThatThrownBy(() -> new PrepareLiveStartCommand(room, scheduledAt, big))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
