package com.sapari.seller.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sapari.seller.infrastructure.persistence.entity.ShippingPolicyEntity;

public interface ShippingPolicyJpaRepository extends JpaRepository<ShippingPolicyEntity, UUID> {

    boolean existsBySellerId(UUID sellerId);

    Optional<ShippingPolicyEntity> findBySellerIdAndDefaultPolicyTrue(UUID sellerId);

    @Query("""
            select p from ShippingPolicyEntity p
            where p.sellerId = :sellerId
            order by p.defaultPolicy desc, p.createdAt asc, p.id asc
            """)
    List<ShippingPolicyEntity> findAllBySellerIdDefaultFirst(@Param("sellerId") UUID sellerId);
}
