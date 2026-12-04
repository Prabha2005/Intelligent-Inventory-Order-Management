package com.prabha.inventory.order;

import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("mysql-test")
class MySqlOrderConcurrencyIT {

	private static final long LATCH_TIMEOUT_SECONDS = 10;
	private static final long FUTURE_TIMEOUT_SECONDS = 25;

	@LocalServerPort
	private int port;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Test
	void onlyOneConcurrentOrderCanReserveTheLastInventoryUnit() throws Exception {
		String sku = "MYSQL-CONCURRENCY-" + UUID.randomUUID();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		Set<Long> existingOrderIds = Set.of();
		boolean cleanupSafe = false;
		boolean responsesReceived = false;

		try {
			verifyMySqlConnection();
			existingOrderIds = findOrderIds();
			cleanupSafe = true;

			Product product = createProductWithOneInventoryUnit(sku);
			Long productId = product.getId();

			Future<HttpResponse<String>> first = executor.submit(
					() -> submitOrderWhenReleased(productId, ready, start));
			Future<HttpResponse<String>> second = executor.submit(
					() -> submitOrderWhenReleased(productId, ready, start));

			assertTrue(ready.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS),
					"Both HTTP requests should reach the start gate");
			start.countDown();

			List<HttpResponse<String>> responses = List.of(
					first.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
					second.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
			responsesReceived = true;

			assertEquals(1, responses.stream().filter(response -> response.statusCode() == 201).count(),
					"Exactly one order request should succeed");
			assertEquals(1, responses.stream().filter(response -> response.statusCode() == 409).count(),
					"Exactly one order request should fail with a stock conflict");
			assertTrue(responses.stream()
							.filter(response -> response.statusCode() == 409)
							.allMatch(response -> response.body()
									.contains("Insufficient stock for product ID " + productId)),
					"The rejected request should report insufficient stock");

			Set<Long> newOrderIds = findOrderIds();
			newOrderIds.removeAll(existingOrderIds);
			// This global comparison assumes an isolated test database with no unrelated concurrent writers.
			assertEquals(1, newOrderIds.size(),
					"Exactly one new Order should be persisted by the concurrent requests");

			Integer finalQuantity = jdbcTemplate.queryForObject(
					"SELECT quantity FROM inventory WHERE product_id = ?", Integer.class, productId);
			assertEquals(0, finalQuantity, "The single unit should be reserved exactly once");
			assertEquals(1L, countOrdersForSku(sku),
					"Only the successful request's order should be committed for the test product");
			assertEquals(1L, countOrderItemsForSku(sku),
					"The committed order should contain exactly one item for the test product");
		} finally {
			start.countDown();
			executor.shutdownNow();
			boolean terminated;
			try {
				terminated = executor.awaitTermination(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(
						"Could not confirm MySQL concurrency workers terminated; preserving test records for SKU "
								+ sku,
						exception);
			}
			if (!terminated) {
				throw new IllegalStateException(
						"MySQL concurrency workers did not terminate within "
								+ FUTURE_TIMEOUT_SECONDS
								+ " seconds; preserving test records for SKU "
								+ sku);
			}
			if (!responsesReceived) {
				throw new IllegalStateException(
						"Both MySQL concurrency HTTP responses were not received successfully; "
								+ "preserving test records for SKU "
								+ sku);
			}
			if (!cleanupSafe) {
				throw new IllegalStateException(
						"Could not establish a safe cleanup baseline; preserving test records for SKU "
								+ sku);
			}
			cleanupTestData(sku, existingOrderIds);
		}
	}

	private void verifyMySqlConnection() throws SQLException {
		String configuredUrl = requireEnvironmentVariable("MYSQL_TEST_URL");
		requireEnvironmentVariable("MYSQL_TEST_USERNAME");
		requireEnvironmentVariable("MYSQL_TEST_PASSWORD");
		String expectedDatabase = databaseNameFromUrl(configuredUrl);

		try (Connection connection = dataSource.getConnection()) {
			DatabaseMetaData metadata = connection.getMetaData();
			assertEquals("MySQL", metadata.getDatabaseProductName(),
					"The mysql-test profile must connect to MySQL");
			assertTrue(metadata.getURL().startsWith("jdbc:mysql://"),
					"The JDBC connection URL must identify MySQL");
			try (Statement statement = connection.createStatement();
					var resultSet = statement.executeQuery("SELECT DATABASE()")) {
				assertTrue(resultSet.next(), "MySQL should report the selected database");
				assertEquals(expectedDatabase, resultSet.getString(1),
						"The selected database must match MYSQL_TEST_URL");
			}
		}
	}

	private String requireEnvironmentVariable(String name) {
		String value = System.getenv(name);
		assertNotNull(value, name + " must be set");
		assertTrue(!value.isBlank(), name + " must not be blank");
		return value;
	}

	private String databaseNameFromUrl(String jdbcUrl) {
		String prefix = "jdbc:mysql://";
		assertTrue(jdbcUrl.startsWith(prefix), "MYSQL_TEST_URL must be a MySQL JDBC URL");
		int databasePathStart = jdbcUrl.indexOf('/', prefix.length());
		assertTrue(databasePathStart >= 0 && databasePathStart < jdbcUrl.length() - 1,
				"MYSQL_TEST_URL must include a database name");

		String databaseAndOptions = jdbcUrl.substring(databasePathStart + 1);
		int optionsStart = databaseAndOptions.indexOf('?');
		if (optionsStart >= 0) {
			databaseAndOptions = databaseAndOptions.substring(0, optionsStart);
		}
		int propertiesStart = databaseAndOptions.indexOf(';');
		if (propertiesStart >= 0) {
			databaseAndOptions = databaseAndOptions.substring(0, propertiesStart);
		}
		assertTrue(!databaseAndOptions.isBlank(), "MYSQL_TEST_URL must include a database name");
		return databaseAndOptions;
	}

	private Product createProductWithOneInventoryUnit(String sku) {
		Product product = new Product();
		product.setSku(sku);
		product.setName("MySQL concurrency test product");
		product.setPrice(new BigDecimal("1.00"));
		product.setActive(true);
		product = productRepository.saveAndFlush(product);

		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(1);
		inventoryRepository.saveAndFlush(inventory);
		return product;
	}

	private HttpResponse<String> submitOrderWhenReleased(
			Long productId,
			CountDownLatch ready,
			CountDownLatch start) throws InterruptedException, IOException {
		ready.countDown();
		if (!start.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Concurrent request start gate timed out");
		}

		HttpClient client = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(5))
				.build();
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + "/api/orders"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(
						"{\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}"))
				.build();

