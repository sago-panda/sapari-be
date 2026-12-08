package com.sapari.notificationapp.partition;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 이번 달·다음 달 파티션이 알림함 두 테이블에 모두 있어야 기동한다. 없으면 그 달의 알림 INSERT 가 전부 실패하므로
 * 조용히 뜨는 대신 부팅을 멈추고 빠진 테이블을 말한다.
 *
 * <p>달은 <b>DB 시계</b>의 UTC 월로 센다 — 파티션을 만드는 DB 함수와 같은 기준이라, 앱 시계·타임존이 달라도
 * 가드와 함수가 다른 달을 보지 않는다.
 *
 * <p>배포 때만 도는 검사다. 파드가 떠 있는 동안 생성 잡이 멈추는 것은 "남은 파티션 개월 수" 지표가 잡는다.
 */
public class PartitionBootGuard {

    private static final String MISSING_PARTITIONS = """
            SELECT parent || '_' || to_char(date_trunc('month', now() AT TIME ZONE 'UTC') + make_interval(months => m), 'YYYYMM')
            FROM unnest(ARRAY['notifications', 'notification_broadcasts']) AS parent
            CROSS JOIN generate_series(0, 1) AS m
            WHERE to_regclass('notification_schema.' || parent || '_'
                    || to_char(date_trunc('month', now() AT TIME ZONE 'UTC') + make_interval(months => m), 'YYYYMM')) IS NULL
            ORDER BY 1
            """;

    public PartitionBootGuard(JdbcTemplate jdbcTemplate) {
        List<String> missing = jdbcTemplate.queryForList(MISSING_PARTITIONS, String.class);
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "알림함 파티션이 없다: " + missing + " — 그 달의 알림 INSERT 가 전부 실패한다. 차례로 확인할 것: "
                            + "(1) 앱보다 먼저 마이그레이션을 돌렸는가(db/migration/notification), "
                            + "(2) 생성 잡이 멈춰 있지 않은가 — 수동으로는 "
                            + "SELECT notification_schema.ensure_monthly_partitions(3)");
        }
    }
}
