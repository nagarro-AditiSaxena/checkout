package com.example.checkout.checkout;

import java.time.Instant;
import java.util.UUID;

import com.example.checkout.cart.CartEntity;
import com.example.checkout.persistence.UserEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "checkout_sessions")
public class CheckoutSessionEntity {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private UserEntity user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "source_cart_id", nullable = false, unique = true)
	private CartEntity sourceCart;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private CheckoutSessionStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected CheckoutSessionEntity() {
	}

	public CheckoutSessionEntity(UUID id, UserEntity user, CartEntity sourceCart, Instant createdAt) {
		this.id = id;
		this.user = user;
		this.sourceCart = sourceCart;
		this.status = CheckoutSessionStatus.SUBMITTED;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return user.getId();
	}

	public UUID getSourceCartId() {
		return sourceCart.getId();
	}

	public CheckoutSessionStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
