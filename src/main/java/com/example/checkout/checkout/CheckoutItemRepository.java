package com.example.checkout.checkout;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutItemRepository extends JpaRepository<CheckoutItemEntity, UUID> {

	List<CheckoutItemEntity> findAllByCheckoutSession_IdOrderBySkuAsc(UUID checkoutSessionId);
}
