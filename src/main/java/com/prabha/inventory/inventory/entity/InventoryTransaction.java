package com.prabha.inventory.inventory.entity;

import com.prabha.inventory.product.entity.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "inventory_transactions", indexes = {
		@Index(
				name = "idx_inventory_transaction_product_created_id",
				columnList = "product_id, created_at DESC, id DESC")
})
public class InventoryTransaction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@NotNull
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(
			name = "product_id",
			nullable = false,
			updatable = false,
			foreignKey = @ForeignKey(name = "fk_inventory_transactions_product"))
	private Product product;

	@NotNull
	@PositiveOrZero
	@Column(name = "quantity_before", nullable = false, updatable = false)
	private Integer quantityBefore;

	@NotNull
	@PositiveOrZero
	@Column(name = "quantity_after", nullable = false, updatable = false)
	private Integer quantityAfter;

	@NotNull
	@Column(name = "quantity_changed", nullable = false, updatable = false)
	private Integer quantityChanged;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "transaction_type", nullable = false, length = 32, updatable = false)
	private InventoryTransactionType transactionType;

	@Column(name = "reference_type", length = 50, updatable = false)
	private String referenceType;

	@Column(name = "reference_id", updatable = false)
	private Long referenceId;

	@NotNull
	@Column(nullable = false, length = 255, updatable = false)
	private String reason;

	@NotNull
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected InventoryTransaction() {
	}

	public InventoryTransaction(
			Product product,
			Integer quantityBefore,
			Integer quantityAfter,
			InventoryTransactionType transactionType,
			String referenceType,
			Long referenceId,
			String reason) {
		this.product = Objects.requireNonNull(product, "Product is required.");
		this.quantityBefore = requireNonNegative(quantityBefore, "Quantity before");
		this.quantityAfter = requireNonNegative(quantityAfter, "Quantity after");
		if (this.quantityBefore.equals(this.quantityAfter)) {
			throw new IllegalArgumentException("An inventory transaction must change the quantity.");
		}
		this.quantityChanged = Math.subtractExact(this.quantityAfter, this.quantityBefore);
		this.transactionType = Objects.requireNonNull(transactionType, "Transaction type is required.");
		boolean typeMatchesQuantityChange = switch (this.transactionType) {
			case STOCK_ADDED, STOCK_RELEASED -> this.quantityChanged > 0;
			case STOCK_RESERVED -> this.quantityChanged < 0;
			case STOCK_UPDATED -> this.quantityChanged != 0;
		};
		if (!typeMatchesQuantityChange) {
			throw new IllegalArgumentException(
					"Quantity change is incompatible with transaction type " + this.transactionType + ".");
		}
		if ((referenceType == null) != (referenceId == null)) {
			throw new IllegalArgumentException("Reference type and reference ID must both be provided or omitted.");
		}
		this.referenceType = referenceType;
		this.referenceId = referenceId;
		if (reason == null || reason.isBlank() || reason.length() > 255) {
			throw new IllegalArgumentException("Reason must contain between 1 and 255 characters.");
		}
		this.reason = reason;
	}

	@PrePersist
	protected void setCreationTimestamp() {
		createdAt = Instant.now();
	}

	private Integer requireNonNegative(Integer quantity, String fieldName) {
		if (quantity == null || quantity < 0) {
			throw new IllegalArgumentException(fieldName + " must be zero or greater.");
		}
		return quantity;
	}

	public Long getId() {
		return id;
	}

	public Product getProduct() {
		return product;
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
