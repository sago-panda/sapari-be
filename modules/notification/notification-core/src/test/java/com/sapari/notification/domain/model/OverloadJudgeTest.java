package com.sapari.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.sapari.notification.domain.model.OverloadJudge.Observation;

/**
 * 과부하 단계 판정. S = 9,000 기기/s, B_max = C_max = 1,000, 올리기 30초 · 내리기 60초 · 램프업 60초.
 * 관측은 5초마다 넣는다.
 */
class OverloadJudgeTest {

    static final double S = 9_000;
    static final OverloadPolicy POLICY = new OverloadPolicy(Duration.ofSeconds(30), Duration.ofSeconds(60),
            Duration.ofSeconds(60), 1_000, 1_000);
    static final Instant T0 = Instant.parse("2030-01-01T00:00:00Z");

    OverloadState state = OverloadState.initial();
    Instant now = T0;
    /** 지금까지 관측한 가장 높은 단계 — 마지막 값만 보면 올랐다 내려온 진동을 놓친다. */
    int highest;

    /** 수요 d(레인별)와 끝낼 수 없는 계획 수(레인별)로 관측 하나. */
    void observe(double individual, double bulk, double fanout, double campaign, int fanoutInfeasible,
                 int campaignInfeasible) {
        state = OverloadJudge.next(state, new Observation(now, S,
                Map.of(DeliveryLane.INDIVIDUAL, individual, DeliveryLane.BULK, bulk, DeliveryLane.FANOUT, fanout,
                        DeliveryLane.CAMPAIGN, campaign),
                Map.of(DeliveryLane.FANOUT, fanoutInfeasible, DeliveryLane.CAMPAIGN, campaignInfeasible)), POLICY);
        highest = Math.max(highest, state.stage());
    }

    /** 같은 관측을 seconds 동안 5초마다 넣는다(첫 관측은 지금). */
    void hold(int seconds, double individual, double bulk, double fanout, double campaign, int fanoutInfeasible,
              int campaignInfeasible) {
        for (int t = 0; t < seconds; t += 5) {
            observe(individual, bulk, fanout, campaign, fanoutInfeasible, campaignInfeasible);
            now = now.plusSeconds(5);
        }
    }

    @Test
    void 수요가_상한을_30초_넘으면_한_단계_오른다() {
        hold(30, 3_000, 1_000, 5_000, 1_000, 0, 0);   // U = 10,000 > 9,000, 관측 6번(0~25초)
        assertThat(state.stage()).isZero();

        observe(3_000, 1_000, 5_000, 1_000, 0, 0);    // 30초째
        assertThat(state.stage()).isEqualTo(1);
    }

    @Test
    void 수요가_내려가면_올리기_시계가_처음부터_다시_간다() {
        hold(25, 3_000, 1_000, 5_000, 1_000, 0, 0);
        hold(5, 1_000, 1_000, 5_000, 1_000, 0, 0);    // U = 8,000 — 끊김
        hold(25, 3_000, 1_000, 5_000, 1_000, 0, 0);

        assertThat(state.stage()).isZero();
    }

    /** fanout 이 넘치면 d 에는 남지 않고(끝낼 수 있는 계획만 넣는다) 끝낼 수 없는 계획으로 드러난다. */
    @Test
    void 끝낼_수_없는_fanout_계획이_30초_있으면_오른다() {
        hold(30, 1_000, 1_000, 4_000, 1_000, 2, 0);   // U = 7,000 < S
        observe(1_000, 1_000, 4_000, 1_000, 2, 0);

        assertThat(state.stage()).isEqualTo(1);
    }

    /**
     * 단계 1 에서 campaign 은 멈춰 있다. 멈춘 campaign 계획은 남은 시간만 줄어 끝낼 수 없게 되고 d 도 커지지만,
     * 그걸 세면 단계 2 로 잘못 오른다 — 올리기는 멈추지 않은 레인의 d 와 fanout 레인의 수만 본다.
     */
    @Test
    void 멈춘_campaign_계획_때문에_단계_2_로_오르지_않는다() {
        state = OverloadState.resume(1);

        hold(300, 1_000, 1_000, 6_500, 50_000, 0, 3);   // 멈춘 campaign d 50,000 · 끝낼 수 없는 campaign 3

        assertThat(highest).isEqualTo(1);
    }

