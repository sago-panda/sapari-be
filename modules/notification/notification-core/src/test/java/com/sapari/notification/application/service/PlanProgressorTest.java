package com.sapari.notification.application.service;

import static com.sapari.notification.support.FanoutFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.CreateLiveSoonCommand;
import com.sapari.notification.command.PrepareLiveStartCommand;
import com.sapari.notification.command.StartLiveCommand;
import com.sapari.notification.domain.model.BatchMessage;
import com.sapari.notification.domain.model.FanoutLane;
import com.sapari.notification.domain.model.LaneBudget;
import com.sapari.notification.domain.model.LivePlanIds;
import com.sapari.notification.domain.model.TickReport;
import com.sapari.notification.port.LivePlanUseCase;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;
import com.sapari.notification.support.FanoutFixtures;
import com.sapari.notification.support.MutableClock;
import com.sapari.notification.support.RecordingBatchPublisher;

/**
 * 계획 진행기 한 회차. 시계는 가짜고 발행은 기록만 한다. 계획은 라이브 계획 서비스로 만든다.
 *
 * <p>예산은 테스트가 직접 준다(실제로는 리더의 레인 버킷이 정한다). 기기 몫은 넉넉하게 줘서, 끝낼 수 있는가
 * 판정을 보는 테스트 밖에서는 모든 계획이 끝낼 수 있게 둔다.
 */
@Import({LivePlanService.class, PlanProgressor.class, BatchLeaser.class, FanoutConfig.class, TimeProvider.class,
        PlanProgressorTest.Fakes.class})
@TestPropertySource(properties = {"sapari.notification.fanout.batch-size=2", "sapari.notification.fanout.lease=30s",
        "sapari.notification.fanout.devices-per-user=1.0", "sapari.notification.fanout.min-share=0.1"})
class PlanProgressorTest extends AbstractNotificationPersistenceTest {

    static final String PAYLOAD = "{\"title\":\"시작\"}";
    static final Instant T0 = Instant.parse("2030-01-01T00:00:00Z");
    static final double PLENTY = 1_000_000;

    @TestConfiguration
    static class Fakes {
        @Bean
        MutableClock clock() {
            return new MutableClock(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        }

        @Bean
        RecordingBatchPublisher publisher() {
            return new RecordingBatchPublisher();
        }
    }

    @Autowired
    PlanProgressor progressor;

    @Autowired
    LivePlanUseCase plans;

    @Autowired
    BatchLeaser leaser;

    @Autowired
    RecordingBatchPublisher publisher;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    FanoutFixtures fixtures;
    UUID room;
    Instant scheduledAt;

    @BeforeEach
    void setUp() {
        fixtures = new FanoutFixtures(jdbc);
        // 다른 테스트의 진행 중 계획이 예산을 나눠 가지지 않게 비운다(컨테이너를 JVM 안에서 공유한다).
        jdbc.update("DELETE FROM notification_schema.fanout_plans");
        progressor.reset();
        publisher.drain();
        room = UUID.randomUUID();
        scheduledAt = clock.instant().plus(10, ChronoUnit.MINUTES);
    }

    /** 미리 만든 묶음을 예산만큼 번호 순으로 꺼낸다. 꺼낸 묶음은 리스를 잡고 attempt 가 오른다. */
    @Test
    void 진행_중인_계획의_묶음을_예산만큼_꺼내_발행한다() {
        UUID planId = startedPlanWith(5);   // 묶음 3개: [MIN,u3) [u3,u5) [u5,끝)

        progressor.tick(budget(2));

        assertThat(publisher.drain()).extracting(BatchMessage::batchNo, BatchMessage::attempt)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, 1), org.assertj.core.groups.Tuple.tuple(2, 1));
        assertThat(fixtures.batches(planId)).extracting(FanoutFixtures.Batch::status)
                .containsExactly("PUBLISHED", "PUBLISHED", "PENDING");

        progressor.tick(budget(5));

