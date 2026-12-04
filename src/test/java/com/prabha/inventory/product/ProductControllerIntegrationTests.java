package com.prabha.inventory.product;

import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.order.repository.OrderRepository;
import com.prabha.inventory.payment.repository.PaymentRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class ProductControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void clearProducts() {
		paymentRepository.deleteAll();
		orderRepository.deleteAll();
		jdbcTemplate.update("DELETE FROM inventory_transactions");
		inventoryRepository.deleteAll();
		productRepository.deleteAll();
	}

	@Test
	void createsProduct() throws Exception {
		mockMvc.perform(post("/api/products")
						.contentType(MediaType.APPLICATION_JSON)
						.content(productRequest("SKU-101", "Desk Lamp", "24.99")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.sku").value("SKU-101"))
				.andExpect(jsonPath("$.active").value(true));
	}

	@Test
	void rejectsDuplicateSku() throws Exception {
		String request = productRequest("SKU-101", "Desk Lamp", "24.99");
		mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(request))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(request))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void rejectsInvalidProductPrice() throws Exception {
		mockMvc.perform(post("/api/products")
						.contentType(MediaType.APPLICATION_JSON)
						.content(productRequest("SKU-101", "Desk Lamp", "0.00")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors.price").exists());
	}

	@Test
	void retrievesAllProducts() throws Exception {
		productRepository.save(newProduct("SKU-101", "Desk Lamp", "24.99"));
		productRepository.save(newProduct("SKU-102", "Office Chair", "129.50"));

		mockMvc.perform(get("/api/products"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	void retrievesAnExistingProduct() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp", "24.99"));

		mockMvc.perform(get("/api/products/{id}", product.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(product.getId()))
				.andExpect(jsonPath("$.name").value("Desk Lamp"));
	}

	@Test
	void returnsNotFoundForMissingProduct() throws Exception {
		mockMvc.perform(get("/api/products/{id}", 999L))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").exists());
	}

	@Test
	void updatesAnExistingProduct() throws Exception {
		Product product = productRepository.save(newProduct("SKU-101", "Desk Lamp", "24.99"));

		mockMvc.perform(put("/api/products/{id}", product.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(productRequest("SKU-101", "Updated Lamp", "29.99")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Updated Lamp"))
				.andExpect(jsonPath("$.price").value(29.99));
	}

	@Test
	void rejectsAnUpdateThatDuplicatesAnotherProductsSku() throws Exception {
		productRepository.save(newProduct("SKU-101", "Desk Lamp", "24.99"));
		Product second = productRepository.save(newProduct("SKU-102", "Office Chair", "129.50"));

		mockMvc.perform(put("/api/products/{id}", second.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(productRequest("SKU-101", "Office Chair", "129.50")))
				.andExpect(status().isConflict());
	}

	private String productRequest(String sku, String name, String price) {
		return """
				{"sku":"%s","name":"%s","description":"Product description","price":%s}
				""".formatted(sku, name, price);
	}

	private Product newProduct(String sku, String name, String price) {
		Product product = new Product();
		product.setSku(sku);
		product.setName(name);
		product.setDescription("Product description");
		product.setPrice(new BigDecimal(price));
		return product;
	}
}
