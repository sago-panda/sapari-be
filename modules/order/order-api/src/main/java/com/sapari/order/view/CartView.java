package com.sapari.order.view;

import java.util.List;

/**
 * 장바구니 조회 결과.
 *
 * @param groups         판매자별 묶음. 판매자 순서는 그 판매자의 가장 최근 라인 순
 * @param summary        합계
 * @param totalLineCount 전체 라인 수(상한 100)
 */
public record CartView(List<CartSellerGroupView> groups, CartSummaryView summary, int totalLineCount) {
}
