package com.prabha.inventory.inventory.service;

public class InventoryProductNotFoundException extends RuntimeException {

	public InventoryProductNotFoundException(Long productId) {
		super("Product with ID " + productId + " was not found");
	}
}
