package com.sapari.order.view;

import java.util.List;
import java.util.UUID;

/**
 * 판매자별 장바구니 묶음.
 *
 * @param sellerId 판매자 id
 * @param items    이 판매자의 라인, 최근에 담은 순
 */
public record CartSellerGroupView(UUID sellerId, List<CartItemView> items) {
}
