package com.prabha.inventory.product.dto;

import java.math.BigDecimal;

public class ProductResponse {

	private final Long id;
	private final String sku;
	private final String name;
	private final String description;
	private final BigDecimal price;
	private final Boolean active;

	public ProductResponse(Long id, String sku, String name, String description, BigDecimal price, Boolean active) {
		this.id = id;
		this.sku = sku;
		this.name = name;
		this.description = description;
		this.price = price;
		this.active = active;
	}

	public Long getId() {
		return id;
	}

	public String getSku() {
		return sku;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public Boolean getActive() {
		return active;
	}
}
