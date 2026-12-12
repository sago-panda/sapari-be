package com.sapari.notification.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.sapari.notification.command.DevicePlatform;
import com.sapari.notification.domain.model.DeviceToken;
import com.sapari.notification.domain.repository.DeviceTokenRepository;
import com.sapari.notification.support.AbstractNotificationPersistenceTest;

class DeviceTokenRepositoryTest extends AbstractNotificationPersistenceTest {

    static final Instant T0 = Instant.parse("2026-12-09T00:00:00Z");

    @Autowired
    DeviceTokenRepository repository;

    @Autowired
    TransactionTemplate tx;

    @Test
    void 등록한_토큰은_그_사용자의_활성_토큰이다() {
        UUID user = UUID.randomUUID();
        String token = "token-" + UUID.randomUUID();

        register(user, token, DevicePlatform.ANDROID, "pixel", T0);

        assertThat(repository.findActiveByUserId(user))
                .containsExactly(new DeviceToken(user, token, DevicePlatform.ANDROID, "pixel", T0));
    }

    @Test
    void 다른_사용자가_같은_토큰을_등록하면_그_사용자에게로_옮긴다() {
        UUID before = UUID.randomUUID();
        UUID after = UUID.randomUUID();
        String token = "token-" + UUID.randomUUID();
        register(before, token, DevicePlatform.IOS, "iphone", T0);

        register(after, token, DevicePlatform.IOS, "iphone", T0.plusSeconds(60));

        assertThat(repository.findActiveByUserId(before)).isEmpty();
        assertThat(repository.findActiveByUserId(after))
                .containsExactly(new DeviceToken(after, token, DevicePlatform.IOS, "iphone", T0.plusSeconds(60)));
    }

    @Test
    void 해제한_토큰은_활성_목록에서_빠지고_다시_등록하면_돌아온다() {
        UUID user = UUID.randomUUID();
        String token = "token-" + UUID.randomUUID();
        register(user, token, DevicePlatform.WEB, null, T0);

        tx.executeWithoutResult(status -> repository.deactivate(user, token, T0.plusSeconds(1)));
        assertThat(repository.findActiveByUserId(user)).isEmpty();

        register(user, token, DevicePlatform.WEB, null, T0.plusSeconds(2));
        assertThat(repository.findActiveByUserId(user)).hasSize(1);
    }

    /** 로그아웃은 자기 토큰만 끈다 — 토큰이 이미 다른 사용자에게로 옮겨 갔으면 아무것도 하지 않는다. */
    @Test
    void 남의_토큰은_해제하지_않는다() {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        String token = "token-" + UUID.randomUUID();
        register(owner, token, DevicePlatform.ANDROID, null, T0);

        int changed = tx.execute(status -> repository.deactivate(other, token, T0.plusSeconds(1)));

        assertThat(changed).isZero();
        assertThat(repository.findActiveByUserId(owner)).hasSize(1);
    }

    /**
     * 같은 토큰을 여러 사용자가 동시에 등록해도(기기 하나를 계정 전환 중) 유니크 위반 없이 모두 성공하고, 토큰은
     * 한 사용자에게만 활성으로 남는다. upsert 가 문장 하나라 충돌한 쪽은 먼저 커밋한 행을 기다렸다가 갱신한다.
     */
    @Test
    void 같은_토큰을_동시에_등록해도_모두_성공하고_한_사람에게만_남는다() throws Exception {
        String token = "token-" + UUID.randomUUID();
        int users = 8;
        List<UUID> ids = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(users);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        for (int i = 0; i < users; i++) {
            UUID user = UUID.randomUUID();
            ids.add(user);
            results.add(pool.submit(() -> {
                start.await();
                register(user, token, DevicePlatform.ANDROID, null, T0);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> result : results) {
            result.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        long owners = ids.stream().filter(id -> !repository.findActiveByUserId(id).isEmpty()).count();
        assertThat(owners).isEqualTo(1);
    }

    /** 서비스 계층이 트랜잭션을 연다(저장소 어댑터는 열지 않는다). */
    private void register(UUID user, String token, DevicePlatform platform, String deviceName, Instant now) {
        tx.executeWithoutResult(status -> repository.register(user, token, platform, deviceName, now));
    }
}
