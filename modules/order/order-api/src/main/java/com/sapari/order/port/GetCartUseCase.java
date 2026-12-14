package com.sapari.order.port;

import com.sapari.order.view.CartView;
import java.util.UUID;

/**
 * 장바구니 조회. 판매자별로 묶고 현재 가격·품절·판매 여부를 함께 돌려준다.
 */
public interface GetCartUseCase {

    CartView get(UUID userId);
}
