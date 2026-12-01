package com.example.checkout.checkout;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutSessionRepository extends JpaRepository<CheckoutSessionEntity, UUID> {

	Optional<CheckoutSessionEntity> findBySourceCart_IdAndUser_Id(UUID sourceCartId, UUID userId);

	Optional<CheckoutSessionEntity> findByIdAndUser_Id(UUID id, UUID userId);
}