        assertThat(publisher.drain()).extracting(BatchMessage::batchNo).containsExactly(3);
    }

    /** PREPARED(방이 아직 시작 안 함)는 묶음이 PENDING 이어도 꺼내지 않는다 — 시작 푸시가 10분 일찍 나간다. */
    @Test
    void 준비만_한_계획은_꺼내지_않는다() {
        fixtures.subscribe(room, user(room, 1), null);
        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));

        progressor.tick(budget(5));

        assertThat(publisher.drain()).isEmpty();
    }

    /**
     * 리스 안에서는 다시 꺼내지 않는다. 리스가 끝나면(펼치는 쪽이 죽었다) 다시 꺼내고 attempt 를 올린다. 리스는 DB
     * 시계라 가짜 시계 대신 lease_until 을 DB now() 기준으로 직접 옮겨 잰다.
     */
    @Test
    void 리스가_끝난_묶음만_다시_꺼낸다() {
        startedPlanWith(1);   // 묶음 1개
        progressor.tick(budget(5));
        assertThat(publisher.drain()).extracting(BatchMessage::attempt).containsExactly(1);

        assertThat(jdbc.queryForObject("""
                SELECT extract(epoch FROM lease_until - now()) FROM notification_schema.fanout_batches
                """, Double.class)).isBetween(25.0, 30.0);

        setLeaseFromDbNow("1 second");
        progressor.tick(budget(5));
        assertThat(publisher.drain()).isEmpty();

        setLeaseFromDbNow("-1 millisecond");
        progressor.tick(budget(5));
        assertThat(publisher.drain()).extracting(BatchMessage::attempt).containsExactly(2);
    }

    /**
     * 미리 만들지 않은 계획(SOON)은 꺼낼 때 묶음을 만든다. 남은 사람이 묶음 크기 이하면 끝이 열린 묶음을 만들고
     * next_batch_no 를 NULL 로 둔다 — 그 뒤로는 묶음을 더하지 않는다.
     */
    @Test
    void 미리_만들지_않은_계획은_꺼낼_때_묶음을_만들고_마지막은_끝을_연다() {
        for (int n = 1; n <= 5; n++) {
            fixtures.subscribe(room, user(room, n), null);
        }
        plans.createSoon(new CreateLiveSoonCommand(room, scheduledAt, PAYLOAD, "t", "m"));
        UUID planId = LivePlanIds.soon(room, scheduledAt);

        progressor.tick(budget(2));

        assertThat(publisher.drain()).extracting(BatchMessage::fromUserId, BatchMessage::toUserId).containsExactly(
                org.assertj.core.groups.Tuple.tuple(FanoutFixtures.MIN_UUID, user(room, 3)),
                org.assertj.core.groups.Tuple.tuple(user(room, 3), user(room, 5)));
        assertThat(fixtures.plan(planId).nextBatchNo()).isEqualTo(3);

        progressor.tick(budget(5));

        assertThat(publisher.drain()).extracting(BatchMessage::batchNo, BatchMessage::toUserId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(3, null));
        assertThat(fixtures.plan(planId).nextBatchNo()).isNull();

        progressor.tick(budget(5));

        assertThat(publisher.drain()).isEmpty();
        assertThat(fixtures.batches(planId)).hasSize(3);
    }

    /** ⓐ 열린 끝 묶음이 있고 모든 묶음을 펼쳤으면 끝낸다. 하나라도 남았으면 그대로 둔다. */
    @Test
    void 모든_묶음을_펼친_계획을_끝낸다() {
        UUID planId = startedPlanWith(3);   // 묶음 2개, 둘째가 열린 끝
        dispatch(planId, 1);

        progressor.tick(budget(0));
        assertThat(fixtures.plan(planId).status()).isEqualTo("ACTIVE");

        dispatch(planId, 2);
        progressor.tick(budget(0));
        assertThat(fixtures.plan(planId).status()).isEqualTo("DONE");
    }

    /** 미리 만들지 않은 계획은 열린 끝 묶음을 만들기 전에는 만든 묶음을 다 펼쳤어도 끝나지 않았다. */
    @Test
    void 열린_끝_묶음을_만들기_전에는_끝내지_않는다() {
        for (int n = 1; n <= 5; n++) {
            fixtures.subscribe(room, user(room, n), null);
        }
        plans.createSoon(new CreateLiveSoonCommand(room, scheduledAt, PAYLOAD, "t", "m"));
        UUID planId = LivePlanIds.soon(room, scheduledAt);
        progressor.tick(budget(1));
        dispatch(planId, 1);

        progressor.tick(budget(0));

        assertThat(fixtures.plan(planId).status()).isEqualTo("ACTIVE");
    }

    /** ⓑ 마감이 지나면 남은 묶음을 꺼내지 않고 끝낸다. 버린 묶음 수를 돌려준다(지표: 만료 폐기). */
    @Test
    void 마감이_지난_계획은_남은_묶음을_버리고_끝낸다() {
        UUID planId = startedPlanWith(5);   // 묶음 3개
        progressor.tick(budget(1));
        publisher.drain();

        clock.advance(Duration.ofMinutes(31));
        TickReport report = progressor.tick(budget(5));

        assertThat(publisher.drain()).isEmpty();
        assertThat(fixtures.plan(planId).status()).isEqualTo("DONE");
        assertThat(report.expiredPlans()).isEqualTo(1);
        assertThat(report.droppedBatches()).isEqualTo(3);
    }

    /**
     * 펜싱이 없어 옛 리더와 새 리더가 잠깐 겹칠 수 있다(I11). 같은 묶음을 둘 다 꺼냈다고 봐도 리스는 먼저 잡은
     * 쪽만 얻는다 — 뒤쪽은 발행하지 않는다.
     */
    @Test
    void 같은_묶음의_리스는_먼저_잡은_쪽만_얻는다() {
        UUID planId = startedPlanWith(1);

        assertThat(leaser.lease(planId, 1)).isPresent();
        assertThat(leaser.lease(planId, 1)).isEmpty();

        setLeaseFromDbNow("1 second");   // 후보 조회를 거치지 않고 리스 UPDATE 자신의 조건을 잰다
        assertThat(leaser.lease(planId, 1)).isEmpty();
    }

    /**
     * 끝낼 수 있는 계획끼리는 마감이 이른 쪽부터 꺼낸다. 다만 예산의 10% 는 맨 앞이 아닌 계획에 돌아가며 준다 —
     * 큰 계획 뒤에 선 작은 계획이 그 계획이 끝날 때까지 굶지 않게. 예산 2 면 다섯 회차에 한 번이다.
     */
    @Test
    void 마감이_이른_계획부터_꺼내되_예산의_10퍼센트는_다른_계획에_돌린다() {
        UUID soonRoom = UUID.randomUUID();
        for (int n = 1; n <= 20; n++) {
            fixtures.subscribe(soonRoom, user(soonRoom, n), null);
        }
        plans.createSoon(new CreateLiveSoonCommand(soonRoom, scheduledAt, PAYLOAD, "t", "m"));   // 마감 10분 뒤
        UUID later = startedPlanWith(1);                                                         // 마감 30분 뒤

        List<UUID> perTick = new java.util.ArrayList<>();
        for (int tick = 1; tick <= 5; tick++) {
            progressor.tick(budget(2));
            List<BatchMessage> sent = publisher.drain();
            assertThat(sent).hasSize(2);
            perTick.add(sent.stream().anyMatch(m -> m.planId().equals(later)) ? later : null);
        }

        assertThat(perTick).containsExactly(null, null, null, null, later);
    }

    /**
     * 몫으로 마감까지 끝낼 수 없는 계획은 EDF 앞자리에 두지 않는다 — 끝낼 수 있는 계획이 먼저 쓰고 남은 것만 받는다.
     * 그 계획은 수요 d 에서 빠지고 "끝낼 수 없는 계획 수" 로 센다.
     *
     * <p>몫 0.02기기/s: SOON(20명, 600초 남음)은 12기기까지만 보낼 수 있어 끝낼 수 없다. START(1명, 1,800초 남음)는
     * 36기기까지라 끝낼 수 있다. 수요 = 1 ÷ 1,800.
     */
    @Test
    void 끝낼_수_없는_계획은_남는_예산만_받고_수요에서_빠진다() {
        UUID soonRoom = UUID.randomUUID();
        for (int n = 1; n <= 20; n++) {
            fixtures.subscribe(soonRoom, user(soonRoom, n), null);
        }
        plans.createSoon(new CreateLiveSoonCommand(soonRoom, scheduledAt, PAYLOAD, "t", "m"));
        UUID feasible = startedPlanWith(1);
        Map<FanoutLane, LaneBudget> tight = Map.of(FanoutLane.FANOUT, new LaneBudget(1, 0.02),
                FanoutLane.CAMPAIGN, new LaneBudget(0, 0));

        TickReport first = progressor.tick(tight);

        assertThat(publisher.drain()).extracting(BatchMessage::planId).containsExactly(feasible);
        TickReport.LaneReport fanout = first.lanes().get(FanoutLane.FANOUT);
        assertThat(fanout.infeasiblePlans()).isEqualTo(1);
        assertThat(fanout.demandDevicesPerSecond()).isCloseTo(1.0 / 1800, org.assertj.core.data.Offset.offset(1e-6));

        progressor.tick(tight);

        assertThat(publisher.drain()).extracting(BatchMessage::planId)
                .containsExactly(LivePlanIds.soon(soonRoom, scheduledAt));
    }

    /**
     * 혼자서는 끝낼 수 있어도 마감이 이른 계획 뒤에 서면 못 끝낼 수 있다. 몫 0.02기기/s: SOON(11명, 600초)은
     * 11 ≤ 12 라 끝낼 수 있고, START(26명, 1,800초)는 혼자면 26 ≤ 36 이지만 앞의 11 을 더하면 37 > 36 이다.
     */
    @Test
    void 끝낼_수_있는가는_마감이_이른_계획들의_남은_양까지_더해_본다() {
        UUID soonRoom = UUID.randomUUID();
        for (int n = 1; n <= 11; n++) {
            fixtures.subscribe(soonRoom, user(soonRoom, n), null);
        }
        plans.createSoon(new CreateLiveSoonCommand(soonRoom, scheduledAt, PAYLOAD, "t", "m"));
        startedPlanWith(26);

        TickReport report = progressor.tick(Map.of(FanoutLane.FANOUT, new LaneBudget(0, 0.02),
                FanoutLane.CAMPAIGN, new LaneBudget(0, 0)));

        TickReport.LaneReport fanout = report.lanes().get(FanoutLane.FANOUT);
        assertThat(fanout.infeasiblePlans()).isEqualTo(1);
        assertThat(fanout.demandDevicesPerSecond()).isCloseTo(11.0 / 600, org.assertj.core.data.Offset.offset(1e-6));
    }

    /** 펼친 묶음만큼 남은 양이 줄어 끝낼 수 없던 계획이 끝낼 수 있게 된다. 40명 → 묶음 셋(6명) 펼침 → 34 ≤ 36. */
    @Test
    void 펼친_묶음만큼_남은_양이_줄어든다() {
        UUID planId = startedPlanWith(40);
        Map<FanoutLane, LaneBudget> judgeOnly = Map.of(FanoutLane.FANOUT, new LaneBudget(0, 0.02),
                FanoutLane.CAMPAIGN, new LaneBudget(0, 0));
        assertThat(progressor.tick(judgeOnly).lanes().get(FanoutLane.FANOUT).infeasiblePlans()).isEqualTo(1);

        for (int batchNo = 1; batchNo <= 3; batchNo++) {
            dispatch(planId, batchNo);
        }

        assertThat(progressor.tick(judgeOnly).lanes().get(FanoutLane.FANOUT).infeasiblePlans()).isZero();
    }

    /**
     * 캠페인 계획의 대상은 마케팅 동의자다(설정 행의 marketing_consented_at). 동의 안 한 사람은 경계에 세지 않는다.
     * 캠페인 계획을 만드는 쪽은 아직 없어(P4) 계획 행을 직접 넣는다.
     */
    @Test
    void 캠페인_계획의_묶음은_마케팅_동의자로_나눈다() {
        jdbc.update("DELETE FROM notification_schema.notification_settings");
        UUID base = UUID.randomUUID();
        for (int n = 1; n <= 4; n++) {
            jdbc.update("""
                    INSERT INTO notification_schema.notification_settings
                        (user_id, marketing_enabled, marketing_consented_at, created_at, updated_at)
                    VALUES (?, ?, ?, now(), now())
                    """, user(base, n), n != 2, n != 2 ? java.sql.Timestamp.from(clock.instant()) : null);
        }
        UUID planId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.fanout_plans (plan_id, lane, type, status, deadline, payload, next_batch_no)
                VALUES (?, 'CAMPAIGN', 'MARKETING', 'ACTIVE', ?, '{}', 1)
                """, planId, java.sql.Timestamp.from(clock.instant().plus(6, ChronoUnit.HOURS)));

        progressor.tick(Map.of(FanoutLane.FANOUT, new LaneBudget(0, PLENTY), FanoutLane.CAMPAIGN,
                new LaneBudget(5, PLENTY)));

        assertThat(publisher.drain()).extracting(BatchMessage::fromUserId, BatchMessage::toUserId).containsExactly(
                org.assertj.core.groups.Tuple.tuple(FanoutFixtures.MIN_UUID, user(base, 4)),
                org.assertj.core.groups.Tuple.tuple(user(base, 4), null));
    }

    /**
     * 묶음 수가 예산보다 많으면 회차마다 다음 번호로 넘어간다. 리스 중인 묶음은 낮은 번호에 쌓이므로, 후보 조회가
     * 그것을 거르지 않으면 LIMIT 이 리스 중인 묶음으로 차서 리스가 끝날 때까지 아무것도 꺼내지 못한다.
     */
    @Test
    void 묶음이_예산보다_많으면_회차마다_다음_번호로_넘어간다() {
        startedPlanWith(10);   // 묶음 5개

        List<List<Integer>> perTick = new java.util.ArrayList<>();
        for (int tick = 1; tick <= 3; tick++) {
            progressor.tick(budget(2));
            perTick.add(publisher.drain().stream().map(BatchMessage::batchNo).toList());
        }

        assertThat(perTick).containsExactly(List.of(1, 2), List.of(3, 4), List.of(5));
    }

    /**
     * 진행 중에도 명단이 는다(시작 뒤 신청). 대상 수를 처음 센 값으로 계속 쓰면 끝낼 수 있다고 낙관한다 — 다시 세는
     * 주기가 지나면 늘어난 명단으로 판정한다. 몫 0.02: 30명은 1,800초에 36 까지라 끝낼 수 있고, 40명이 되면
     * 1,739초에 34.8 까지라 못 끝낸다.
     */
    @Test
    void 대상_수는_주기마다_다시_센다() {
        startedPlanWith(30);
        Map<FanoutLane, LaneBudget> judgeOnly = Map.of(FanoutLane.FANOUT, new LaneBudget(0, 0.02),
                FanoutLane.CAMPAIGN, new LaneBudget(0, 0));
        assertThat(progressor.tick(judgeOnly).lanes().get(FanoutLane.FANOUT).infeasiblePlans()).isZero();

        for (int n = 31; n <= 40; n++) {
            fixtures.subscribe(room, user(room, n), null);
        }
        clock.advance(PlanProgressor.AUDIENCE_RECOUNT.plusSeconds(1));

        assertThat(progressor.tick(judgeOnly).lanes().get(FanoutLane.FANOUT).infeasiblePlans()).isEqualTo(1);
    }

    private void setLeaseFromDbNow(String offset) {
        jdbc.update("UPDATE notification_schema.fanout_batches SET lease_until = now() + CAST(? AS interval)", offset);
    }

    private void dispatch(UUID planId, int batchNo) {
        jdbc.update("""
                UPDATE notification_schema.fanout_batches SET status = 'DISPATCHED', dispatched_at = now()
                WHERE plan_id = ? AND batch_no = ?
                """, planId, batchNo);
    }

    private UUID startedPlanWith(int subscribers) {
        for (int n = 1; n <= subscribers; n++) {
            fixtures.subscribe(room, user(room, n), null);
        }
        plans.prepareStart(new PrepareLiveStartCommand(room, scheduledAt, PAYLOAD));
        plans.start(new StartLiveCommand(room, scheduledAt, UUID.randomUUID(), clock.instant(), PAYLOAD, "t", "m"));
        return LivePlanIds.start(room, scheduledAt);
    }

    private static Map<FanoutLane, LaneBudget> budget(int fanoutBatches) {
        return Map.of(FanoutLane.FANOUT, new LaneBudget(fanoutBatches, PLENTY),
                FanoutLane.CAMPAIGN, new LaneBudget(0, PLENTY));
    }
}
