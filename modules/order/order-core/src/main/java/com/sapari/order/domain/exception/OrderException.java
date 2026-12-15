package com.sapari.order.domain.exception;

import com.sapari.common.core.exception.BusinessException;

/**
 * 주문 도메인 예외. {@link OrderErrorCode} 를 들고 다니며 {@code GlobalExceptionHandler} 가 응답으로 바꾼다.
 */
public class OrderException extends BusinessException {

    public OrderException(OrderErrorCode errorCode) {
        super(errorCode);
    }

    /**
     * @param debugMessage 로그용 메시지(응답에는 나가지 않는다)
     */
    public OrderException(OrderErrorCode errorCode, String debugMessage) {
        super(errorCode, debugMessage);
    }

    @Override
    public OrderErrorCode getErrorCode() {
        return (OrderErrorCode) super.getErrorCode();
    }
}
