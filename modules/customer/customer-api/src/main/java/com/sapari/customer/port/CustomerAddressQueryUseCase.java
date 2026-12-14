package com.sapari.customer.port;

import java.util.UUID;

import com.sapari.customer.view.CustomerAddressView;

/**
 * 다른 도메인(주문)이 배송지를 스냅샷으로 가져갈 때 쓰는 조회 포트. 남의 배송지면 {@code CUSTOMER} 의
 * ADDRESS_NOT_FOUND 로 실패한다.
 */
public interface CustomerAddressQueryUseCase {

    CustomerAddressView getAddress(UUID userId, UUID addressId);
}
