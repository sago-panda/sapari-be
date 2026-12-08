package com.sapari.notificationapp.partition;

import lombok.extern.slf4j.Slf4j;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 알림함 두 테이블({@code notifications}·{@code notification_broadcasts})의 월 파티션을 앞으로
 * {@link #MONTHS_AHEAD} 달까지 늘 만들어 둔다. 파티션이 없는 달의 행은 INSERT 가 바로 실패한다.
 *
 * <p>이름·경계(UTC 월)는 마이그레이션이 만든 DB 함수 {@code ensure_monthly_partitions} 한 자리에 있고,
 * 이 잡은 그것을 부르기만 한다. 여러 인스턴스가 동시에 불러도 함수 안의 트랜잭션 advisory lock 이 한 번에
 * 하나만 들여, 같은 파티션을 두 번 만들려다 실패하지 않는다 — 그래서 이 잡에는 ShedLock 이 없다.
 */
@Slf4j
public class MonthlyPartitionJob {

    /** 이번 달 뒤로 몇 달치를 미리 만드는가. 생성 잡이 멈춰도 "남은 개월 수" 지표가 울릴 여유가 된다. */
    public static final int MONTHS_AHEAD = 3;

    private final JdbcTemplate jdbcTemplate;

    public MonthlyPartitionJob(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 모자란 파티션을 만들고 만든 수를 돌려준다. 다 있으면 0. */
    public int ensureAhead() {
        Integer created = jdbcTemplate.queryForObject(
                "SELECT notification_schema.ensure_monthly_partitions(?)", Integer.class, MONTHS_AHEAD);
        int count = created == null ? 0 : created;
        if (count > 0) {
            log.info("알림함 월 파티션 {}개를 만들었다 — 앞으로 {}달까지", count, MONTHS_AHEAD);
        }
        return count;
    }
}
