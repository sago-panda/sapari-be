package com.sapari.apiapp.controller.customer.dto.response;

import java.util.UUID;

import com.sapari.customer.view.CustomerAddressView;

public record CustomerAddressResponse(
        UUID id,
        String alias,
        String recipientName,
        String phone,
        String postalCode,
        String address,
        String addressDetail,
        boolean isDefault
) {

    public static CustomerAddressResponse from(CustomerAddressView view) {
        return new CustomerAddressResponse(view.id(), view.alias(), view.recipientName(), view.phone(),
                view.postalCode(), view.address(), view.addressDetail(), view.isDefault());
    }
}
