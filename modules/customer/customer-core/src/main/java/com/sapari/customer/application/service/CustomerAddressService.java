package com.sapari.customer.application.service;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sapari.customer.command.CustomerAddressCommand;
import com.sapari.customer.domain.exception.CustomerErrorCode;
import com.sapari.customer.domain.exception.CustomerException;
import com.sapari.customer.domain.model.CustomerAddress;
import com.sapari.customer.domain.repository.CustomerAddressRepository;
import com.sapari.customer.port.CustomerAddressQueryUseCase;
import com.sapari.customer.port.CustomerAddressUseCase;
import com.sapari.customer.view.CustomerAddressView;

/**
 * 배송지가 하나 이상이면 기본은 정확히 하나: 첫 배송지는 기본이 되고, 기본을 지우면 가장 최근 배송지가 기본이 되며,
 * 기본 배송지의 기본 표시는 다른 배송지를 기본으로 지정해야만 넘어간다. 변경은 사용자별 잠금 아래에서 한다.
 */
@Service
@RequiredArgsConstructor
public class CustomerAddressService implements CustomerAddressUseCase, CustomerAddressQueryUseCase {

    private final CustomerAddressRepository repository;

    @Override
    @Transactional(readOnly = true)
    public List<CustomerAddressView> getAddresses(UUID userId) {
        return repository.findAllByUserId(userId).stream().map(CustomerAddressService::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerAddressView getAddress(UUID userId, UUID addressId) {
        return toView(find(userId, addressId));
    }

    @Override
    @Transactional
    public UUID addAddress(UUID userId, CustomerAddressCommand command) {
        CustomerAddress address = CustomerAddress.create(userId, command.alias(), command.recipientName(),
                command.phone(), command.postalCode(), command.address(), command.addressDetail(),
                command.isDefault());
        repository.lockUser(userId);
        long count = repository.countByUserId(userId);
        if (count >= CustomerAddress.MAX_PER_USER) {
            throw new CustomerException(CustomerErrorCode.ADDRESS_LIMIT_EXCEEDED);
        }
        if (count == 0) {
            address = address.asDefault();
        } else if (address.isDefault()) {
            repository.clearDefault(userId);
        }
        return repository.save(address).id();
    }

    @Override
    @Transactional
    public void updateAddress(UUID userId, UUID addressId, CustomerAddressCommand command) {
        repository.lockUser(userId);
        CustomerAddress updated = find(userId, addressId).withDetails(command.alias(), command.recipientName(),
                command.phone(), command.postalCode(), command.address(), command.addressDetail());
        if (command.isDefault() && !updated.isDefault()) {
            repository.clearDefault(userId);
            updated = updated.asDefault();
        }
        repository.save(updated);
    }

    @Override
    @Transactional
    public void deleteAddress(UUID userId, UUID addressId) {
        repository.lockUser(userId);
        CustomerAddress target = find(userId, addressId);
        repository.delete(target.id(), userId);
        if (target.isDefault()) {
            repository.findLatestByUserId(userId).ifPresent(next -> repository.save(next.asDefault()));
        }
    }

    @Override
    @Transactional
    public void changeDefaultAddress(UUID userId, UUID addressId) {
        repository.lockUser(userId);
        CustomerAddress target = find(userId, addressId);
        if (target.isDefault()) {
            return;
        }
        repository.clearDefault(userId);
        repository.save(target.asDefault());
    }

    private CustomerAddress find(UUID userId, UUID addressId) {
        return repository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new CustomerException(CustomerErrorCode.ADDRESS_NOT_FOUND));
    }

    private static CustomerAddressView toView(CustomerAddress address) {
        return new CustomerAddressView(address.id(), address.alias(), address.recipientName(), address.phone(),
                address.postalCode(), address.address(), address.addressDetail(), address.isDefault());
    }
}
