package com.prabha.inventory.order;

import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.entity.InventoryTransaction;
import com.prabha.inventory.inventory.entity.InventoryTransactionType;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.inventory.repository.InventoryTransactionRepository;
import com.prabha.inventory.order.dto.CreateOrderItemRequest;
import com.prabha.inventory.order.dto.CreateOrderRequest;
import com.prabha.inventory.order.dto.OrderResponse;
import com.prabha.inventory.order.entity.OrderStatus;
import com.prabha.inventory.order.repository.OrderRepository;
import com.prabha.inventory.payment.repository.PaymentRepository;
import com.prabha.inventory.order.service.InsufficientStockException;
import com.prabha.inventory.order.service.OrderService;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class OrderControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Autowired
	private InventoryTransactionRepository inventoryTransactionRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private OrderService orderService;

	@BeforeEach
	void clearOrdersInventoryAndProducts() {
		paymentRepository.deleteAll();
		orderRepository.deleteAll();
		jdbcTemplate.update("DELETE FROM inventory_transactions");
		inventoryRepository.deleteAll();
		productRepository.deleteAll();
	}

	@Test
	void createsPendingOrderSnapshotsPricesAndReservesAllItems() throws Exception {
		Product lamp = saveProduct("SKU-201", "10.00", true);
		Product chair = saveProduct("SKU-202", "4.00", true);
		saveInventory(lamp, 5);
		saveInventory(chair, 4);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(lamp.getId(), 2, chair.getId(), 3)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.totalAmount").value(32.0))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].productId").value(lamp.getId()))
				.andExpect(jsonPath("$.items[0].unitPrice").value(10.0))
				.andExpect(jsonPath("$.items[0].lineTotal").value(20.0));

		assertEquals(3, inventoryRepository.findByProduct_Id(lamp.getId()).orElseThrow().getQuantity());
		assertEquals(1, inventoryRepository.findByProduct_Id(chair.getId()).orElseThrow().getQuantity());
		assertEquals(1, orderRepository.count());
		Long orderId = orderRepository.findAll().get(0).getId();
		assertReservationAudit(lamp.getId(), orderId, 5, 3);
		assertReservationAudit(chair.getId(), orderId, 4, 1);
	}

	@Test
	void preservesPriceSnapshotWhenProductPriceChanges() {
		Product product = saveProduct("SKU-203", "10.00", true);
		saveInventory(product, 3);

		OrderResponse createdOrder = orderService.createOrder(orderRequest(orderItem(product.getId(), 2)));
		product.setPrice(new BigDecimal("15.00"));
		productRepository.save(product);

		OrderResponse retrievedOrder = orderService.getOrder(createdOrder.getId());

		assertEquals(new BigDecimal("20.00"), retrievedOrder.getTotalAmount());
		assertEquals(new BigDecimal("10.00"), retrievedOrder.getItems().get(0).getUnitPrice());
		assertEquals(new BigDecimal("20.00"), retrievedOrder.getItems().get(0).getLineTotal());
	}

	@Test
	void rejectsOrderWhenProductDoesNotExist() throws Exception {
		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(999L, 1)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void rejectsOrderWhenInventoryDoesNotExist() throws Exception {
		Product product = saveProduct("SKU-204", "10.00", true);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(product.getId(), 1)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());

		assertEquals(0, orderRepository.count());
	}

	@Test
	void rejectsInactiveProductAndDuplicateProductIds() throws Exception {
		Product inactiveProduct = saveProduct("SKU-205", "10.00", false);
		saveInventory(inactiveProduct, 5);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(inactiveProduct.getId(), 1)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").exists());

		Product activeProduct = saveProduct("SKU-206", "10.00", true);
		saveInventory(activeProduct, 5);
		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(activeProduct.getId(), 1, activeProduct.getId(), 1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").exists());

		assertEquals(5, inventoryRepository.findByProduct_Id(inactiveProduct.getId()).orElseThrow().getQuantity());
		assertEquals(5, inventoryRepository.findByProduct_Id(activeProduct.getId()).orElseThrow().getQuantity());
		assertEquals(0, orderRepository.count());
	}

	@Test
	void rejectsInsufficientStockWithoutChangingInventory() throws Exception {
		Product product = saveProduct("SKU-207", "10.00", true);
		saveInventory(product, 1);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(product.getId(), 2)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").exists());

		assertEquals(1, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(0, orderRepository.count());
		assertEquals(0, historyFor(product.getId()).size());
	}

	@Test
	void rollsBackEarlierReservationsWhenAnyItemHasInsufficientStock() throws Exception {
		Product first = saveProduct("SKU-208", "10.00", true);
		Product second = saveProduct("SKU-209", "5.00", true);
		saveInventory(first, 5);
		saveInventory(second, 1);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(first.getId(), 2, second.getId(), 2)))
				.andExpect(status().isConflict());

		assertEquals(5, inventoryRepository.findByProduct_Id(first.getId()).orElseThrow().getQuantity());
		assertEquals(1, inventoryRepository.findByProduct_Id(second.getId()).orElseThrow().getQuantity());
		assertEquals(0, orderRepository.count());
		assertEquals(0, historyFor(first.getId()).size());
		assertEquals(0, historyFor(second.getId()).size());
	}

	@Test
	void cancellationRestoresStockOnlyOnce() throws Exception {
		Product product = saveProduct("SKU-210", "10.00", true);
		Product secondProduct = saveProduct("SKU-215", "5.00", true);
		saveInventory(product, 7);
		saveInventory(secondProduct, 5);
		OrderResponse order = orderService.createOrder(orderRequest(
				orderItem(product.getId(), 4),
				orderItem(secondProduct.getId(), 2)));
		assertEquals(3, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(3, inventoryRepository.findByProduct_Id(secondProduct.getId()).orElseThrow().getQuantity());

		mockMvc.perform(post("/api/orders/{id}/cancel", order.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"));
		assertEquals(7, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(5, inventoryRepository.findByProduct_Id(secondProduct.getId()).orElseThrow().getQuantity());
		assertReleaseAudit(product.getId(), order.getId(), 3, 7, "ORDER_CANCELLED");
		assertReleaseAudit(secondProduct.getId(), order.getId(), 3, 5, "ORDER_CANCELLED");

		mockMvc.perform(post("/api/orders/{id}/cancel", order.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"));
		assertEquals(7, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(5, inventoryRepository.findByProduct_Id(secondProduct.getId()).orElseThrow().getQuantity());
		assertEquals(1, releaseAuditsFor(product.getId()).size());
		assertEquals(1, releaseAuditsFor(secondProduct.getId()).size());
	}

	@Test
	void directOrderConfirmationEndpointIsNoLongerAvailable() throws Exception {
		Product product = saveProduct("SKU-211", "10.00", true);
		saveInventory(product, 5);
		OrderResponse order = orderService.createOrder(orderRequest(orderItem(product.getId(), 2)));

		mockMvc.perform(post("/api/orders/{id}/confirm", order.getId()))
				.andExpect(status().isNotFound());

		assertEquals(OrderStatus.PENDING, orderService.getOrder(order.getId()).getStatus());
		assertEquals(3, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
	}

	@Test
	void rejectsCancellationOfConfirmedOrderWithoutRestoringStock() throws Exception {
		Product product = saveProduct("SKU-214", "10.00", true);
		saveInventory(product, 5);
		OrderResponse order = orderService.createOrder(orderRequest(orderItem(product.getId(), 2)));
		orderService.confirmOrderAfterSuccessfulPayment(order.getId());

		mockMvc.perform(post("/api/orders/{id}/cancel", order.getId()))
				.andExpect(status().isConflict());

		assertEquals(OrderStatus.CONFIRMED, orderService.getOrder(order.getId()).getStatus());
		assertEquals(3, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(0, releaseAuditsFor(product.getId()).size());
	}

	@Test
	void rejectsInvalidOrderQuantities() throws Exception {
		Product product = saveProduct("SKU-212", "10.00", true);
		saveInventory(product, 5);

		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(orderJson(product.getId(), 0)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors").isNotEmpty());
	}

	@Test
	void concurrentOrdersCannotReserveTheLastUnit() throws Exception {
		Product product = saveProduct("SKU-213", "10.00", true);
		saveInventory(product, 1);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<Boolean> first = executor.submit(() -> attemptOrderAtStartGate(product.getId(), ready, start));
			Future<Boolean> second = executor.submit(() -> attemptOrderAtStartGate(product.getId(), ready, start));

			assertTrue(ready.await(10, TimeUnit.SECONDS), "Both order attempts should be ready");
			start.countDown();

			int successfulOrders = (first.get(20, TimeUnit.SECONDS) ? 1 : 0)
					+ (second.get(20, TimeUnit.SECONDS) ? 1 : 0);
			assertEquals(1, successfulOrders);
		} finally {
			start.countDown();
			executor.shutdownNow();
			assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "Order attempts should finish");
		}

		assertEquals(0, inventoryRepository.findByProduct_Id(product.getId()).orElseThrow().getQuantity());
		assertEquals(1, orderRepository.count());
		assertReservationAudit(product.getId(), orderRepository.findAll().get(0).getId(), 1, 0);
	}

	private void assertReservationAudit(Long productId, Long orderId, int quantityBefore, int quantityAfter) {
		List<InventoryTransaction> transactions = historyFor(productId);
		assertEquals(1, transactions.size());

		InventoryTransaction transaction = transactions.get(0);
		assertEquals(InventoryTransactionType.STOCK_RESERVED, transaction.getTransactionType());
		assertEquals(quantityBefore, transaction.getQuantityBefore());
		assertEquals(quantityAfter, transaction.getQuantityAfter());
		assertEquals(quantityAfter - quantityBefore, transaction.getQuantityChanged());
		assertEquals("ORDER", transaction.getReferenceType());
		assertEquals(orderId, transaction.getReferenceId());
		assertEquals("ORDER_PLACED", transaction.getReason());
	}

	private List<InventoryTransaction> historyFor(Long productId) {
		return inventoryTransactionRepository.findAllByProduct_IdOrderByCreatedAtDescIdDesc(productId);
	}

	private void assertReleaseAudit(
			Long productId,
			Long orderId,
			int quantityBefore,
			int quantityAfter,
			String reason) {
		List<InventoryTransaction> releaseAudits = releaseAuditsFor(productId);
		assertEquals(1, releaseAudits.size());

		InventoryTransaction transaction = releaseAudits.get(0);
		assertEquals(InventoryTransactionType.STOCK_RELEASED, transaction.getTransactionType());
		assertEquals(quantityBefore, transaction.getQuantityBefore());
		assertEquals(quantityAfter, transaction.getQuantityAfter());
		assertEquals(quantityAfter - quantityBefore, transaction.getQuantityChanged());
		assertEquals("ORDER", transaction.getReferenceType());
		assertEquals(orderId, transaction.getReferenceId());
		assertEquals(reason, transaction.getReason());
	}

	private List<InventoryTransaction> releaseAuditsFor(Long productId) {
		return historyFor(productId).stream()
				.filter(transaction -> transaction.getTransactionType() == InventoryTransactionType.STOCK_RELEASED)
				.toList();
	}

	private boolean attemptOrderAtStartGate(
			Long productId,
			CountDownLatch ready,
			CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Concurrent order start was not released");
		}

		try {
			orderService.createOrder(orderRequest(orderItem(productId, 1)));
			return true;
		} catch (InsufficientStockException exception) {
			return false;
		}
	}

	private Product saveProduct(String sku, String price, boolean active) {
		Product product = new Product();
		product.setSku(sku);
		product.setName("Test product " + sku);
		product.setPrice(new BigDecimal(price));
		product.setActive(active);
		return productRepository.saveAndFlush(product);
	}

	private void saveInventory(Product product, int quantity) {
		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(quantity);
		inventoryRepository.saveAndFlush(inventory);
	}

	private CreateOrderRequest orderRequest(CreateOrderItemRequest... items) {
		CreateOrderRequest request = new CreateOrderRequest();
		request.setItems(List.of(items));
		return request;
	}

	private CreateOrderItemRequest orderItem(Long productId, int quantity) {
		CreateOrderItemRequest item = new CreateOrderItemRequest();
		item.setProductId(productId);
		item.setQuantity(quantity);
		return item;
	}

	private String orderJson(long productId, int quantity) {
		return """
				{"items":[{"productId":%d,"quantity":%d}]}
				""".formatted(productId, quantity);
	}

	private String orderJson(long firstProductId, int firstQuantity, long secondProductId, int secondQuantity) {
		return """
				{"items":[{"productId":%d,"quantity":%d},{"productId":%d,"quantity":%d}]}
				""".formatted(firstProductId, firstQuantity, secondProductId, secondQuantity);
	}
}
