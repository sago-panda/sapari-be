package com.sapari.order.command;

import java.util.UUID;

/**
 * 장바구니 담기.
 *
 * @param userId        구매자 id
 * @param productId     상품 id
 * @param combinationId 옵션 조합 id(옵션 없는 상품은 기본 조합 id)
 * @param quantity      담을 수량(1 이상)
 */
public record AddCartItemCommand(UUID userId, UUID productId, UUID combinationId, int quantity) {
}
