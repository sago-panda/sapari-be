package com.sapari.order.application.service;

import com.sapari.global.time.TimeProvider;
import com.sapari.order.command.AddCartItemCommand;
import com.sapari.order.command.ChangeCartItemQuantityCommand;
import com.sapari.order.command.RemoveCartItemsCommand;
import com.sapari.order.domain.exception.OrderErrorCode;
import com.sapari.order.domain.exception.OrderException;
import com.sapari.order.domain.model.CartItem;
import com.sapari.order.domain.repository.CartItemRepository;
import com.sapari.order.port.AddCartItemUseCase;
import com.sapari.order.port.ChangeCartItemQuantityUseCase;
import com.sapari.order.port.GetCartUseCase;
import com.sapari.order.port.RemoveCartItemsUseCase;
import com.sapari.order.view.CartItemQuantityView;
import com.sapari.order.view.CartItemView;
import com.sapari.order.view.CartSellerGroupView;
import com.sapari.order.view.CartSummaryView;
import com.sapari.order.view.CartView;
import com.sapari.product.command.LookupPurchaseItemsCommand;
import com.sapari.product.port.LookupPurchaseItemsUseCase;
import com.sapari.product.view.PurchaseItemView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장바구니 유스케이스. 가격·재고·판매 여부는 저장하지 않고 매번 product 포트로 확인한다.
 */
@Service
@RequiredArgsConstructor
public class CartService implements GetCartUseCase, AddCartItemUseCase, ChangeCartItemQuantityUseCase,
        RemoveCartItemsUseCase {

    static final int MAX_LINES = 100;

    private final CartItemRepository repository;
    private final LookupPurchaseItemsUseCase lookupPurchaseItems;
    private final TimeProvider timeProvider;

    /**
     * 라인 수 검사와 upsert 사이는 잠그지 않는다 — 한 구매자의 동시 담기라 경쟁 폭이 작고, 막으려면 구매자 단위 잠금이 담기마다 필요하다.
     */
    @Override
    @Transactional
    public CartItemQuantityView add(AddCartItemCommand command) {
        requirePositive(command.quantity());
        PurchaseItemView item = lookup(command.combinationId())
                .filter(found -> found.productId().equals(command.productId()))
                .orElseThrow(() -> new OrderException(OrderErrorCode.CART_PRODUCT_NOT_FOUND,
                        "조합이 없거나 상품과 맞지 않습니다: " + command.combinationId()));
        requireAvailable(item);
        if (!repository.existsByUserIdAndCombinationId(command.userId(), command.combinationId())
                && repository.countByUserId(command.userId()) >= MAX_LINES) {
            throw new OrderException(OrderErrorCode.CART_LINE_LIMIT_EXCEEDED);
        }
        CartItem saved = repository.addOrMerge(command.userId(), command.productId(), command.combinationId(),
                command.quantity(), item.availableStock(), timeProvider.now());
        return new CartItemQuantityView(saved.id(), saved.quantity());
    }

    @Override
    @Transactional
    public CartItemQuantityView change(ChangeCartItemQuantityCommand command) {
        requirePositive(command.quantity());
        CartItem line = repository.findByIdAndUserId(command.cartItemId(), command.userId())
                .orElseThrow(() -> new OrderException(OrderErrorCode.CART_ITEM_NOT_FOUND,
                        "장바구니 라인이 없습니다: " + command.cartItemId()));
        PurchaseItemView item = lookup(line.combinationId())
                .orElseThrow(() -> new OrderException(OrderErrorCode.PRODUCT_UNAVAILABLE,
                        "조합이 없습니다: " + line.combinationId()));
        requireAvailable(item);
        int quantity = Math.min(command.quantity(), item.availableStock());
        if (!repository.updateQuantity(line.id(), command.userId(), quantity, timeProvider.now())) {
            // 조회와 UPDATE 사이에 다른 요청이 지운 경우
            throw new OrderException(OrderErrorCode.CART_ITEM_NOT_FOUND, "장바구니 라인이 없습니다: " + line.id());
        }
        return new CartItemQuantityView(line.id(), quantity);
    }

    @Override
    @Transactional(readOnly = true)
    public CartView get(UUID userId) {
        List<CartItem> lines = repository.findByUserId(userId);
        if (lines.isEmpty()) {
            return new CartView(List.of(), new CartSummaryView(0), 0);
        }
        Map<UUID, PurchaseItemView> items = lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(
                        lines.stream().map(CartItem::combinationId).toList()))
                .stream()
                .collect(Collectors.toMap(PurchaseItemView::combinationId, Function.identity()));

        // 판매자 순서 = 그 판매자의 가장 최근 라인 순(lines 가 최근 순이라 처음 나온 순서를 지키면 된다)
        Map<UUID, List<CartItemView>> bySeller = new LinkedHashMap<>();
        long total = 0;
        int shown = 0;
        for (CartItem line : lines) {
            PurchaseItemView item = items.get(line.combinationId());
            if (item == null) {
                continue; // 조합은 지워지지 않는다(은퇴만 한다) — 담을 때 확인했으니 사실상 없는 경우
            }
            shown++;
            CartItemView view = toView(line, item);
            bySeller.computeIfAbsent(item.sellerId(), k -> new ArrayList<>()).add(view);
            if (view.purchasable() && !view.soldOut()) {
                total += view.subtotal();
            }
        }
        List<CartSellerGroupView> groups = bySeller.entrySet().stream()
                .map(e -> new CartSellerGroupView(e.getKey(), List.copyOf(e.getValue())))
                .toList();
        return new CartView(groups, new CartSummaryView(total), shown);
    }

    @Override
    @Transactional
    public void remove(RemoveCartItemsCommand command) {
        repository.deleteByIdsAndUserId(command.cartItemIds(), command.userId());
    }

    @Override
    @Transactional
    public void removeAll(UUID userId) {
        repository.deleteAllByUserId(userId);
    }

    private Optional<PurchaseItemView> lookup(UUID combinationId) {
        return lookupPurchaseItems.lookup(new LookupPurchaseItemsCommand(List.of(combinationId))).stream()
                .findFirst();
    }

    private static void requirePositive(int quantity) {
        if (quantity < 1) {
            throw new OrderException(OrderErrorCode.INVALID_CART_QUANTITY);
        }
    }

    private static void requireAvailable(PurchaseItemView item) {
        if (!item.purchasable() || item.availableStock() <= 0) {
            throw new OrderException(OrderErrorCode.PRODUCT_UNAVAILABLE,
                    "판매 불가 또는 품절: " + item.combinationId());
        }
    }

    private static CartItemView toView(CartItem line, PurchaseItemView item) {
        return new CartItemView(
                line.id(),
                item.productId(),
                item.productName(),
                item.thumbnailKey(),
                line.combinationId(),
                item.optionLabel(),
                item.purchasable(),
                item.availableStock() <= 0,
                item.unitPrice(),
                line.quantity(),
                (long) item.unitPrice() * line.quantity());
    }
}
