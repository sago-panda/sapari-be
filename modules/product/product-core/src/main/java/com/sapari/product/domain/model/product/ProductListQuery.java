package com.sapari.product.domain.model.product;

import java.util.List;

/**
 * 구매자 상품 목록 조회 조건.
 *
 * @param categoryIds 이 카테고리들에 속한 상품만. null 이면 카테고리 무관
 * @param order       정렬
 * @param after       직전 페이지 마지막 행의 위치. null 이면 첫 페이지. 정렬과 같은 변형이어야 한다
 * @param limit       최대 행 수
 */
public record ProductListQuery(
        List<Long> categoryIds,
        ProductListOrder order,
        ProductListPosition after,
        int limit
) {
}
