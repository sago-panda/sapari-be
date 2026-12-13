package com.sapari.product.domain.model.product;

/**
 * 구매자 상품 목록 정렬. 가격순은 재고 있는 조합의 최저가({@code min_price}) 기준이고, 품절(최저가 없음)은 오름·내림 모두 맨 뒤다.
 */
public enum ProductListOrder {
    LATEST,
    PRICE_ASC,
    PRICE_DESC
}
