package com.prabha.inventory.inventory.service;

public class InventoryAlreadyExistsException extends RuntimeException {

	public InventoryAlreadyExistsException(Long productId) {
		super("Inventory for product ID " + productId + " already exists");
	}
}
