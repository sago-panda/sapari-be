package com.sapari.customer.port;

import java.util.List;
import java.util.UUID;

import com.sapari.customer.command.CustomerAddressCommand;
import com.sapari.customer.view.CustomerAddressView;

/**
 * 구매자 본인의 배송지 관리. 모든 동작은 {@code userId} 의 배송지로 한정되고, 남의 배송지 id 는 없는 것과 같다.
 * 배송지가 하나 이상이면 기본 배송지는 정확히 하나다.
 */
public interface CustomerAddressUseCase {

    /** 기본 배송지가 먼저, 나머지는 최근 추가 순. */
    List<CustomerAddressView> getAddresses(UUID userId);

    UUID addAddress(UUID userId, CustomerAddressCommand command);

    void updateAddress(UUID userId, UUID addressId, CustomerAddressCommand command);

    void deleteAddress(UUID userId, UUID addressId);

    void changeDefaultAddress(UUID userId, UUID addressId);
}