		try {
			return client.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw exception;
		}
	}

	private long countOrdersForSku(String sku) {
		Long count = jdbcTemplate.queryForObject(
				"""
				SELECT COUNT(DISTINCT customer_order.id)
				FROM customer_orders customer_order
				JOIN order_items order_item ON order_item.order_id = customer_order.id
				JOIN products product ON product.id = order_item.product_id
				WHERE product.sku = ?
				""",
				Long.class,
				sku);
		return count == null ? 0 : count;
	}

	private long countOrderItemsForSku(String sku) {
		Long count = jdbcTemplate.queryForObject(
				"""
				SELECT COUNT(*)
				FROM order_items order_item
				JOIN products product ON product.id = order_item.product_id
				WHERE product.sku = ?
				""",
				Long.class,
				sku);
		return count == null ? 0 : count;
	}

	private Set<Long> findOrderIds() {
		return new HashSet<>(jdbcTemplate.query(
				"SELECT id FROM customer_orders",
				(resultSet, rowNumber) -> resultSet.getLong(1)));
	}

	private void cleanupTestData(String sku, Set<Long> existingOrderIds) {
		List<Long> productIds = jdbcTemplate.query(
				"SELECT id FROM products WHERE sku = ?",
				(resultSet, rowNumber) -> resultSet.getLong(1),
				sku);

		List<Long> orderIds = new ArrayList<>();
		// Global new-order cleanup relies on the isolated-database assumption documented in the test.
		Set<Long> newOrderIds = findOrderIds();
		newOrderIds.removeAll(existingOrderIds);
		orderIds.addAll(newOrderIds);
		for (Long productId : productIds) {
			orderIds.addAll(jdbcTemplate.query(
					"SELECT DISTINCT order_id FROM order_items WHERE product_id = ?",
					(resultSet, rowNumber) -> resultSet.getLong(1),
					productId));
		}

		for (Long orderId : orderIds.stream()
				.filter(orderId -> !existingOrderIds.contains(orderId))
				.distinct()
				.toList()) {
			jdbcTemplate.update("DELETE FROM payments WHERE order_id = ?", orderId);
			jdbcTemplate.update("DELETE FROM order_items WHERE order_id = ?", orderId);
			jdbcTemplate.update("DELETE FROM customer_orders WHERE id = ?", orderId);
		}

		for (Long productId : productIds) {
			jdbcTemplate.update("DELETE FROM inventory WHERE product_id = ?", productId);
			jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
		}
	}
}
