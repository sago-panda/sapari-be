package com.sapari.product.domain.model.product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * 구매자 상품 목록 카드용 읽기 모델. 영속 어댑터가 프로젝션 쿼리로 직접 채운다 — 풀 애그리거트를 로딩하지 않는다.
 *
 * @param id           상품 id
 * @param sellerId     판매자 id
 * @param name         상품명
 * @param basePrice    기본가. 품절이라 {@code minPrice}가 없을 때 카드가 보여 줄 가격
 * @param minPrice     재고 있는 조합의 할인 후 최저가(캐시). 품절이면 null
 * @param hasStock     재고 있는 조합 존재 여부(캐시). false 면 품절
 * @param reviewCount  리뷰 수(캐시)
 * @param avgRating    평균 별점(캐시), 리뷰 없으면 null
 * @param thumbnailKey 대표 이미지(GALLERY 최소 sortOrder) 스토리지 키, 없으면 null
 * @param createdAt    등록 일시. 최신순 정렬키이자 커서 위치
 */
public record ProductCard(
        UUID id,
        UUID sellerId,
        String name,
        Integer basePrice,
        Integer minPrice,
        Boolean hasStock,
        Integer reviewCount,
        BigDecimal avgRating,
        String thumbnailKey,
        Instant createdAt
) {
}
