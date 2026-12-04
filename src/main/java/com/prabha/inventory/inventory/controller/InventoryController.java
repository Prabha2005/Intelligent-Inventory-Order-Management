package com.prabha.inventory.inventory.controller;

import com.prabha.inventory.inventory.dto.InventoryQuantityRequest;
import com.prabha.inventory.inventory.dto.InventoryResponse;
import com.prabha.inventory.inventory.dto.InventoryTransactionResponse;
import com.prabha.inventory.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

	private final InventoryService inventoryService;

	public InventoryController(InventoryService inventoryService) {
		this.inventoryService = inventoryService;
	}

	@PostMapping("/{productId}")
	public ResponseEntity<InventoryResponse> createInventory(
			@PathVariable Long productId,
			@Valid @RequestBody InventoryQuantityRequest request) {
		InventoryResponse inventory = inventoryService.createInventory(productId, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(inventory);
	}

	@GetMapping("/{productId}")
	public InventoryResponse getInventory(@PathVariable Long productId) {
		return inventoryService.getInventoryByProductId(productId);
	}

	@GetMapping("/{productId}/transactions")
	public List<InventoryTransactionResponse> getTransactionHistory(@PathVariable Long productId) {
		return inventoryService.getTransactionHistory(productId);
	}

	@PutMapping("/{productId}/stock")
	public InventoryResponse updateStock(
			@PathVariable Long productId,
			@Valid @RequestBody InventoryQuantityRequest request) {
		return inventoryService.updateStock(productId, request);
	}

	@GetMapping
	public List<InventoryResponse> getAllInventory() {
		return inventoryService.getAllInventory();
	}
}
