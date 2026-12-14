package com.sapari.order.view;

import java.util.UUID;

/**
 * 장바구니 라인. 가격·재고·판매 여부는 조회 시점의 상품 상태다.
 *
 * @param cartItemId    장바구니 라인 id
 * @param productId     상품 id
 * @param productName   상품명
 * @param thumbnailKey  대표 이미지 스토리지 키, 없으면 null
 * @param combinationId 옵션 조합 id
 * @param optionLabel   옵션 표시(예: {@code 색상:빨강/사이즈:M}), 옵션 없는 상품은 빈 문자열
 * @param purchasable   판매 중인 상품의 단종되지 않은 조합인지
 * @param soldOut       가용 재고가 없는지
 * @param unitPrice     현재 판매가
 * @param quantity      담긴 수량
 * @param subtotal      {@code unitPrice × quantity}
 */
public record CartItemView(
        UUID cartItemId,
        UUID productId,
        String productName,
        String thumbnailKey,
        UUID combinationId,
        String optionLabel,
        boolean purchasable,
        boolean soldOut,
        int unitPrice,
        int quantity,
        long subtotal
) {
}
