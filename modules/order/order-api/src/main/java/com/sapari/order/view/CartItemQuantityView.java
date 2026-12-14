package com.sapari.order.view;

import java.util.UUID;

/**
 * 담기·수량 변경 결과. 재고까지로 맞춰졌으면 {@code quantity} 가 요청보다 작다.
 *
 * @param cartItemId 장바구니 라인 id
 * @param quantity   반영된 수량
 */
public record CartItemQuantityView(UUID cartItemId, int quantity) {
}
