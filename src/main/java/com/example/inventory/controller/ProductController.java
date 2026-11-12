package com.example.inventory.controller;

import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.request.ProductRequest;
import com.example.inventory.dto.request.StockAdjustmentRequest;
import com.example.inventory.dto.response.ImageUploadResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.PopularProductResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products", description = "Products, search, stock and images")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "List products (paginated). Optional filter by categoryId or name. "
            + "sortBy: id, name, price, stockQuantity")
    public PageResponse<ProductResponse> getProducts(
            @Valid @ParameterObject @ModelAttribute PageParams pageParams,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String name) {
        return productService.getProducts(pageParams, categoryId, name);
    }

    @GetMapping("/search")
    @Operation(summary = "Search products by name, category, price range and availability (all optional)")
    public PageResponse<ProductResponse> searchProducts(
            @Parameter(description = "Part of the product name, case-insensitive", example = "wallet")
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Long categoryId,
            @Parameter(example = "20") @RequestParam(required = false) BigDecimal minPrice,
            @Parameter(example = "100") @RequestParam(required = false) BigDecimal maxPrice,
            @Parameter(description = "Only products with stock > 0")
            @RequestParam(defaultValue = "false") boolean inStock,
            @Valid @ParameterObject @ModelAttribute PageParams pageParams) {
        return productService.searchProducts(name, categoryId, minPrice, maxPrice, inStock, pageParams);
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Products with stock at or below a threshold")
    public PageResponse<ProductResponse> getLowStockProducts(
            @RequestParam(defaultValue = "5") int threshold,
            @Valid @ParameterObject @ModelAttribute PageParams pageParams) {
        return productService.getLowStockProducts(threshold, pageParams);
    }

    @GetMapping("/popular")
    @Operation(summary = "Products ranked by how many customers have them as a favourite")
    public PageResponse<PopularProductResponse> getMostFavoritedProducts(
            @Valid @ParameterObject @ModelAttribute PageParams pageParams) {
        return productService.getMostFavoritedProducts(pageParams);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a product by id")
    public ProductResponse getProduct(@PathVariable Long id) {
        return productService.getProduct(id);
    }

    @PostMapping
    @Operation(summary = "Create a product")
    public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody ProductRequest request) {
        ProductResponse created = productService.createProduct(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a product")
    public ProductResponse updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.updateProduct(id, request);
    }

    @PatchMapping("/{id}/stock")
    @Operation(summary = "Add (positive) or remove (negative) stock. Stock never goes below 0")
    public ProductResponse adjustStock(@PathVariable Long id, @Valid @RequestBody StockAdjustmentRequest request) {
        return productService.adjustStock(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a product (not allowed if it is part of an order)")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a product image (JPG, JPEG or PNG, max 5 MB) as multipart/form-data field 'file'")
    public ResponseEntity<ImageUploadResponse> uploadImage(
            @PathVariable Long id,
            @Parameter(description = "Image file (jpg, jpeg, png)")
            @RequestParam("file") MultipartFile file) {
        ImageUploadResponse response = productService.uploadImage(id, file);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath().path(response.imageUrl()).build().toUri();
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/{id}/image")
    @Operation(summary = "Download / display the product image")
    public ResponseEntity<Resource> getImage(@PathVariable Long id) {
        ProductService.ProductImage image = productService.getImage(id);
        return ResponseEntity.ok()
                .contentType(image.mediaType())
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .body(image.resource());
    }
}
