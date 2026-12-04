package com.prabha.inventory.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public class CreateOrderRequest {

	@NotEmpty(message = "An order must contain at least one item")
	private List<@NotNull @Valid CreateOrderItemRequest> items;

	public CreateOrderRequest() {
	}

	public List<CreateOrderItemRequest> getItems() {
		return items;
	}

	public void setItems(List<CreateOrderItemRequest> items) {
		this.items = items;
	}
}
