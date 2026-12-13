package com.sapari.product.command;

/**
 * 구매자 상품 목록 정렬. 가격순은 재고 있는 조합의 할인 후 최저가 기준이고, 품절 상품은 오름·내림 모두 맨 뒤에 온다.
 */
public enum ProductSort {
    LATEST,
    PRICE_ASC,
    PRICE_DESC
}
