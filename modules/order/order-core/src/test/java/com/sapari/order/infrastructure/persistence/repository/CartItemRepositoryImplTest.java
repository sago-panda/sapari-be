package com.sapari.order.infrastructure.persistence.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.sapari.order.domain.model.CartItem;
import com.sapari.order.domain.repository.CartItemRepository;
import com.sapari.order.support.AbstractRepositoryIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("CartItemRepository (Postgres)")
class CartItemRepositoryImplTest extends AbstractRepositoryIntegrationTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID OTHER_USER = UUID.randomUUID();
    private static final UUID PRODUCT = UUID.randomUUID();
    private static final Instant T1 = Instant.parse("2026-12-14T00:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-14T00:01:00Z");

    @Autowired
    private CartItemRepository repository;

    @Test
    @DisplayName("처음 담는 조합은 새 라인으로 들어간다")
    void insertsNewLine() {
        UUID combo = UUID.randomUUID();

        CartItem item = repository.addOrMerge(USER, PRODUCT, combo, 2, 10, T1);

        assertThat(item.id()).isNotNull();
        assertThat(item.quantity()).isEqualTo(2);
        assertThat(repository.findByUserId(USER)).extracting(CartItem::combinationId).containsExactly(combo);
    }

    @Test
    @DisplayName("같은 조합을 다시 담으면 한 라인에 수량을 합치고, 상한을 넘으면 상한까지로 맞춘다")
    void mergesAndClamps() {
        UUID combo = UUID.randomUUID();
        repository.addOrMerge(USER, PRODUCT, combo, 3, 10, T1);

        CartItem merged = repository.addOrMerge(USER, PRODUCT, combo, 4, 10, T2);
        assertThat(merged.quantity()).isEqualTo(7);

        CartItem clamped = repository.addOrMerge(USER, PRODUCT, combo, 9, 10, T2);
        assertThat(clamped.quantity()).isEqualTo(10);
        assertThat(repository.countByUserId(USER)).isEqualTo(1);
    }

    @Test
    @DisplayName("라인 수와 조합 존재 여부는 본인 장바구니만 센다")
    void countsOwnLinesOnly() {
        UUID combo = UUID.randomUUID();
        repository.addOrMerge(USER, PRODUCT, combo, 1, 10, T1);
        repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);
        repository.addOrMerge(OTHER_USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);

        assertThat(repository.countByUserId(USER)).isEqualTo(2);
        assertThat(repository.existsByUserIdAndCombinationId(USER, combo)).isTrue();
        assertThat(repository.existsByUserIdAndCombinationId(OTHER_USER, combo)).isFalse();
    }

    @Test
    @DisplayName("조회는 본인 라인만, 최근에 담은 순으로 돌려준다")
    void findsOwnLinesNewestFirst() {
        CartItem older = repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);
        CartItem newer = repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T2);
        repository.addOrMerge(OTHER_USER, PRODUCT, UUID.randomUUID(), 1, 10, T2);

        assertThat(repository.findByUserId(USER)).extracting(CartItem::id)
                .containsExactly(newer.id(), older.id());
    }

    @Test
    @DisplayName("수량 변경은 본인 라인만 바꾼다")
    void changesOwnQuantityOnly() {
        CartItem item = repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);

        assertThat(repository.findByIdAndUserId(item.id(), OTHER_USER)).isEmpty();
        assertThat(repository.updateQuantity(item.id(), OTHER_USER, 5, T2)).isFalse();
        assertThat(repository.updateQuantity(item.id(), USER, 5, T2)).isTrue();
        assertThat(repository.findByIdAndUserId(item.id(), USER)).get()
                .extracting(CartItem::quantity).isEqualTo(5);
    }

    @Test
    @DisplayName("선택 삭제는 본인 라인 중 고른 것만 지운다")
    void deletesSelectedOwnLines() {
        CartItem a = repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);
        CartItem b = repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);
        CartItem others = repository.addOrMerge(OTHER_USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);

        repository.deleteByIdsAndUserId(List.of(a.id(), others.id()), USER);

        assertThat(repository.findByUserId(USER)).extracting(CartItem::id).containsExactly(b.id());
        assertThat(repository.findByUserId(OTHER_USER)).extracting(CartItem::id).containsExactly(others.id());
    }

    @Test
    @DisplayName("전체 삭제는 본인 장바구니만 비운다")
    void deletesAllOwnLines() {
        repository.addOrMerge(USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);
        repository.addOrMerge(OTHER_USER, PRODUCT, UUID.randomUUID(), 1, 10, T1);

        repository.deleteAllByUserId(USER);

        assertThat(repository.countByUserId(USER)).isZero();
        assertThat(repository.countByUserId(OTHER_USER)).isEqualTo(1);
    }
}
