package com.sapari.order.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * 장바구니 라인. 구매자 한 명의 한 옵션 조합이 한 라인이다 — 같은 조합을 다시 담으면 새 라인이 아니라 수량이 합쳐진다.
 * 옵션 없는 상품도 기본 조합 id 를 가진다(product AGENTS.md, Combination invariants).
 */
public record CartItem(
        UUID id,
        UUID userId,
        UUID productId,
        UUID combinationId,
        int quantity,
        Instant createdAt,
        Instant updatedAt
) {
}
