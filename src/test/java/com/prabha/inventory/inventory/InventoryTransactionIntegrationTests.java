package com.prabha.inventory.inventory;

import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.entity.InventoryTransaction;
import com.prabha.inventory.inventory.entity.InventoryTransactionType;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.inventory.repository.InventoryTransactionRepository;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class InventoryTransactionIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Autowired
	private InventoryTransactionRepository inventoryTransactionRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private List<String> testSkus;

	@BeforeEach
	void initializeTestSkus() {
		testSkus = new ArrayList<>();
	}

	@AfterEach
	void deleteTestInventoryTransactionsBeforeProducts() {
		for (String sku : testSkus) {
			List<Long> productIds = jdbcTemplate.query(
					"SELECT id FROM products WHERE sku = ?",
					(resultSet, rowNumber) -> resultSet.getLong(1),
					sku);

			for (Long productId : productIds) {
				jdbcTemplate.update("DELETE FROM inventory_transactions WHERE product_id = ?", productId);
				jdbcTemplate.update("DELETE FROM inventory WHERE product_id = ?", productId);
				jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
			}
		}
	}

	@Test
	void creatingInventoryWithPositiveQuantityRecordsInitialStock() throws Exception {
		Product product = saveProduct();

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(12)))
				.andExpect(status().isCreated());

		List<InventoryTransaction> transactions = historyFor(product.getId());
		assertEquals(1, transactions.size());

		InventoryTransaction transaction = transactions.get(0);
		assertEquals(product.getId(), transaction.getProduct().getId());
		assertEquals(InventoryTransactionType.STOCK_ADDED, transaction.getTransactionType());
		assertEquals(0, transaction.getQuantityBefore());
		assertEquals(12, transaction.getQuantityAfter());
		assertEquals(12, transaction.getQuantityChanged());
		assertEquals("INITIAL_STOCK", transaction.getReason());
		assertNull(transaction.getReferenceType());
		assertNull(transaction.getReferenceId());
	}

	@Test
	void creatingInventoryWithZeroQuantityDoesNotRecordAnAuditTransaction() throws Exception {
		Product product = saveProduct();

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(0)))
				.andExpect(status().isCreated());

		assertEquals(0, historyFor(product.getId()).size());
	}

	@Test
	void existingProductWithoutHistoryReturnsAnEmptyList() throws Exception {
		Product product = saveProduct();

		mockMvc.perform(get("/api/inventory/{productId}/transactions", product.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void nonexistentProductReturnsNotFoundForHistory() throws Exception {
		mockMvc.perform(get("/api/inventory/{productId}/transactions", 999999L))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void historyApiMapsAllAuditFieldsAndNullableReferences() throws Exception {
		Product product = saveProduct();

		mockMvc.perform(post("/api/inventory/{productId}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(12)))
				.andExpect(status().isCreated());

		InventoryTransaction transaction = historyFor(product.getId()).get(0);
		mockMvc.perform(get("/api/inventory/{productId}/transactions", product.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].id").value(transaction.getId()))
				.andExpect(jsonPath("$[0].productId").value(product.getId()))
				.andExpect(jsonPath("$[0].quantityBefore").value(0))
				.andExpect(jsonPath("$[0].quantityAfter").value(12))
				.andExpect(jsonPath("$[0].quantityChanged").value(12))
				.andExpect(jsonPath("$[0].transactionType").value("STOCK_ADDED"))
				.andExpect(jsonPath("$[0].referenceType").value(nullValue()))
				.andExpect(jsonPath("$[0].referenceId").value(nullValue()))
				.andExpect(jsonPath("$[0].reason").value("INITIAL_STOCK"))
				.andExpect(jsonPath("$[0].createdAt").value(transaction.getCreatedAt().toString()));
	}

	@Test
	void increasingStockRecordsPositiveStockUpdatedTransaction() throws Exception {
		Product product = saveProduct();
		saveInventory(product, 5);

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(9)))
				.andExpect(status().isOk());

		List<InventoryTransaction> transactions = historyFor(product.getId());
		assertEquals(1, transactions.size());
		assertTransaction(transactions.get(0), product.getId(), 5, 9, 4);
	}

	@Test
	void decreasingStockRecordsNegativeStockUpdatedTransaction() throws Exception {
		Product product = saveProduct();
		saveInventory(product, 9);

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(4)))
				.andExpect(status().isOk());

		List<InventoryTransaction> transactions = historyFor(product.getId());
		assertEquals(1, transactions.size());
		assertTransaction(transactions.get(0), product.getId(), 9, 4, -5);
	}

	@Test
	void updatingStockToExistingQuantityDoesNotAddAnAuditTransaction() throws Exception {
		Product product = saveProduct();
		saveInventory(product, 7);

		mockMvc.perform(put("/api/inventory/{productId}/stock", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(7)))
				.andExpect(status().isOk());

		assertEquals(0, historyFor(product.getId()).size());
	}

	@Test
	void historyBelongsToItsProductAndUsesNewestTimestampThenDescendingId() throws Exception {
		Product firstProduct = saveProduct();
		Product secondProduct = saveProduct();
		mockMvc.perform(post("/api/inventory/{productId}", firstProduct.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(10)))
				.andExpect(status().isCreated());
		Long initialTransactionId = historyFor(firstProduct.getId()).get(0).getId();
		mockMvc.perform(put("/api/inventory/{productId}/stock", firstProduct.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(11)))
				.andExpect(status().isOk());
		Long middleTransactionId = historyFor(firstProduct.getId()).stream()
				.filter(transaction -> transaction.getQuantityAfter() == 11)
				.findFirst()
				.orElseThrow()
				.getId();
		mockMvc.perform(put("/api/inventory/{productId}/stock", firstProduct.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(12)))
				.andExpect(status().isOk());
		Long newestTransactionId = historyFor(firstProduct.getId()).stream()
				.filter(transaction -> transaction.getQuantityAfter() == 12)
				.findFirst()
				.orElseThrow()
				.getId();
		mockMvc.perform(post("/api/inventory/{productId}", secondProduct.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(quantityRequest(20)))
				.andExpect(status().isCreated());

		Instant olderTimestamp = Instant.parse("2020-01-01T00:00:00Z");
		Instant newestTimestamp = Instant.parse("2021-01-01T00:00:00Z");
		jdbcTemplate.update(
				"UPDATE inventory_transactions SET created_at = ? WHERE id = ?",
				Timestamp.from(olderTimestamp),
				initialTransactionId);
		jdbcTemplate.update(
				"UPDATE inventory_transactions SET created_at = ? WHERE id IN (?, ?)",
				Timestamp.from(newestTimestamp),
				middleTransactionId,
				newestTransactionId);

		List<InventoryTransaction> firstProductHistory = historyFor(firstProduct.getId());
		assertEquals(3, firstProductHistory.size());
		assertEquals(
				List.of(newestTransactionId, middleTransactionId, initialTransactionId),
				firstProductHistory.stream().map(InventoryTransaction::getId).toList());
		assertEquals(
				List.of(firstProduct.getId(), firstProduct.getId(), firstProduct.getId()),
				firstProductHistory.stream().map(transaction -> transaction.getProduct().getId()).toList());
		assertEquals(1, historyFor(secondProduct.getId()).size());

		mockMvc.perform(get("/api/inventory/{productId}/transactions", firstProduct.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].id").value(newestTransactionId))
				.andExpect(jsonPath("$[1].id").value(middleTransactionId))
				.andExpect(jsonPath("$[2].id").value(initialTransactionId));
		mockMvc.perform(get("/api/inventory/{productId}/transactions", secondProduct.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
	}

	private void assertTransaction(
			InventoryTransaction transaction,
			Long productId,
			int quantityBefore,
			int quantityAfter,
			int quantityChanged) {
		assertEquals(productId, transaction.getProduct().getId());
		assertEquals(InventoryTransactionType.STOCK_UPDATED, transaction.getTransactionType());
		assertEquals(quantityBefore, transaction.getQuantityBefore());
		assertEquals(quantityAfter, transaction.getQuantityAfter());
		assertEquals(quantityChanged, transaction.getQuantityChanged());
		assertEquals("MANUAL_ADJUSTMENT", transaction.getReason());
		assertNull(transaction.getReferenceType());
		assertNull(transaction.getReferenceId());
	}

	private List<InventoryTransaction> historyFor(Long productId) {
		return inventoryTransactionRepository.findAllByProduct_IdOrderByCreatedAtDescIdDesc(productId);
	}

	private Product saveProduct() {
		String sku = "SKU-TX-" + UUID.randomUUID();
		testSkus.add(sku);

		Product product = new Product();
		product.setSku(sku);
		product.setName("Inventory transaction test product");
		product.setPrice(new BigDecimal("10.00"));
		product.setActive(true);
		return productRepository.saveAndFlush(product);
	}

	private Inventory saveInventory(Product product, int quantity) {
		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(quantity);
		return inventoryRepository.saveAndFlush(inventory);
	}

	private String quantityRequest(int quantity) {
		return "{\"quantity\":" + quantity + "}";
	}
}
