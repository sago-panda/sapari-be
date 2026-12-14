package com.sapari.customer.infrastructure.persistence.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.springframework.beans.factory.annotation.Autowired;

import com.sapari.customer.domain.model.CustomerAddress;
import com.sapari.customer.infrastructure.crypto.AddressFieldCipher;
import com.sapari.customer.infrastructure.persistence.entity.CustomerAddressEntity;

/** 엔티티(암호문) ↔ 도메인(평문). 개인정보 컬럼의 암·복호화 경계가 여기 하나다. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public abstract class CustomerAddressMapper {

    @Autowired
    protected AddressFieldCipher cipher;

    @Mapping(target = "recipientName", qualifiedByName = "decrypt")
    @Mapping(target = "phone", qualifiedByName = "decrypt")
    @Mapping(target = "address", qualifiedByName = "decrypt")
    @Mapping(target = "addressDetail", qualifiedByName = "decrypt")
    @Mapping(target = "isDefault", source = "default")
    public abstract CustomerAddress toDomain(CustomerAddressEntity entity);

    public CustomerAddressEntity toNewEntity(CustomerAddress address) {
        return CustomerAddressEntity.of(address.userId(), address.alias(), cipher.encrypt(address.recipientName()),
                cipher.encrypt(address.phone()), cipher.encrypt(address.address()),
                cipher.encrypt(address.addressDetail()), address.postalCode(), address.isDefault());
    }

    public void apply(CustomerAddress address, CustomerAddressEntity entity) {
        entity.apply(address.alias(), cipher.encrypt(address.recipientName()), cipher.encrypt(address.phone()),
                cipher.encrypt(address.address()), cipher.encrypt(address.addressDetail()), address.postalCode(),
                address.isDefault());
    }

    @Named("decrypt")
    protected String decrypt(String stored) {
        return cipher.decrypt(stored);
    }
}