    /**
     * 멈춘 레인의 수요는 멈춘 동안 줄 수 없다(bulk 는 적체가 늘기만 한다). 그 값을 빼야 내리는 조건이 멈춘 상태에서
     * 참이 될 수 있다(I10). 단계 2 → 1 은 S − U ≥ B_max 가 60초.
     */
    @Test
    void 멈춘_bulk_의_적체는_내리기를_막지_않는다() {
        state = OverloadState.resume(2);

        hold(60, 1_000, 80_000, 6_000, 40_000, 0, 0);   // 멈춘 bulk·campaign 을 빼면 U = 7,000, S − U = 2,000
        assertThat(state.stage()).isEqualTo(2);

        observe(1_000, 80_000, 6_000, 40_000, 0, 0);
        assertThat(state.stage()).isEqualTo(1);
    }

    @Test
    void 여유가_되살릴_레인의_상한보다_작으면_내리지_않는다() {
        state = OverloadState.resume(1);

        hold(300, 1_000, 1_000, 6_500, 0, 0, 0);   // U = 8,500, S − U = 500 < C_max

        assertThat(state.stage()).isEqualTo(1);
    }

    /**
     * 내리기는 보조 신호를 보지 않는다 — 보면 멈춘 동안 참이 될 수 없는 조건이 생길 수 있다(I10). 올리기가 없는
     * 단계 2 에서 잰다(단계 1 이면 보조 신호로 30초째 먼저 오른다).
     */
    @Test
    void 내리기는_끝낼_수_없는_계획을_보지_않는다() {
        state = OverloadState.resume(2);

        hold(60, 1_000, 1_000, 5_000, 0, 2, 0);   // 멈춘 bulk·campaign 을 빼면 U = 6,000, S − U = 3,000
        observe(1_000, 1_000, 5_000, 0, 2, 0);

        assertThat(state.stage()).isEqualTo(1);
    }

    /**
     * 되살린 뒤 60초는 올리지 않는다 — 적체를 거의 못 뺀 채 다시 멈추고 되살리기만 반복하지 않게. 램프업 동안은
     * 올리기 시계도 돌지 않는다 — 끝나는 순간 바로 오르지 않고 그때부터 30초를 다시 센다.
     */
    @Test
    void 되살린_뒤_램프업_동안은_오르지_않는다() {
        state = OverloadState.resume(1);
        hold(65, 1_000, 1_000, 5_000, 0, 0, 0);   // 60초째에 0 으로 내려간다
        assertThat(state.stage()).isZero();

        hold(55, 3_000, 1_000, 5_000, 1_000, 0, 0);   // 램프업 안 — 오르지 않는다
        assertThat(state.stage()).isZero();

        hold(30, 3_000, 1_000, 5_000, 1_000, 0, 0);   // 램프업이 끝난 뒤 30초
        observe(3_000, 1_000, 5_000, 1_000, 0, 0);
        assertThat(state.stage()).isEqualTo(1);
    }

    /** 남은 레인(individual·fanout)은 단계로 멈추지 않는다 — 더 올려도 할 일이 없다. */
    @Test
    void 단계는_2_를_넘지_않는다() {
        state = OverloadState.resume(2);

        hold(300, 5_000, 0, 9_000, 0, 4, 0);

        assertThat(state.stage()).isEqualTo(2);
    }

    /**
     * 100만 명 방 넷(가짜 시계). fanout 이 넘쳐 끝낼 수 없는 계획이 생기면 보조 신호로 단계 1(campaign 정지)에
     * 오른다. 정지로 fanout 몫이 늘어 계획이 다시 끝낼 수 있게 되면, 멈춘 campaign 계획이 끝낼 수 없게 되어도
     * 단계 2 로 오르지 않는다. 여유(S − U = 500)가 C_max 보다 작아 내려가지도 않는다.
     */
    @Test
    void 큰_방_넷이_겹치면_campaign_만_멈추고_거기서_머문다() {
        hold(30, 1_000, 1_000, 5_000, 1_000, 3, 0);
        observe(1_000, 1_000, 5_000, 1_000, 3, 0);
        assertThat(state.stage()).isEqualTo(1);
        now = now.plusSeconds(5);

        hold(600, 1_000, 1_000, 6_500, 30_000, 0, 1);

        assertThat(highest).isEqualTo(1);
        assertThat(state.stage()).isEqualTo(1);
    }
}
