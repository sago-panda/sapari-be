package com.sapari.customer.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.sapari.customer.domain.exception.CustomerErrorCode;
import com.sapari.customer.domain.exception.CustomerException;
import com.sapari.customer.domain.model.CustomerAddress;
import com.sapari.customer.domain.repository.CustomerAddressRepository;
import com.sapari.customer.infrastructure.persistence.entity.CustomerAddressEntity;
import com.sapari.customer.infrastructure.persistence.mapper.CustomerAddressMapper;

@Repository
@RequiredArgsConstructor
public class CustomerAddressRepositoryImpl implements CustomerAddressRepository {

    private static final String LOCK_NAMESPACE = "customer_address:";

    private final CustomerAddressJpaRepository jpaRepository;
    private final CustomerAddressMapper mapper;
    private final EntityManager entityManager;

    @Override
    public void lockUser(UUID userId) {
        // 트랜잭션 범위 advisory lock — 커밋·롤백 때 자동 해제. 사용자 행이 customer_schema 에 없어 행 잠금 대신 쓴다.
        entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .setParameter("key", LOCK_NAMESPACE + userId)
                .getSingleResult();
    }

    @Override
    public List<CustomerAddress> findAllByUserId(UUID userId) {
        return jpaRepository.findAllForUser(userId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<CustomerAddress> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserId(id, userId).map(mapper::toDomain);
    }

    @Override
    public Optional<CustomerAddress> findLatestByUserId(UUID userId) {
        return jpaRepository.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId).map(mapper::toDomain);
    }

    @Override
    public long countByUserId(UUID userId) {
        return jpaRepository.countByUserId(userId);
    }

    @Override
    public void clearDefault(UUID userId) {
        jpaRepository.clearDefault(userId);
    }

    @Override
    public CustomerAddress save(CustomerAddress address) {
        if (address.id() == null) {
            return mapper.toDomain(jpaRepository.saveAndFlush(mapper.toNewEntity(address)));
        }
        CustomerAddressEntity entity = jpaRepository.findByIdAndUserId(address.id(), address.userId())
                .orElseThrow(() -> new CustomerException(CustomerErrorCode.ADDRESS_NOT_FOUND));
        mapper.apply(address, entity);
        return mapper.toDomain(jpaRepository.saveAndFlush(entity));
    }

    @Override
    public void delete(UUID id, UUID userId) {
        jpaRepository.deleteByIdAndUserIdNow(id, userId);
    }
}
