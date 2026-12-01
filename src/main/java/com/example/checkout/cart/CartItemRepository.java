package com.example.checkout.cart;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItemEntity, UUID> {

	List<CartItemEntity> findAllByCart_IdOrderBySkuAsc(UUID cartId);

	Optional<CartItemEntity> findByCart_IdAndSku(UUID cartId, String sku);
}
