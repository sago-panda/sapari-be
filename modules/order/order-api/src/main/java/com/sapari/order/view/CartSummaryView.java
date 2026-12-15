package com.sapari.order.view;

/**
 * 장바구니 합계. 배송비는 아직 없다(SPR-239 배송비 정책 이후).
 *
 * @param totalProductAmount 지금 살 수 있는 라인(판매 중·재고 있음)의 상품 금액 합
 */
public record CartSummaryView(long totalProductAmount) {
}
