package com.sapari.product.view;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 구매자 상품 목록 카드 뷰.
 *
 * @param productId    상품 id
 * @param sellerId     판매자 id
 * @param name         상품명
 * @param basePrice    기본가. 품절이라 {@code minPrice}가 없을 때 보여 줄 가격
 * @param minPrice     재고 있는 조합의 할인 후 최저가. 품절이면 null
 * @param hasStock     재고 여부. false 면 품절
 * @param thumbnailKey 대표 이미지 스토리지 키, 없으면 null
 * @param reviewCount  리뷰 수
 * @param avgRating    평균 별점, 리뷰 없으면 null
 */
public record ProductCardView(
        UUID productId,
        UUID sellerId,
        String name,
        Integer basePrice,
        Integer minPrice,
        Boolean hasStock,
        String thumbnailKey,
        Integer reviewCount,
        BigDecimal avgRating
) {
}
