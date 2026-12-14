package com.sapari.apiapp.controller.customer;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.apiapp.controller.customer.dto.request.CustomerAddressRequest;
import com.sapari.apiapp.controller.customer.dto.response.CustomerAddressIdResponse;
import com.sapari.apiapp.controller.customer.dto.response.CustomerAddressResponse;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.customer.port.CustomerAddressUseCase;

/** 구매자 배송지(명세 3.1~3.5). 인증 필수 — ApiSecurityConfig 의 CUSTOMER_PROTECTED_MATCHERS. */
@RestController
@RequestMapping("/api/v1/customers/me/addresses")
@RequiredArgsConstructor
public class CustomerAddressController {

    private final CustomerAddressUseCase customerAddressUseCase;

    @GetMapping
    public ResponseEnvelope<List<CustomerAddressResponse>> getAddresses(@CurrentUserId UUID userId) {
        return ResponseEnvelope.success(customerAddressUseCase.getAddresses(userId).stream()
                .map(CustomerAddressResponse::from)
                .toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEnvelope<CustomerAddressIdResponse> addAddress(
            @CurrentUserId UUID userId,
            @Valid @RequestBody CustomerAddressRequest request
    ) {
        return ResponseEnvelope.success(
                new CustomerAddressIdResponse(customerAddressUseCase.addAddress(userId, request.toCommand())));
    }

    @PutMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateAddress(
            @CurrentUserId UUID userId,
            @PathVariable UUID addressId,
            @Valid @RequestBody CustomerAddressRequest request
    ) {
        customerAddressUseCase.updateAddress(userId, addressId, request.toCommand());
    }

    @DeleteMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAddress(@CurrentUserId UUID userId, @PathVariable UUID addressId) {
        customerAddressUseCase.deleteAddress(userId, addressId);
    }

    @PatchMapping("/{addressId}/default")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeDefaultAddress(@CurrentUserId UUID userId, @PathVariable UUID addressId) {
        customerAddressUseCase.changeDefaultAddress(userId, addressId);
    }
}
