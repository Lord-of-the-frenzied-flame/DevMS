package com.example.inventory.service;

import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.request.ProductRequest;
import com.example.inventory.dto.request.StockAdjustmentRequest;
import com.example.inventory.dto.response.ImageUploadResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.PopularProductResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BadRequestException;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.OrderItemRepository;
import com.example.inventory.repository.ProductRepository;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import com.example.inventory.util.PageableFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class ProductService {

    /** Fields clients may sort products by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "price", "stockQuantity");

    /** Upper bound used when the client gives no maximum price. */
    private static final BigDecimal NO_MAX_PRICE = new BigDecimal("9999999999.99");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final OrderItemRepository orderItemRepository;
    private final FileStorageService fileStorageService;

    public ProductService(ProductRepository productRepository,
                          CategoryRepository categoryRepository,
                          OrderItemRepository orderItemRepository,
                          FileStorageService fileStorageService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.orderItemRepository = orderItemRepository;
        this.fileStorageService = fileStorageService;
    }

    // ------------------------------------------------------------ reads

    /** Lists products, optionally filtered by category or by name (derived queries). */
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getProducts(PageParams pageParams, Long categoryId, String name) {
        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        Page<Product> page;
        if (categoryId != null) {
            ensureCategoryExists(categoryId);
            page = productRepository.findByCategoryId(categoryId, pageable);
        } else if (name != null && !name.isBlank()) {
            page = productRepository.findByNameContainingIgnoreCase(name.trim(), pageable);
        } else {
            page = productRepository.findAll(pageable);
        }
        return PageResponse.from(page, ProductResponse::from);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        return ProductResponse.from(findProduct(id));
    }

    /**
     * Combined search: name (partial, case-insensitive), category,
     * price range and "only in stock". All filters are optional.
     */
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> searchProducts(String name, Long categoryId,
                                                        BigDecimal minPrice, BigDecimal maxPrice,
                                                        boolean inStockOnly, PageParams pageParams) {
        BigDecimal min = minPrice == null ? BigDecimal.ZERO : minPrice;
        BigDecimal max = maxPrice == null ? NO_MAX_PRICE : maxPrice;
        if (min.signum() < 0 || max.signum() < 0) {
            throw new BadRequestException("minPrice and maxPrice cannot be negative");
        }
        if (min.compareTo(max) > 0) {
            throw new BadRequestException("minPrice cannot be greater than maxPrice");
        }
        if (categoryId != null) {
            ensureCategoryExists(categoryId);
        }
        String namePattern = (name == null || name.isBlank())
                ? "%"
                : "%" + escapeLike(name.trim().toLowerCase(Locale.ROOT)) + "%";
        int minStock = inStockOnly ? 1 : 0;

        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        Page<Product> page = productRepository.search(min, max, categoryId, namePattern, minStock, pageable);
        return PageResponse.from(page, ProductResponse::from);
    }

    /** Products whose stock is at or below the threshold (inventory alert). */
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getLowStockProducts(int threshold, PageParams pageParams) {
        if (threshold < 0) {
            throw new BadRequestException("threshold cannot be negative");
        }
        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        return PageResponse.from(productRepository.findByStockQuantityLessThanEqual(threshold, pageable),
                ProductResponse::from);
    }

    /** Products ranked by how many customers have them as a favourite (custom @Query). */
    @Transactional(readOnly = true)
    public PageResponse<PopularProductResponse> getMostFavoritedProducts(PageParams pageParams) {
        // ordering is fixed by the query itself (most favourites first), so no client sort here
        Pageable pageable = PageRequest.of(pageParams.getPage(), pageParams.getSize());
        return PageResponse.from(productRepository.findMostFavorited(pageable), row -> row);
    }

    // ------------------------------------------------------------ writes

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        Category category = findCategory(request.categoryId());
        Product product = new Product(
                request.name().trim(),
                request.description(),
                request.price(),
                request.stockQuantity(),
                category
        );
        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = findProduct(id);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setStockQuantity(request.stockQuantity());
        if (!product.getCategory().getId().equals(request.categoryId())) {
            product.setCategory(findCategory(request.categoryId()));
        }
        return ProductResponse.from(product);
    }

    /** Adds or removes stock (restock / write-off). Stock can never go below zero. */
    @Transactional
    public ProductResponse adjustStock(Long id, StockAdjustmentRequest request) {
        int adjustment = request.adjustment();
        if (adjustment == 0) {
            throw new BadRequestException("adjustment cannot be 0");
        }
        Product product = productRepository.findAllByIdForUpdate(Set.of(id)).stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
        if (adjustment > 0) {
            product.increaseStock(adjustment);
        } else {
            product.decreaseStock(-adjustment);
        }
        return ProductResponse.from(product);
    }

    /**
     * Deletes a product. Products that appear in orders are kept, because
     * old orders must still show what was bought.
     */
    @Transactional
    public void deleteProduct(Long id) {
        Product product = findProduct(id);
        if (orderItemRepository.existsByProductId(id)) {
            throw new BusinessException("Product " + id + " cannot be deleted because it is part of existing orders");
        }
        // remove the product from every customer's favourites (join-table rows) first
        for (Customer customer : List.copyOf(product.getFavoredBy())) {
            customer.removeFavoriteProduct(product);
        }
        String imagePath = product.getImagePath();
        productRepository.delete(product);
        // remove the image file only once the delete is committed
        fileStorageService.cleanUpAfterTransaction(imagePath, null);
    }

    // ------------------------------------------------------------ images

    /**
     * Saves the uploaded file to disk and stores its relative path on the
     * product. If the database update fails, the new file is removed again;
     * if it succeeds, the previous image file is removed.
     */
    @Transactional
    public ImageUploadResponse uploadImage(Long id, MultipartFile file) {
        Product product = findProduct(id);
        String oldImagePath = product.getImagePath();

        String newImagePath = fileStorageService.storeProductImage(file);
        fileStorageService.cleanUpAfterTransaction(oldImagePath, newImagePath);

        product.setImagePath(newImagePath);
        productRepository.save(product);

        return new ImageUploadResponse(
                product.getId(),
                newImagePath,
                "/api/products/" + product.getId() + "/image",
                fileStorageService.mediaTypeOf(newImagePath).toString(),
                file.getSize()
        );
    }

    /** Returns the image file of a product, for download/display. */
    @Transactional(readOnly = true)
    public ProductImage getImage(Long id) {
        Product product = findProduct(id);
        if (product.getImagePath() == null) {
            throw new ResourceNotFoundException("Product " + id + " has no image");
        }
        Resource resource = fileStorageService.load(product.getImagePath());
        return new ProductImage(resource, fileStorageService.mediaTypeOf(product.getImagePath()));
    }

    /** Image file plus its media type. */
    public record ProductImage(Resource resource, MediaType mediaType) {
    }

    // ------------------------------------------------------------ helpers

    private Product findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    private void ensureCategoryExists(Long id) {
        if (!categoryRepository.existsById(id)) {
            throw new ResourceNotFoundException("Category", id);
        }
    }

    /** Escapes LIKE wildcards so "50%" searches for the literal text "50%". */
    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
