package com.sapari.customer.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.sapari.customer.domain.model.CustomerAddress;

public interface CustomerAddressRepository {

    /** 같은 사용자의 배송지 변경을 트랜잭션 끝까지 직렬화한다(10개 한도·기본 하나 판정이 경합하지 않게). */
    void lockUser(UUID userId);

    /** 기본 배송지가 먼저, 나머지는 최근 추가 순. */
    List<CustomerAddress> findAllByUserId(UUID userId);

    Optional<CustomerAddress> findByIdAndUserId(UUID id, UUID userId);

    /** 가장 최근에 추가된 배송지(기본 승격 후보). */
    Optional<CustomerAddress> findLatestByUserId(UUID userId);

    long countByUserId(UUID userId);

    /** 사용자의 기본 배송지 표시를 즉시 해제한다 — 새 기본을 쓰기 전에 불러 부분 유니크 인덱스와 충돌하지 않게 한다. */
    void clearDefault(UUID userId);

    CustomerAddress save(CustomerAddress address);

    void delete(UUID id, UUID userId);
}
