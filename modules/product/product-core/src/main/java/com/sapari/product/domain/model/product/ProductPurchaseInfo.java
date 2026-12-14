package com.sapari.product.domain.model.product;

import java.util.UUID;

/**
 * 구매 대상 조회용 상품 요약 프로젝션. 자식(옵션·태그)은 담지 않는다.
 *
 * @param productId    상품 id
 * @param sellerId     판매자 id
 * @param name         상품명
 * @param status       판매 상태
 * @param deleted      소프트 삭제 여부
 * @param thumbnailKey 대표 이미지 키, 없으면 null
 */
public record ProductPurchaseInfo(
        UUID productId,
        UUID sellerId,
        String name,
        ProductStatus status,
        boolean deleted,
        String thumbnailKey
) {
}
