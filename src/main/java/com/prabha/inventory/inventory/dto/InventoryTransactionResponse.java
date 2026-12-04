package com.prabha.inventory.inventory.dto;

import com.prabha.inventory.inventory.entity.InventoryTransactionType;

import java.time.Instant;

public class InventoryTransactionResponse {

	private final Long id;
	private final Long productId;
	private final Integer quantityBefore;
	private final Integer quantityAfter;
	private final Integer quantityChanged;
	private final InventoryTransactionType transactionType;
	private final String referenceType;
	private final Long referenceId;
	private final String reason;
	private final Instant createdAt;

	public InventoryTransactionResponse(
			Long id,
			Long productId,
			Integer quantityBefore,
			Integer quantityAfter,
			Integer quantityChanged,
			InventoryTransactionType transactionType,
			String referenceType,
			Long referenceId,
			String reason,
			Instant createdAt) {
		this.id = id;
		this.productId = productId;
		this.quantityBefore = quantityBefore;
		this.quantityAfter = quantityAfter;
		this.quantityChanged = quantityChanged;
		this.transactionType = transactionType;
		this.referenceType = referenceType;
		this.referenceId = referenceId;
		this.reason = reason;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getProductId() {
		return productId;
	}

	public Integer getQuantityBefore() {
		return quantityBefore;
	}

	public Integer getQuantityAfter() {
		return quantityAfter;
	}

	public Integer getQuantityChanged() {
		return quantityChanged;
	}

	public InventoryTransactionType getTransactionType() {
		return transactionType;
	}

	public String getReferenceType() {
		return referenceType;
	}

	public Long getReferenceId() {
		return referenceId;
	}

	public String getReason() {
		return reason;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
