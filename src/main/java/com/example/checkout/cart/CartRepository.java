package com.example.checkout.cart;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface CartRepository extends JpaRepository<CartEntity, UUID> {

	@Query("select c from CartEntity c where c.user.id = :userId and c.status = :status")
	Optional<CartEntity> findByUserIdAndStatus(@Param("userId") UUID userId, @Param("status") CartStatus status);

	Page<CartEntity> findAllByUser_IdOrderByUpdatedAtDescIdAsc(UUID userId, Pageable pageable);

	Optional<CartEntity> findByIdAndUser_Id(UUID cartId, UUID userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartEntity c where c.user.id = :userId and c.status = :status")
	Optional<CartEntity> lockByUserIdAndStatus(@Param("userId") UUID userId, @Param("status") CartStatus status);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartEntity c where c.id = :cartId and c.user.id = :userId")
	Optional<CartEntity> lockByIdAndUserId(@Param("cartId") UUID cartId, @Param("userId") UUID userId);
}
