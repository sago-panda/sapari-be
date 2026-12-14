package com.sapari.customer.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.sapari.customer.command.CustomerAddressCommand;
import com.sapari.customer.domain.exception.CustomerErrorCode;
import com.sapari.customer.domain.exception.CustomerException;
import com.sapari.customer.port.CustomerAddressQueryUseCase;
import com.sapari.customer.port.CustomerAddressUseCase;
import com.sapari.customer.support.AbstractCustomerAddressIntegrationTest;
import com.sapari.customer.view.CustomerAddressView;

@DisplayName("배송지 유스케이스 통합 테스트")
class CustomerAddressServiceIntegrationTest extends AbstractCustomerAddressIntegrationTest {

    @Autowired
    private CustomerAddressUseCase addresses;

    @Autowired
    private CustomerAddressQueryUseCase addressQuery;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("추가한 배송지를 목록에서 원문으로 보고, DB 에는 수령인·연락처·주소가 평문으로 남지 않는다")
    void addThenList() {
        UUID userId = UUID.randomUUID();

        UUID id = addresses.addAddress(userId, command("집", "홍길동", "010-1234-5678", false));

        List<CustomerAddressView> list = addresses.getAddresses(userId);
        assertThat(list).containsExactly(new CustomerAddressView(
                id, "집", "홍길동", "010-1234-5678", "12345", "서울시 강남구 테헤란로 1", "101호", true));

        Map<String, Object> row = jdbc.queryForMap(
                "select * from customer_schema.user_addresses where id = ?", id);
        assertThat(row.get("recipient_name").toString()).doesNotContain("홍길동");
        assertThat(row.get("phone").toString()).doesNotContain("010");
        assertThat(row.get("address").toString()).doesNotContain("서울시");
        assertThat(row.get("address_detail").toString()).doesNotContain("101호");
        assertThat(row.get("postal_code")).isEqualTo("12345");
    }

    @Test
    @DisplayName("기본으로 지정해 추가하면 기본이 옮겨가고, 목록은 기본 먼저·나머지는 최근 추가 순이다")
    void addAsDefaultMovesDefault() {
        UUID userId = UUID.randomUUID();
        UUID first = addresses.addAddress(userId, command("집", "홍길동", "010-1111-1111", false));
        UUID second = addresses.addAddress(userId, command("회사", "홍길동", "010-2222-2222", false));
        UUID third = addresses.addAddress(userId, command("본가", "홍길동", "010-3333-3333", true));

        assertThat(ids(userId)).containsExactly(third, second, first);
        assertThat(defaults(userId)).containsExactly(third);
    }

    @Test
    @DisplayName("10개를 넘겨 추가할 수 없다")
    void limit() {
        UUID userId = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            addresses.addAddress(userId, command("배송지" + i, "홍길동", "010-1234-5678", false));
        }

