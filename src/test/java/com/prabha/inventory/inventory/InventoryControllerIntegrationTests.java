package com.prabha.inventory.inventory;

import com.prabha.inventory.inventory.dto.InventoryQuantityRequest;
import com.prabha.inventory.inventory.controller.InventoryExceptionHandler;
import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.inventory.service.InventoryService;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

import static org.hamcrest.Matchers.greaterThan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Transactional
class InventoryControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private InventoryExceptionHandler inventoryExceptionHandler;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@BeforeEach
	void clearInventoryAndProducts() {
		jdbcTemplate.update("DELETE FROM inventory_transactions");
		inventoryRepository.deleteAll();
		productRepository.deleteAll();
	}

	@Test
	void createsInventoryForAnExistingProduct() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(12)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.productId").value(product.getId()))
				.andExpect(jsonPath("$.quantity").value(12))
				.andExpect(jsonPath("$.createdAt").isNotEmpty())
				.andExpect(jsonPath("$.updatedAt").isNotEmpty());
	}

	@Test
	void rejectsInventoryCreationForANonexistentProduct() throws Exception {
		mockMvc.perform(post("/api/inventory/{productId}", 999L)
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(12)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void rejectsDuplicateInventoryForAProduct() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		String request = quantityRequest(12);
		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(request))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void mapsProductIdUniqueConstraintFailuresToConflict() {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		inventoryRepository.saveAndFlush(newInventory(product, 12));
		DataIntegrityViolationException exception = assertThrows(DataIntegrityViolationException.class,
				() -> inventoryRepository.saveAndFlush(newInventory(product, 20)));

		var response = inventoryExceptionHandler.handleDataIntegrityViolation(exception);

		assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
		assertEquals("Inventory already exists for this product.", response.getBody().getMessage());
		assertFalse(response.getBody().getMessage().contains("SQL"));
	}

	@Test
	void doesNotMapUnrelatedDataIntegrityFailuresToConflict() {
		ConstraintViolationException databaseCause = new ConstraintViolationException(
				"SQL details that must not be exposed", new SQLException("SQL details"), "fk_inventory_product");
		DataIntegrityViolationException exception = new DataIntegrityViolationException(
				"SQL details that must not be exposed", databaseCause);

		var response = inventoryExceptionHandler.handleDataIntegrityViolation(exception);

		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
		assertEquals("A database integrity error occurred.", response.getBody().getMessage());
		assertFalse(response.getBody().getMessage().contains("SQL"));
	}

	@Test
	void retrievesInventoryForAProduct() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		saveInventory(product, 12);

		mockMvc.perform(get("/api/inventory/{productId}", product.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.productId").value(product.getId()))
				.andExpect(jsonPath("$.quantity").value(12));
	}

	@Test
	void returnsNotFoundWhenInventoryDoesNotExist() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));

		mockMvc.perform(get("/api/inventory/{productId}", product.getId()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void updatesStockForExistingInventory() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		saveInventory(product, 12);

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(20)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.productId").value(product.getId()))
				.andExpect(jsonPath("$.quantity").value(20))
				.andExpect(jsonPath("$.updatedAt").isNotEmpty());
	}

	@Test
	void stockUpdatePreservesCreatedAtAndRefreshesUpdatedAt() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		Inventory inventory = inventoryRepository.saveAndFlush(newInventory(product, 12));
		entityManager.refresh(inventory);
		Instant createdAt = inventory.getCreatedAt();
		Instant staleUpdatedAt = Instant.parse("2000-01-01T00:00:00Z");
		jdbcTemplate.update("UPDATE inventory SET updated_at = ? WHERE id = ?",
				Timestamp.from(staleUpdatedAt), inventory.getId());
		entityManager.clear();

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(20)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.createdAt").value(createdAt.toString()))
				.andExpect(jsonPath("$.updatedAt").value(greaterThan(staleUpdatedAt.toString())));
	}

	@Test
	void rejectsNegativeInitialQuantity() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(-1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.quantity").exists());
	}

	@Test
	void rejectsNegativeUpdatedQuantity() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		saveInventory(product, 12);

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(-1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.quantity").exists());
	}

	@Test
	void entityRejectsInvalidQuantityWithoutChangingQuantityOrTimestamp() {
		Inventory inventory = new Inventory();
		inventory.setQuantity(12);
		Instant updatedAt = inventory.getUpdatedAt();

		assertThrows(IllegalArgumentException.class, () -> inventory.setQuantity(-1));
		assertEquals(12, inventory.getQuantity());
		assertEquals(updatedAt, inventory.getUpdatedAt());

		assertThrows(IllegalArgumentException.class, () -> inventory.setQuantity(null));
		assertEquals(12, inventory.getQuantity());
		assertEquals(updatedAt, inventory.getUpdatedAt());
	}

	@Test
	void serviceDoesNotCreateInventoryForInvalidQuantity() {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		InventoryQuantityRequest request = new InventoryQuantityRequest();
		request.setQuantity(-1);

		assertThrows(IllegalArgumentException.class,
				() -> inventoryService.createInventory(product.getId(), request));
		assertFalse(inventoryRepository.existsByProduct_Id(product.getId()));
	}

	@Test
	void serviceDoesNotUpdateInventoryForInvalidQuantity() {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		Inventory inventory = inventoryRepository.saveAndFlush(newInventory(product, 12));
		Instant updatedAt = inventory.getUpdatedAt();
		InventoryQuantityRequest request = new InventoryQuantityRequest();
		request.setQuantity(-1);

		assertThrows(IllegalArgumentException.class,
				() -> inventoryService.updateStock(product.getId(), request));
		assertEquals(12, inventory.getQuantity());
		assertEquals(updatedAt, inventory.getUpdatedAt());
	}

	@Test
	void retrievesAllInventoryRecords() throws Exception {
		Product firstProduct = productRepository.save(newProduct("SKU-101", "Desk Lamp"));
		Product secondProduct = productRepository.save(newProduct("SKU-102", "Office Chair"));
		saveInventory(firstProduct, 12);
		saveInventory(secondProduct, 7);

		mockMvc.perform(get("/api/inventory"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(2));
	}

	private String quantityRequest(int quantity) {
		return "{\"quantity\":" + quantity + "}";
	}

	private Product newProduct(String sku, String name) {
		Product product = new Product();
		product.setSku(sku);
		product.setName(name);
		product.setPrice(new BigDecimal("10.00"));
		return product;
	}

	private Inventory saveInventory(Product product, int quantity) {
		return inventoryRepository.save(newInventory(product, quantity));
	}

	private Inventory newInventory(Product product, int quantity) {
		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(quantity);
		return inventory;
	}
}
