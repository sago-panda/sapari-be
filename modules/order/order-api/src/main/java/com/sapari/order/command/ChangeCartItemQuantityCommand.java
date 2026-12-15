package com.sapari.order.command;

import java.util.UUID;

/**
 * 장바구니 라인 수량 변경.
 *
 * @param userId     구매자 id
 * @param cartItemId 장바구니 라인 id
 * @param quantity   바꿀 수량(1 이상)
 */
public record ChangeCartItemQuantityCommand(UUID userId, UUID cartItemId, int quantity) {
}
