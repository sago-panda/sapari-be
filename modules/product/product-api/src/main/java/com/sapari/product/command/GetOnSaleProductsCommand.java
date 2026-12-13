package com.sapari.product.command;

/**
 * 구매자 상품 목록 조회 입력(커서 기반 무한 스크롤).
 *
 * @param categoryId 이 카테고리와 그 하위 카테고리의 상품만. null 이면 전체
 * @param sort       정렬. null 이면 최신순
 * @param cursor     이전 페이지가 돌려준 불투명 커서. 같은 정렬에서 받은 것만 유효하다. null 이면 첫 페이지
 * @param size       페이지 크기. null·0 이하는 기본값, 상한 초과는 상한으로 정규화된다
 */
public record GetOnSaleProductsCommand(
        Long categoryId,
        ProductSort sort,
        String cursor,
        Integer size
) {
}
