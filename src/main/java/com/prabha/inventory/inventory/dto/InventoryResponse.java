package com.prabha.inventory.inventory.dto;

import java.time.Instant;

public class InventoryResponse {

	private final Long id;
	private final Long productId;
	private final Integer quantity;
	private final Instant createdAt;
	private final Instant updatedAt;

	public InventoryResponse(Long id, Long productId, Integer quantity, Instant createdAt, Instant updatedAt) {
		this.id = id;
		this.productId = productId;
		this.quantity = quantity;
		this.createdAt = createdAt;
		this.updatedAt = updatedAt;
	}

	public Long getId() {
		return id;
	}

	public Long getProductId() {
		return productId;
	}

	public Integer getQuantity() {
		return quantity;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
