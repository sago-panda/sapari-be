package com.sapari.notificationapp.partition;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 남은 파티션 개월 수 — 이번 달 뒤로 알림함 두 테이블 모두에 파티션이 끊김 없이 있는 달 수. 경보는 2 미만.
 *
 * <p>생성 잡이 멈추면 한 달에 하나씩 줄어 {@link MonthlyPartitionJob#MONTHS_AHEAD} 달 뒤에 0 이 되고, 그다음
 * 달 첫 INSERT 부터 실패한다. 부팅 가드는 배포 때만 돌기 때문에 파드가 오래 떠 있는 동안에는 이 값이 유일한 그물이다.
 * 그래서 잡이 마지막에 본 값을 들고 있지 않고 <b>스크레이프마다 DB 카탈로그를 읽는다</b> — 들고 있으면 잡이 죽은
 * 순간의 값에 멈춰 줄어들지 않는다. 읽는 것은 {@code to_regclass} 몇 번이라 테이블 크기와 무관하다.
 *
 * <p>이번 달 파티션부터 없으면 -1 이다. DB 를 읽지 못하면 micrometer 가 예외를 삼키고 NaN 을 낸다(다른 지표는
 * 영향 없음). {@code < 2} 비교는 NaN 에서 거짓이라 울리지 않으므로, 경보 규칙은 NaN·부재({@code absent()})도
 * 같이 잡아야 한다.
 */
public class PartitionRunwayGauge implements MeterBinder {

    public static final String NAME = "notification.partitions.months_ahead";

    /** 0 = 이번 달. 처음으로 빠진 달 앞까지 센다. 24 달까지만 본다. */
    private static final String MONTHS_AHEAD = """
            SELECT coalesce(min(m) - 1, 24)
            FROM generate_series(0, 24) AS m
            CROSS JOIN LATERAL (SELECT to_char(date_trunc('month', now() AT TIME ZONE 'UTC')
                                               + make_interval(months => m), 'YYYYMM') AS suffix) s
            WHERE to_regclass('notification_schema.notifications_' || s.suffix) IS NULL
               OR to_regclass('notification_schema.notification_broadcasts_' || s.suffix) IS NULL
            """;

    private final JdbcTemplate jdbcTemplate;

    public PartitionRunwayGauge(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(NAME, this, PartitionRunwayGauge::monthsAhead)
                .description("이번 달 뒤로 알림함 파티션이 끊김 없이 있는 달 수(이번 달부터 없으면 -1). 2 미만이면 경보")
                .register(registry);
    }

    private double monthsAhead() {
        Integer months = jdbcTemplate.queryForObject(MONTHS_AHEAD, Integer.class);
        return months == null ? Double.NaN : months;
    }
}
