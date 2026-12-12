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
@TestPropertySource(properties = {"sapari.notification.fanout.batch-size=2", "sapari.notification.fanout.lease=30s"})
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

    /** 리스 안에서는 다시 꺼내지 않는다. 리스가 끝나면(펼치는 쪽이 죽었다) 다시 꺼내고 attempt 를 올린다. */
    @Test
    void 리스가_끝난_묶음만_다시_꺼낸다() {
        startedPlanWith(1);   // 묶음 1개
        progressor.tick(budget(5));
        assertThat(publisher.drain()).extracting(BatchMessage::attempt).containsExactly(1);

        clock.advance(Duration.ofSeconds(29));
        progressor.tick(budget(5));
        assertThat(publisher.drain()).isEmpty();

        clock.advance(Duration.ofSeconds(2));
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

        assertThat(leaser.lease(planId, 1, clock.instant())).isPresent();
        assertThat(leaser.lease(planId, 1, clock.instant())).isEmpty();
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
