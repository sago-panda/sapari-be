package com.sapari.product.domain.model.product;

import java.time.Instant;
import java.util.UUID;

/**
 * 구매자 상품 목록의 keyset 위치(직전 페이지 마지막 행). 정렬마다 정렬키가 달라 정렬별 변형으로 나눈다.
 */
public sealed interface ProductListPosition {

    UUID id();

    /** 최신순 위치 — (등록 일시, id). */
    record Latest(Instant createdAt, UUID id) implements ProductListPosition {
    }

    /** 가격순 위치 — (최저가, id). {@code minPrice} null 은 품절 구간의 위치다. */
    record Price(Integer minPrice, UUID id) implements ProductListPosition {
    }
}
