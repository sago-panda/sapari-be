package com.sapari.product.view;

import java.util.UUID;

/**
 * 구매 대상 조합의 현재 상태. 장바구니·주문이 담기·조회 시점에 가격·재고·판매 여부를 확인하는 데 쓴다.
 *
 * @param combinationId  옵션 조합 id
 * @param productId      상품 id
 * @param sellerId       판매자 id
 * @param productName    상품명
 * @param thumbnailKey   대표 이미지 스토리지 키, 없으면 null
 * @param optionLabel    옵션 표시(예: {@code 색상:빨강/사이즈:M}), 옵션 없는 상품은 빈 문자열
 * @param unitPrice      현재 판매가
 * @param availableStock 가용 재고(재고 - 예약)
 * @param purchasable    판매 중이고 삭제되지 않은 상품의 단종되지 않은 조합인지. 재고 유무는 따로 본다
 */
public record PurchaseItemView(
        UUID combinationId,
        UUID productId,
        UUID sellerId,
        String productName,
        String thumbnailKey,
        String optionLabel,
        int unitPrice,
        int availableStock,
        boolean purchasable
) {
}
