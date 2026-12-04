package com.prabha.inventory.product.service;

import com.prabha.inventory.product.dto.ProductRequest;
import com.prabha.inventory.product.dto.ProductResponse;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductService {

	private final ProductRepository productRepository;

	public ProductService(ProductRepository productRepository) {
		this.productRepository = productRepository;
	}

	@Transactional
	public ProductResponse createProduct(ProductRequest request) {
		if (productRepository.existsBySku(request.getSku())) {
			throw new DuplicateSkuException(request.getSku());
		}

		Product product = new Product();
		updateProductFields(product, request);
		return toResponse(productRepository.save(product));
	}

	@Transactional(readOnly = true)
	public List<ProductResponse> getAllProducts() {
		return productRepository.findAll()
				.stream()
				.map(this::toResponse)
				.toList();
	}

	@Transactional(readOnly = true)
	public ProductResponse getProductById(Long id) {
		Product product = productRepository.findById(id)
				.orElseThrow(() -> new ProductNotFoundException(id));
		return toResponse(product);
	}

	@Transactional
	public ProductResponse updateProduct(Long id, ProductRequest request) {
		Product product = productRepository.findById(id)
				.orElseThrow(() -> new ProductNotFoundException(id));

		if (productRepository.existsBySkuAndIdNot(request.getSku(), id)) {
			throw new DuplicateSkuException(request.getSku());
		}

		updateProductFields(product, request);
		return toResponse(productRepository.save(product));
	}

	private void updateProductFields(Product product, ProductRequest request) {
		product.setSku(request.getSku());
		product.setName(request.getName());
		product.setDescription(request.getDescription());
		product.setPrice(request.getPrice());
		product.setActive(request.getActive());
	}

	private ProductResponse toResponse(Product product) {
		return new ProductResponse(
				product.getId(),
				product.getSku(),
				product.getName(),
				product.getDescription(),
				product.getPrice(),
				product.getActive());
	}
}
