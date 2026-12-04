package com.prabha.inventory.inventory.service;

public class InventoryNotFoundException extends RuntimeException {

	public InventoryNotFoundException(Long productId) {
		super("Inventory for product ID " + productId + " was not found");
	}
}
