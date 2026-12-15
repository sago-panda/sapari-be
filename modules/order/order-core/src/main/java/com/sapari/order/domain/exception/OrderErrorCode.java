package com.sapari.order.domain.exception;

import com.sapari.common.core.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 주문 도메인 에러 코드. 형식은 {@code ORDER-0xx}. 메시지는 클라이언트 노출용이라 내부 id 를 담지 않는다.
 */
@Getter
@RequiredArgsConstructor
public enum OrderErrorCode implements ErrorCode {

    CART_ITEM_NOT_FOUND(404, "ORDER-001", "장바구니 상품을 찾을 수 없습니다."),
    CART_LINE_LIMIT_EXCEEDED(409, "ORDER-002", "장바구니에는 최대 100개까지 담을 수 있습니다."),
    PRODUCT_UNAVAILABLE(409, "ORDER-003", "품절되었거나 판매 중이 아닌 상품입니다."),
    INVALID_CART_QUANTITY(400, "ORDER-004", "수량은 1개 이상이어야 합니다."),
    CART_PRODUCT_NOT_FOUND(404, "ORDER-005", "상품을 찾을 수 없습니다.");

    private final int status;
    private final String code;
    private final String message;
}
