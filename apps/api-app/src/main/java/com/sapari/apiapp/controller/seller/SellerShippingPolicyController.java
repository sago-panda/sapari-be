package com.sapari.apiapp.controller.seller;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.apiapp.controller.seller.dto.request.ShippingPolicyCreateRequest;
import com.sapari.common.response.ResponseEnvelope;
import com.sapari.common.web.security.CurrentUserId;
import com.sapari.seller.port.SellerShippingPolicyUseCase;
import com.sapari.seller.view.ShippingPolicyView;

@RestController
@RequestMapping("/api/v1/sellers/shipping-policies")
@RequiredArgsConstructor
public class SellerShippingPolicyController {

    private final SellerShippingPolicyUseCase sellerShippingPolicyUseCase;

    @GetMapping
    public ResponseEnvelope<List<ShippingPolicyView>> getMyPolicies(@CurrentUserId UUID sellerId) {
        return ResponseEnvelope.success(sellerShippingPolicyUseCase.getMyPolicies(sellerId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEnvelope<ShippingPolicyView> create(
            @CurrentUserId UUID sellerId,
            @Valid @RequestBody ShippingPolicyCreateRequest request
    ) {
        return ResponseEnvelope.success(sellerShippingPolicyUseCase.create(request.toCommand(sellerId)));
    }
}
