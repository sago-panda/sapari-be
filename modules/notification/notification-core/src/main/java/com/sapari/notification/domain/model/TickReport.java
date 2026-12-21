package com.sapari.notification.domain.model;

import java.util.Map;

/**
 * 진행기 한 회차의 결과. 과부하 판정과 지표의 입력이다.
 *
 * @param expiredPlans   마감이 지나 끝낸 계획 수
 * @param droppedBatches 그 계획들에서 펼치지 못하고 버린 묶음 수(지표: 만료 폐기)
 */
public record TickReport(Map<FanoutLane, LaneReport> lanes, int expiredPlans, int droppedBatches) {

    /**
     * @param published                이번 회차에 발행한 묶음 수
     * @param demandDevicesPerSecond   끝낼 수 있는 계획마다 남은 기기 수 ÷ 남은 시간의 합(과부하 판정의 수요 d)
     * @param infeasiblePlans          끝낼 수 없다고 판정한 계획 수
     */
    public record LaneReport(int published, double demandDevicesPerSecond, int infeasiblePlans) {
    }
}
