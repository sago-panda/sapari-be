package com.sapari.order.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.sapari.global.time.TimeProvider;
import com.sapari.order.command.AddCartItemCommand;
import com.sapari.order.command.ChangeCartItemQuantityCommand;
import com.sapari.order.command.RemoveCartItemsCommand;
import com.sapari.order.domain.exception.OrderErrorCode;
import com.sapari.order.domain.exception.OrderException;
import com.sapari.order.domain.model.CartItem;
import com.sapari.order.domain.repository.CartItemRepository;
import com.sapari.order.view.CartItemQuantityView;
import com.sapari.order.view.CartItemView;
import com.sapari.order.view.CartView;
import com.sapari.product.command.LookupPurchaseItemsCommand;
import com.sapari.product.port.LookupPurchaseItemsUseCase;
import com.sapari.product.view.PurchaseItemView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("CartService")
class CartServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID PRODUCT = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID COMBO = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID SELLER_A = UUID.fromString("00000000-0000-0000-0000-00000000a001");
    private static final UUID SELLER_B = UUID.fromString("00000000-0000-0000-0000-00000000b001");

    @Mock
    private CartItemRepository repository;

    @Mock
    private LookupPurchaseItemsUseCase lookupPurchaseItems;

    private CartService service;

    @BeforeEach
    void setUp() {
        service = new CartService(repository, lookupPurchaseItems,
                new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Nested
    @DisplayName("담기")
    class Add {

        @Test
        @DisplayName("가용 재고를 상한으로 넘겨 담고, 담은 뒤 수량을 돌려준다")
        void addsWithStockAsCap() {
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 7, true));
            given(repository.existsByUserIdAndCombinationId(USER, COMBO)).willReturn(false);
            given(repository.countByUserId(USER)).willReturn(0L);
            given(repository.addOrMerge(USER, PRODUCT, COMBO, 9, 7, NOW)).willReturn(line(UUID.randomUUID(), COMBO, 7));

            CartItemQuantityView view = service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 9));

            assertThat(view.quantity()).isEqualTo(7);
        }

        @Test
        @DisplayName("이미 담긴 조합은 100라인이 차 있어도 합칠 수 있다")
        void mergesEvenAtLineLimit() {
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 7, true));
            given(repository.existsByUserIdAndCombinationId(USER, COMBO)).willReturn(true);
            given(repository.addOrMerge(USER, PRODUCT, COMBO, 1, 7, NOW)).willReturn(line(UUID.randomUUID(), COMBO, 3));

            assertThat(service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)).quantity()).isEqualTo(3);
        }

        @Test
        @DisplayName("새 조합이 101번째 라인이면 거절한다")
        void rejectsOverLineLimit() {
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 7, true));
            given(repository.existsByUserIdAndCombinationId(USER, COMBO)).willReturn(false);
            given(repository.countByUserId(USER)).willReturn(100L);

            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)),
                    OrderErrorCode.CART_LINE_LIMIT_EXCEEDED);
            then(repository).should(never()).addOrMerge(any(), any(), any(), anyInt(), anyInt(), any());
        }

        @Test
        @DisplayName("판매 불가 조합은 거절한다")
        void rejectsUnpurchasable() {
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 7, false));

            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)),
                    OrderErrorCode.PRODUCT_UNAVAILABLE);
        }

        @Test
        @DisplayName("품절 조합은 거절한다")
        void rejectsSoldOut() {
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 0, true));

            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)),
                    OrderErrorCode.PRODUCT_UNAVAILABLE);
        }

        @Test
        @DisplayName("없는 조합이거나 다른 상품의 조합이면 상품 없음으로 거절한다")
        void rejectsUnknownOrMismatchedCombination() {
            given(lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(List.of(COMBO)))).willReturn(List.of());
            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)),
                    OrderErrorCode.CART_PRODUCT_NOT_FOUND);

            givenLookup(item(COMBO, UUID.randomUUID(), SELLER_A, 25000, 7, true));
            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 1)),
                    OrderErrorCode.CART_PRODUCT_NOT_FOUND);
        }

        @Test
        @DisplayName("수량이 1 미만이면 거절한다")
        void rejectsNonPositiveQuantity() {
            assertError(() -> service.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 0)),
                    OrderErrorCode.INVALID_CART_QUANTITY);
        }
    }

    @Nested
    @DisplayName("수량 변경")
    class ChangeQuantity {

        private final UUID lineId = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

        @Test
        @DisplayName("요청 수량이 가용 재고를 넘으면 재고까지로 맞춘다")
        void clampsToStock() {
            given(repository.findByIdAndUserId(lineId, USER)).willReturn(Optional.of(line(lineId, COMBO, 2)));
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 5, true));
            given(repository.updateQuantity(lineId, USER, 5, NOW)).willReturn(true);

            CartItemQuantityView view = service.change(new ChangeCartItemQuantityCommand(USER, lineId, 8));

            assertThat(view).isEqualTo(new CartItemQuantityView(lineId, 5));
        }

        @Test
        @DisplayName("본인 라인이 아니면 없는 것으로 거절한다")
        void rejectsOthersLine() {
            given(repository.findByIdAndUserId(lineId, USER)).willReturn(Optional.empty());

            assertError(() -> service.change(new ChangeCartItemQuantityCommand(USER, lineId, 1)),
                    OrderErrorCode.CART_ITEM_NOT_FOUND);
        }

        @Test
        @DisplayName("품절·판매 불가가 된 라인은 수량을 바꿀 수 없다")
        void rejectsUnavailable() {
            given(repository.findByIdAndUserId(lineId, USER)).willReturn(Optional.of(line(lineId, COMBO, 2)));
            givenLookup(item(COMBO, PRODUCT, SELLER_A, 25000, 0, true));

            assertError(() -> service.change(new ChangeCartItemQuantityCommand(USER, lineId, 1)),
                    OrderErrorCode.PRODUCT_UNAVAILABLE);
        }

        @Test
        @DisplayName("수량이 1 미만이면 거절한다")
        void rejectsNonPositiveQuantity() {
            assertError(() -> service.change(new ChangeCartItemQuantityCommand(USER, lineId, 0)),
                    OrderErrorCode.INVALID_CART_QUANTITY);
        }
    }

    @Nested
    @DisplayName("조회")
    class Get {

        @Test
        @DisplayName("판매자별로 묶고, 합계에는 지금 살 수 있는 라인만 넣는다")
        void groupsBySellerAndSumsPurchasable() {
            UUID comboA1 = UUID.randomUUID();
            UUID comboB1 = UUID.randomUUID();
            UUID comboA2 = UUID.randomUUID();
            UUID comboSoldOut = UUID.randomUUID();
            // 최근에 담은 순: A1, B1, A2, 품절(B)
            given(repository.findByUserId(USER)).willReturn(List.of(
                    line(UUID.randomUUID(), comboA1, 2),
                    line(UUID.randomUUID(), comboB1, 1),
                    line(UUID.randomUUID(), comboA2, 3),
                    line(UUID.randomUUID(), comboSoldOut, 1)));
            given(lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(
                    List.of(comboA1, comboB1, comboA2, comboSoldOut)))).willReturn(List.of(
                    item(comboB1, PRODUCT, SELLER_B, 3000, 9, true),
                    item(comboA1, PRODUCT, SELLER_A, 10000, 9, true),
                    item(comboSoldOut, PRODUCT, SELLER_B, 7000, 0, true),
                    item(comboA2, PRODUCT, SELLER_A, 1000, 9, false)));

            CartView cart = service.get(USER);

            assertThat(cart.totalLineCount()).isEqualTo(4);
            assertThat(cart.groups()).extracting(g -> g.sellerId()).containsExactly(SELLER_A, SELLER_B);
            assertThat(cart.groups().get(0).items()).extracting(CartItemView::combinationId)
                    .containsExactly(comboA1, comboA2);
            assertThat(cart.groups().get(1).items()).extracting(CartItemView::combinationId)
                    .containsExactly(comboB1, comboSoldOut);

            CartItemView a1 = cart.groups().get(0).items().get(0);
            assertThat(a1.unitPrice()).isEqualTo(10000);
            assertThat(a1.subtotal()).isEqualTo(20000);
            assertThat(cart.groups().get(1).items().get(1).soldOut()).isTrue();
            assertThat(cart.groups().get(0).items().get(1).purchasable()).isFalse();
            // 살 수 있는 라인: A1 20000 + B1 3000
            assertThat(cart.summary().totalProductAmount()).isEqualTo(23000);
        }

        @Test
        @DisplayName("상품 조회에 없는 라인은 보이지 않으니 라인 수에도 넣지 않는다")
        void excludesUnknownLineFromCount() {
            UUID known = UUID.randomUUID();
            UUID unknown = UUID.randomUUID();
            given(repository.findByUserId(USER)).willReturn(List.of(
                    line(UUID.randomUUID(), known, 1),
                    line(UUID.randomUUID(), unknown, 1)));
            given(lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(List.of(known, unknown))))
                    .willReturn(List.of(item(known, PRODUCT, SELLER_A, 1000, 9, true)));

            assertThat(service.get(USER).totalLineCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("빈 장바구니는 상품을 조회하지 않고 빈 결과를 돌려준다")
        void emptyCart() {
            given(repository.findByUserId(USER)).willReturn(List.of());

            CartView cart = service.get(USER);

            assertThat(cart.groups()).isEmpty();
            assertThat(cart.totalLineCount()).isZero();
            assertThat(cart.summary().totalProductAmount()).isZero();
            then(lookupPurchaseItems).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("삭제")
    class Remove {

        @Test
        @DisplayName("선택 삭제는 본인 라인 범위로 지운다")
        void removesSelected() {
            UUID a = UUID.randomUUID();
            service.remove(new RemoveCartItemsCommand(USER, List.of(a)));
            then(repository).should().deleteByIdsAndUserId(List.of(a), USER);
        }

        @Test
        @DisplayName("전체 삭제는 본인 장바구니를 비운다")
        void removesAll() {
            service.removeAll(USER);
            then(repository).should().deleteAllByUserId(USER);
        }
    }

    private void givenLookup(PurchaseItemView item) {
        given(lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(List.of(item.combinationId()))))
                .willReturn(List.of(item));
    }

    private static PurchaseItemView item(UUID combo, UUID product, UUID seller, int price, int stock,
                                         boolean purchasable) {
        return new PurchaseItemView(combo, product, seller, "상품", null, "", price, stock, purchasable);
    }

    private static CartItem line(UUID id, UUID combo, int quantity) {
        return new CartItem(id, USER, PRODUCT, combo, quantity, NOW, NOW);
    }

    private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, OrderErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(OrderException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