        assertError(() -> addresses.addAddress(userId, command("초과", "홍길동", "010-1234-5678", false)),
                CustomerErrorCode.ADDRESS_LIMIT_EXCEEDED);
        assertThat(addresses.getAddresses(userId)).hasSize(10);
    }

    @Test
    @DisplayName("남의 배송지는 조회·수정·삭제·기본 지정 모두 '없음'이고, 남의 배송지는 그대로다")
    void othersAddressIsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        UUID ownersAddress = addresses.addAddress(owner, command("집", "홍길동", "010-1234-5678", false));
        addresses.addAddress(intruder, command("집", "임꺽정", "010-9999-9999", false));
        List<CustomerAddressView> before = addresses.getAddresses(owner);

        assertError(() -> addressQuery.getAddress(intruder, ownersAddress), CustomerErrorCode.ADDRESS_NOT_FOUND);
        assertError(() -> addresses.updateAddress(intruder, ownersAddress, command("탈취", "임꺽정", "010-0000-0000", true)),
                CustomerErrorCode.ADDRESS_NOT_FOUND);
        assertError(() -> addresses.deleteAddress(intruder, ownersAddress), CustomerErrorCode.ADDRESS_NOT_FOUND);
        assertError(() -> addresses.changeDefaultAddress(intruder, ownersAddress), CustomerErrorCode.ADDRESS_NOT_FOUND);

        assertThat(addresses.getAddresses(owner)).isEqualTo(before);
    }

    @Test
    @DisplayName("주문용 조회 포트는 본인 배송지를 복호화된 값으로 돌려준다")
    void queryPortReturnsSnapshot() {
        UUID userId = UUID.randomUUID();
        UUID id = addresses.addAddress(userId, command("집", "홍길동", "010-1234-5678", false));

        assertThat(addressQuery.getAddress(userId, id)).isEqualTo(new CustomerAddressView(
                id, "집", "홍길동", "010-1234-5678", "12345", "서울시 강남구 테헤란로 1", "101호", true));
    }

    @Test
    @DisplayName("기본 배송지를 지우면 남은 것 중 가장 최근 배송지가 기본이 되고, 기본이 아닌 것을 지우면 기본은 그대로다")
    void deletePromotesLatest() {
        UUID userId = UUID.randomUUID();
        UUID first = addresses.addAddress(userId, command("집", "홍길동", "010-1111-1111", false));
        UUID second = addresses.addAddress(userId, command("회사", "홍길동", "010-2222-2222", false));
        UUID third = addresses.addAddress(userId, command("본가", "홍길동", "010-3333-3333", false));

        addresses.deleteAddress(userId, second);
        assertThat(defaults(userId)).containsExactly(first);

        addresses.deleteAddress(userId, first);
        assertThat(defaults(userId)).containsExactly(third);

        addresses.deleteAddress(userId, third);
        assertThat(addresses.getAddresses(userId)).isEmpty();
    }

    @Test
    @DisplayName("기본 배송지를 바꾸면 그 배송지 하나만 기본이다")
    void changeDefault() {
        UUID userId = UUID.randomUUID();
        UUID first = addresses.addAddress(userId, command("집", "홍길동", "010-1111-1111", false));
        UUID second = addresses.addAddress(userId, command("회사", "홍길동", "010-2222-2222", false));

        addresses.changeDefaultAddress(userId, second);
        assertThat(defaults(userId)).containsExactly(second);

        addresses.changeDefaultAddress(userId, second);
        assertThat(defaults(userId)).containsExactly(second);

        addresses.changeDefaultAddress(userId, first);
        assertThat(defaults(userId)).containsExactly(first);
    }

    @Test
    @DisplayName("수정은 내용을 바꾸고, 기본으로 지정하면 기본이 옮겨가며, 기본 배송지를 기본 아님으로 보내도 기본은 남는다")
    void update() {
        UUID userId = UUID.randomUUID();
        UUID first = addresses.addAddress(userId, command("집", "홍길동", "010-1111-1111", false));
        UUID second = addresses.addAddress(userId, command("회사", "홍길동", "010-2222-2222", false));

        addresses.updateAddress(userId, first, new CustomerAddressCommand(
                "새집", "김철수", "010-7777-7777", "54321", "부산시 해운대구 1", null, false));
        assertThat(addressQuery.getAddress(userId, first)).isEqualTo(new CustomerAddressView(
                first, "새집", "김철수", "010-7777-7777", "54321", "부산시 해운대구 1", null, true));

        addresses.updateAddress(userId, second, command("회사", "홍길동", "010-2222-2222", true));
        assertThat(defaults(userId)).containsExactly(second);
    }

    @Test
    @DisplayName("별칭을 비우면 수령인 이름이 별칭이 된다")
    void blankAliasFallsBackToRecipient() {
        UUID userId = UUID.randomUUID();
        UUID id = addresses.addAddress(userId, command(" ", "홍길동", "010-1234-5678", false));

        assertThat(addressQuery.getAddress(userId, id).alias()).isEqualTo("홍길동");
    }

    @Test
    @DisplayName("필수값이 비거나 형식이 틀리면 INVALID_ADDRESS 다")
    void invalidInput() {
        UUID userId = UUID.randomUUID();

        assertError(() -> addresses.addAddress(userId, command("집", " ", "010-1234-5678", false)),
                CustomerErrorCode.INVALID_ADDRESS);
        assertError(() -> addresses.addAddress(userId, command("집", "홍길동", "전화번호", false)),
                CustomerErrorCode.INVALID_ADDRESS);
        assertError(() -> addresses.addAddress(userId, new CustomerAddressCommand(
                "집", "홍길동", "010-1234-5678", "1234", "서울시", null, false)), CustomerErrorCode.INVALID_ADDRESS);
        assertError(() -> addresses.addAddress(userId, new CustomerAddressCommand(
                "집", "홍길동", "010-1234-5678", "12345", "가".repeat(256), null, false)),
                CustomerErrorCode.INVALID_ADDRESS);
        assertThat(addresses.getAddresses(userId)).isEmpty();
    }

    @Test
    @DisplayName("동시에 추가해도 10개를 넘지 않고 기본은 하나다")
    void concurrentAdds() throws Exception {
        UUID userId = UUID.randomUUID();
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            tasks.add(() -> addresses.addAddress(userId, command("집", "홍길동", "010-1234-5678", true)));
        }

        List<Object> results = runConcurrently(tasks);

        assertThat(results).filteredOn(r -> r instanceof UUID).hasSize(10);
        assertThat(results).filteredOn(r -> !(r instanceof UUID)).allSatisfy(r -> assertThat(r)
                .isInstanceOfSatisfying(CustomerException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CustomerErrorCode.ADDRESS_LIMIT_EXCEEDED)));
        assertThat(addresses.getAddresses(userId)).hasSize(10);
        assertThat(defaults(userId)).hasSize(1);
    }

    @Test
    @DisplayName("동시에 기본 배송지를 바꿔도 기본은 하나다")
    void concurrentDefaultChanges() throws Exception {
        UUID userId = UUID.randomUUID();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(addresses.addAddress(userId, command("배송지" + i, "홍길동", "010-1234-5678", false)));
        }
        List<Callable<Object>> tasks = new ArrayList<>();
        for (UUID id : ids) {
            tasks.add(() -> {
                addresses.changeDefaultAddress(userId, id);
                return id;
            });
        }

        List<Object> results = runConcurrently(tasks);

        assertThat(results).allSatisfy(r -> assertThat(r).isInstanceOf(UUID.class));
        assertThat(defaults(userId)).hasSize(1);
    }

    private List<UUID> ids(UUID userId) {
        return addresses.getAddresses(userId).stream().map(CustomerAddressView::id).toList();
    }

    private List<UUID> defaults(UUID userId) {
        return addresses.getAddresses(userId).stream().filter(CustomerAddressView::isDefault)
                .map(CustomerAddressView::id).toList();
    }

    private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, CustomerErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CustomerException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    /** 모든 작업을 한꺼번에 출발시켜 결과(반환값 또는 던진 예외)를 모은다. */
    private static List<Object> runConcurrently(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    static CustomerAddressCommand command(String alias, String recipient, String phone, boolean isDefault) {
        return new CustomerAddressCommand(alias, recipient, phone, "12345", "서울시 강남구 테헤란로 1", "101호", isDefault);
    }
}
