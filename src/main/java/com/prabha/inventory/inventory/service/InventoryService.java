package com.prabha.inventory.inventory.service;

import com.prabha.inventory.inventory.dto.InventoryQuantityRequest;
import com.prabha.inventory.inventory.dto.InventoryResponse;
import com.prabha.inventory.inventory.dto.InventoryTransactionResponse;
import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.entity.InventoryTransaction;
import com.prabha.inventory.inventory.entity.InventoryTransactionType;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.inventory.repository.InventoryTransactionRepository;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class InventoryService {

	private final InventoryRepository inventoryRepository;
	private final InventoryTransactionRepository inventoryTransactionRepository;
	private final ProductRepository productRepository;

	public InventoryService(
			InventoryRepository inventoryRepository,
			InventoryTransactionRepository inventoryTransactionRepository,
			ProductRepository productRepository) {
		this.inventoryRepository = inventoryRepository;
		this.inventoryTransactionRepository = inventoryTransactionRepository;
		this.productRepository = productRepository;
	}

	@Transactional
	public InventoryResponse createInventory(Long productId, InventoryQuantityRequest request) {
		Product product = productRepository.findById(productId)
				.orElseThrow(() -> new InventoryProductNotFoundException(productId));

		if (inventoryRepository.existsByProduct_Id(productId)) {
			throw new InventoryAlreadyExistsException(productId);
		}

		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(request.getQuantity());
		Inventory savedInventory = inventoryRepository.save(inventory);
		if (savedInventory.getQuantity() > 0) {
			inventoryTransactionRepository.save(new InventoryTransaction(
					product,
					0,
					savedInventory.getQuantity(),
					InventoryTransactionType.STOCK_ADDED,
					null,
					null,
					"INITIAL_STOCK"));
		}
		return toResponse(savedInventory);
	}

	@Transactional(readOnly = true)
	public InventoryResponse getInventoryByProductId(Long productId) {
		Inventory inventory = inventoryRepository.findByProduct_Id(productId)
				.orElseThrow(() -> new InventoryNotFoundException(productId));
		return toResponse(inventory);
	}

	@Transactional(readOnly = true)
	public List<InventoryTransactionResponse> getTransactionHistory(Long productId) {
		if (!productRepository.existsById(productId)) {
			throw new InventoryProductNotFoundException(productId);
		}

		return inventoryTransactionRepository.findAllByProduct_IdOrderByCreatedAtDescIdDesc(productId)
				.stream()
				.map(this::toTransactionResponse)
				.toList();
	}

	@Transactional
	public InventoryResponse updateStock(Long productId, InventoryQuantityRequest request) {
		Inventory inventory = inventoryRepository.findByProductIdForUpdate(productId)
				.orElseThrow(() -> new InventoryNotFoundException(productId));
		Integer quantityBefore = inventory.getQuantity();
		Integer quantityAfter = request.getQuantity();
		inventory.setQuantity(quantityAfter);
		Inventory savedInventory = inventoryRepository.save(inventory);
		if (!quantityBefore.equals(quantityAfter)) {
			inventoryTransactionRepository.save(new InventoryTransaction(
					inventory.getProduct(),
					quantityBefore,
					quantityAfter,
					InventoryTransactionType.STOCK_UPDATED,
					null,
					null,
					"MANUAL_ADJUSTMENT"));
		}
		return toResponse(savedInventory);
	}

	@Transactional
	public boolean reserveStock(Long productId, int quantity, Long orderId) {
		validateReservationQuantity(quantity);
		Inventory inventory = inventoryRepository.findByProductIdForUpdate(productId)
				.orElseThrow(() -> new InventoryNotFoundException(productId));
		Integer quantityBefore = inventory.getQuantity();
		if (quantityBefore < quantity) {
			return false;
		}

		Integer quantityAfter = quantityBefore - quantity;
		inventory.setQuantity(quantityAfter);
		inventoryRepository.save(inventory);
		inventoryTransactionRepository.save(new InventoryTransaction(
				inventory.getProduct(),
				quantityBefore,
				quantityAfter,
				InventoryTransactionType.STOCK_RESERVED,
				"ORDER",
				orderId,
				"ORDER_PLACED"));
		return true;
	}

	@Transactional
	public void releaseStock(Long productId, int quantity, Long orderId, String reason) {
		validateReservationQuantity(quantity);
		Inventory inventory = inventoryRepository.findByProductIdForUpdate(productId)
				.orElseThrow(() -> new InventoryNotFoundException(productId));
		Integer quantityBefore = inventory.getQuantity();
		Integer quantityAfter = Math.addExact(quantityBefore, quantity);
		inventory.setQuantity(quantityAfter);
		inventoryRepository.save(inventory);
		inventoryTransactionRepository.save(new InventoryTransaction(
				inventory.getProduct(),
				quantityBefore,
				quantityAfter,
				InventoryTransactionType.STOCK_RELEASED,
				"ORDER",
				orderId,
				reason));
	}

	@Transactional(readOnly = true)
	public List<InventoryResponse> getAllInventory() {
		return inventoryRepository.findAll()
				.stream()
				.map(this::toResponse)
				.toList();
	}

	private InventoryResponse toResponse(Inventory inventory) {
		return new InventoryResponse(
				inventory.getId(),
				inventory.getProduct().getId(),
				inventory.getQuantity(),
				inventory.getCreatedAt(),
				inventory.getUpdatedAt());
	}

	private InventoryTransactionResponse toTransactionResponse(InventoryTransaction transaction) {
		return new InventoryTransactionResponse(
				transaction.getId(),
				transaction.getProduct().getId(),
				transaction.getQuantityBefore(),
				transaction.getQuantityAfter(),
				transaction.getQuantityChanged(),
				transaction.getTransactionType(),
				transaction.getReferenceType(),
				transaction.getReferenceId(),
				transaction.getReason(),
				transaction.getCreatedAt());
	}

	private void validateReservationQuantity(int quantity) {
		if (quantity <= 0) {
			throw new IllegalArgumentException("Reservation quantity must be greater than zero.");
		}
	}
}
