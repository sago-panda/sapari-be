package com.sapari.notification.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * 과부하 단계 판정(순수 함수). 관측 하나를 받아 다음 상태를 돌려준다.
 *
 * <p>판정의 U 는 멈추지 않은 레인의 d 합이다 — 멈춘 레인의 수요는 멈춘 동안 줄 수 없어(bulk 는 적체가 늘기만 하고
 * 멈춘 campaign 계획은 남은 시간만 준다), 넣으면 되살아나야 줄어드는 값이 되살리는 조건이 되어 그 단계에서
 * 나오지 못한다(I10). 같은 이유로 올리기의 보조 신호는 fanout 레인의 끝낼 수 없는 계획만 센다.
 */
public final class OverloadJudge {

    private OverloadJudge() {
    }

    /**
     * @param supply     S — 전역 버킷이 허용하는 기기/s
     * @param demand     레인별 d(기기/s)
     * @param infeasible 레인별 끝낼 수 없는 계획 수
     */
    public record Observation(Instant at, double supply, Map<DeliveryLane, Double> demand,
                              Map<DeliveryLane, Integer> infeasible) {
    }

    public static OverloadState next(OverloadState state, Observation observation, OverloadPolicy policy) {
        Instant now = observation.at();
        int stage = state.stage();
        double used = 0;
        for (DeliveryLane lane : DeliveryLane.values()) {
            if (!paused(lane, stage)) {
                used += observation.demand().getOrDefault(lane, 0.0);
            }
        }
        double supply = observation.supply();

        boolean rampingUp = state.rampUpUntil() != null && now.isBefore(state.rampUpUntil());
        boolean raising = stage < OverloadState.MAX_STAGE && !rampingUp
                && (used > supply || observation.infeasible().getOrDefault(DeliveryLane.FANOUT, 0) > 0);
        boolean lowering = stage > 0 && supply - used >= revivedLaneMax(stage, policy);

        Instant raisingSince = raising ? since(state.raisingSince(), now) : null;
        Instant loweringSince = lowering ? since(state.loweringSince(), now) : null;
        Instant rampUpUntil = rampingUp ? state.rampUpUntil() : null;

        if (raisingSince != null && held(raisingSince, now, policy.raiseAfter())) {
            return new OverloadState(stage + 1, null, null, null);
        }
        if (loweringSince != null && held(loweringSince, now, policy.lowerAfter())) {
            return new OverloadState(stage - 1, null, null, now.plus(policy.rampUp()));
        }
        return new OverloadState(stage, raisingSince, loweringSince, rampUpUntil);
    }

    private static boolean paused(DeliveryLane lane, int stage) {
        return switch (lane) {
            case CAMPAIGN -> stage >= 1;
            case BULK -> stage >= 2;
            case INDIVIDUAL, FANOUT -> false;
        };
    }

    /** 내리면 되살아나는 레인의 상한 — 되살린 직후 U 는 많아야 이만큼 늘어 S 이하다. */
    private static double revivedLaneMax(int stage, OverloadPolicy policy) {
        return stage == 2 ? policy.bulkMax() : policy.campaignMax();
    }

    private static Instant since(Instant previous, Instant now) {
        return previous == null ? now : previous;
    }

    private static boolean held(Instant since, Instant now, Duration duration) {
        return Duration.between(since, now).compareTo(duration) >= 0;
    }
}
