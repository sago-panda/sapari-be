package com.sapari.notificationapp.leader;

import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Properties;

/**
 * 계획 진행기 리더 잠금. 전용 연결(풀 밖) 하나로 Postgres 세션 advisory lock 을 잡은 인스턴스가 리더다.
 *
 * <ul>
 *   <li>잠금 연결에 {@code idle_session_timeout = T} 를 건다(PG 14 이상) — 리더가 멈추면 서버가 T 뒤 세션을 끊어
 *       잠금이 풀린다. 그래서 리더는 회차마다 {@link #heartbeat()} 로 이 연결에 말을 해야 한다(주기 < T/2).</li>
 *   <li>잠금 연결의 소켓·질의 타임아웃은 T/2 다. 하트비트가 그 안에 성공하지 못하면 리더를 내려놓는다 — 서버 쪽 T 와
 *       짝이라 리더가 둘인 창이 T 안으로 묶인다. 조용히 끊긴 소켓(소켓 타임아웃 경로)은 장애 주입이 필요해 재지
 *       않았다. 재 본 것은 서버가 끊은 경우(유휴 타임아웃 · pg_terminate_backend)다.</li>
 *   <li>리더 여부는 프로세스 안에 든다. 이미 리더면 다시 잡지 않는다. 내려놓을 때는 연결을 닫는다 — 세션이 끝나면
 *       잠금 깊이와 상관없이 풀린다.</li>
 * </ul>
 *
 * <p>펜싱은 없다. 옛 리더가 잠깐 더 발행해도 묶음 리스(조건부 UPDATE)가 중복을 막는다.
 */
@Slf4j
public class PlanLeaderLock {

    /** advisory lock 두 정수 키의 앞자리 — 공유 인스턴스의 다른 앱과 겹치지 않게 notification 고정값. */
    static final int NAMESPACE = 0x4E4F5449;   // "NOTI"
    static final int PLAN_PROGRESSOR_KEY = 1;

    private final String url;
    private final Properties properties;
    private final Duration idleTimeout;
    private final int halfSeconds;

    private Connection connection;

    public PlanLeaderLock(String url, String username, String password, Duration idleTimeout) {
        this.url = url;
        this.idleTimeout = idleTimeout;
        this.halfSeconds = (int) Math.max(1, idleTimeout.dividedBy(2).toSeconds());
        this.properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("socketTimeout", String.valueOf(halfSeconds));
        properties.setProperty("connectTimeout", String.valueOf(halfSeconds));
    }

    public boolean isLeader() {
        return connection != null;
    }

    /** 잠금을 한 번 시도한다. 못 잡으면 연결을 닫는다. DB 에 닿지 못하면 예외 그대로 — 부르는 쪽이 다음 회차에 다시. */
    public boolean tryAcquire() {
        if (isLeader()) {
            return true;
        }
        Connection candidate = null;
        try {
            candidate = DriverManager.getConnection(url, properties);
            try (Statement statement = candidate.createStatement()) {
                statement.execute("SET idle_session_timeout = '" + idleTimeout.toMillis() + "ms'");
            }
            try (PreparedStatement statement = candidate.prepareStatement("SELECT pg_try_advisory_lock(?, ?)")) {
                statement.setQueryTimeout(halfSeconds);
                statement.setInt(1, NAMESPACE);
                statement.setInt(2, PLAN_PROGRESSOR_KEY);
                try (ResultSet rs = statement.executeQuery()) {
                    rs.next();
                    if (rs.getBoolean(1)) {
                        connection = candidate;
                        return true;
                    }
                }
            }
            closeQuietly(candidate);
            return false;
        } catch (SQLException e) {
            closeQuietly(candidate);
            throw new IllegalStateException("리더 잠금을 시도하지 못했다", e);
        }
    }

    /**
     * 잠금 연결로 말을 한다. 실패하면(연결이 끊겼다 · T/2 안에 답이 없다) 리더를 내려놓고 false — 부르는 쪽은 다음
     * 발행 전에 메모리 상태를 버린다. 예외를 삼키는 게 아니라 "리더가 아니다" 로 바꾼다(원인은 경고 로그에 싣는다).
     */
    public boolean heartbeat() {
        if (!isLeader()) {
            return false;
        }
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(halfSeconds);
            statement.execute("SELECT 1");
            return true;
        } catch (SQLException e) {
            log.warn("리더 잠금 연결의 하트비트 실패 — 리더를 내려놓는다", e);
            release();
            return false;
        }
    }

    /** 연결을 닫아 잠금을 푼다. 리더가 아니면 아무것도 안 한다. */
    public void release() {
        Connection current = connection;
        connection = null;
        closeQuietly(current);
    }

    /** 닫기 실패는 이미 끊긴 연결이라 할 일이 없다 — 세션이 끝나면 서버가 잠금을 푼다. */
    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            log.debug("리더 잠금 연결 닫기 실패(이미 끊김)", e);
        }
    }
}
