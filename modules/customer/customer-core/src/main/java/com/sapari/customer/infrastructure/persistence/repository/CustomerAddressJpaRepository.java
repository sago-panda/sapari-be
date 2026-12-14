package com.sapari.customer.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.sapari.customer.infrastructure.persistence.entity.CustomerAddressEntity;

public interface CustomerAddressJpaRepository extends JpaRepository<CustomerAddressEntity, UUID> {

    @Query("select a from CustomerAddressEntity a where a.userId = :userId "
            + "order by a.isDefault desc, a.createdAt desc, a.id desc")
    List<CustomerAddressEntity> findAllForUser(UUID userId);

    Optional<CustomerAddressEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<CustomerAddressEntity> findFirstByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    long countByUserId(UUID userId);

    // 벌크 UPDATE 는 즉시 실행된다 — 이어지는 새 기본 쓰기가 부분 유니크 인덱스와 부딪히지 않게 하는 순서 보장.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CustomerAddressEntity a set a.isDefault = false where a.userId = :userId and a.isDefault = true")
    void clearDefault(UUID userId);

    // 엔티티 remove 는 flush 때 UPDATE 뒤에 실행되어, 삭제 직후 승격 UPDATE 가 인덱스와 부딪힌다 — 벌크로 즉시 지운다.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from CustomerAddressEntity a where a.id = :id and a.userId = :userId")
    void deleteByIdAndUserIdNow(UUID id, UUID userId);
}
