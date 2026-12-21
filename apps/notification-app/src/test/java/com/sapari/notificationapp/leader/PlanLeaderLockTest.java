package com.sapari.notificationapp.leader;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.sapari.notificationapp.support.NotificationDatabase;

/**
 * 계획 진행기 리더 잠금을 실제 Postgres 로 잰다. T(idle_session_timeout) 는 2초로 줄여 쓴다.
 */
@Testcontainers
class PlanLeaderLockTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = NotificationDatabase.container();

    static final Duration T = Duration.ofSeconds(2);

    PlanLeaderLock a = lock();
    PlanLeaderLock b = lock();

    @AfterEach
    void close() {
        a.release();
        b.release();
    }

    @Test
    void 둘_중_하나만_리더가_된다() {
        assertThat(a.tryAcquire()).isTrue();
        assertThat(b.tryAcquire()).isFalse();
        assertThat(a.isLeader()).isTrue();
        assertThat(b.isLeader()).isFalse();
    }

    @Test
    void 리더가_내려놓으면_다른_쪽이_잡는다() {
        a.tryAcquire();
        a.release();

        assertThat(b.tryAcquire()).isTrue();
    }

    @Test
    void 하트비트를_보내는_동안은_유휴_타임아웃이_잠금을_풀지_않는다() throws InterruptedException {
        a.tryAcquire();
        for (int i = 0; i < 8; i++) {   // 4초 = 2T
            Thread.sleep(500);
            assertThat(a.heartbeat()).isTrue();
        }

        assertThat(b.tryAcquire()).isFalse();
    }

    /** 리더가 멈추면(하트비트 없음) 서버가 T 뒤 세션을 끊어 잠금이 풀린다. 옛 리더는 다음 하트비트에서 물러난다. */
    @Test
    void 하트비트가_멈추면_T_뒤_다른_쪽이_잡고_옛_리더는_물러난다() throws InterruptedException {
        a.tryAcquire();
        Thread.sleep(T.plusSeconds(1).toMillis());

        assertThat(b.tryAcquire()).isTrue();
        assertThat(a.heartbeat()).isFalse();
        assertThat(a.isLeader()).isFalse();
    }

    /** 잠금 연결이 끊기면(관리자가 끊음 · 서버 재시작) 다음 하트비트가 실패하고 리더를 내려놓는다. */
    @Test
    void 잠금_연결이_끊기면_하트비트에서_물러난다() {
        a.tryAcquire();
        admin().queryForObject("SELECT pg_terminate_backend(pid) FROM pg_locks WHERE locktype = 'advisory'",
                Boolean.class);

        assertThat(a.heartbeat()).isFalse();
        assertThat(a.isLeader()).isFalse();
        assertThat(b.tryAcquire()).isTrue();
    }

    private static JdbcTemplate admin() {
        return new JdbcTemplate(NotificationDatabase.dataSource(POSTGRES));
    }

    private static PlanLeaderLock lock() {
        return new PlanLeaderLock(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), T);
    }
}
