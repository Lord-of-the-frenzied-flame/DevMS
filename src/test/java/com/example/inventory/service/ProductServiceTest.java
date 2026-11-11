package com.example.inventory.service;

import com.example.inventory.TestData;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.request.ProductRequest;
import com.example.inventory.dto.request.StockAdjustmentRequest;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.entity.Category;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BadRequestException;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.OrderItemRepository;
import com.example.inventory.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private FileStorageService fileStorageService;

    @InjectMocks
    private ProductService productService;

    private Category wallets;

    @BeforeEach
    void setUp() {
        wallets = TestData.category(1L, "Wallets");
    }

    @Test
    void createProduct_savesProductAndReturnsDto() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(wallets));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.createProduct(
                new ProductRequest("  Bifold Wallet ", "desc", new BigDecimal("45.00"), 10, 1L));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Bifold Wallet");
        assertThat(response.price()).isEqualByComparingTo("45.00");
        assertThat(response.categoryName()).isEqualTo("Wallets");
        assertThat(response.stockQuantity()).isEqualTo(10);
    }

    @Test
    void createProduct_withUnknownCategory_throwsNotFound() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.createProduct(
                new ProductRequest("Wallet", null, BigDecimal.TEN, 1, 99L)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Category not found with id 99");
        verify(productRepository, never()).save(any());
    }

    @Test
    void getProduct_returnsProductWhenFound() {
        when(productRepository.findById(5L))
                .thenReturn(Optional.of(TestData.product(5L, "Belt", "39.90", 3, wallets)));

        ProductResponse response = productService.getProduct(5L);

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.name()).isEqualTo("Belt");
    }

    @Test
    void getProduct_whenMissing_throwsNotFound() {
        when(productRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProduct(404L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found with id 404");
    }

    @Test
    void updateProduct_changesAllFieldsIncludingCategory() {
        Category belts = TestData.category(2L, "Belts");
        Product product = TestData.product(5L, "Old name", "10.00", 1, wallets);
        when(productRepository.findById(5L)).thenReturn(Optional.of(product));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(belts));

        ProductResponse response = productService.updateProduct(5L,
                new ProductRequest("New name", "new desc", new BigDecimal("12.50"), 7, 2L));

        assertThat(response.name()).isEqualTo("New name");
        assertThat(response.price()).isEqualByComparingTo("12.50");
        assertThat(response.stockQuantity()).isEqualTo(7);
        assertThat(response.categoryId()).isEqualTo(2L);
        assertThat(product.getCategory()).isSameAs(belts);
    }

    @Test
    void deleteProduct_deletesWhenNotUsedInOrders() {
        Product product = TestData.product(5L, "Belt", "39.90", 3, wallets);
        product.setImagePath("products/x.png");
        when(productRepository.findById(5L)).thenReturn(Optional.of(product));
        when(orderItemRepository.existsByProductId(5L)).thenReturn(false);

        productService.deleteProduct(5L);

        verify(productRepository).delete(product);
        verify(fileStorageService).cleanUpAfterTransaction("products/x.png", null);
    }

    @Test
    void deleteProduct_usedInOrders_throwsConflict() {
        when(productRepository.findById(5L))
                .thenReturn(Optional.of(TestData.product(5L, "Belt", "39.90", 3, wallets)));
        when(orderItemRepository.existsByProductId(5L)).thenReturn(true);

        assertThatThrownBy(() -> productService.deleteProduct(5L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("part of existing orders");
        verify(productRepository, never()).delete(any());
    }

    @Test
    void searchProducts_passesFiltersAndPageableToRepository() {
        Product p = TestData.product(1L, "Bifold Wallet", "45.00", 2, wallets);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(productRepository.search(eq(new BigDecimal("20")), eq(new BigDecimal("50")), eq(1L),
                eq("%wallet%"), eq(1), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p), PageRequest.of(0, 5), 1));

        PageResponse<ProductResponse> result = productService.searchProducts("Wallet", 1L,
                new BigDecimal("20"), new BigDecimal("50"), true, new PageParams(0, 5, "price", "desc"));

        assertThat(result.content()).extracting(ProductResponse::name).containsExactly("Bifold Wallet");
        assertThat(result.totalElements()).isEqualTo(1);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).search(any(), any(), any(), any(), any(), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().getOrderFor("price").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void searchProducts_minGreaterThanMax_throwsBadRequest() {
        assertThatThrownBy(() -> productService.searchProducts(null, null,
                new BigDecimal("100"), new BigDecimal("10"), false, new PageParams()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("minPrice cannot be greater than maxPrice");
    }

    @Test
    void getProducts_unsupportedSortField_throwsBadRequest() {
        assertThatThrownBy(() -> productService.getProducts(new PageParams(0, 10, "password", "asc"), null, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported sortBy value 'password'");
    }

    @Test
    void adjustStock_cannotGoBelowZero() {
        Product product = TestData.product(5L, "Belt", "39.90", 2, wallets);
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(product));

        assertThatThrownBy(() -> productService.adjustStock(5L, new StockAdjustmentRequest(-3)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Insufficient stock");
        assertThat(product.getStockQuantity()).isEqualTo(2);
    }

    @Test
    void adjustStock_addsStock() {
        Product product = TestData.product(5L, "Belt", "39.90", 2, wallets);
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(product));

        ProductResponse response = productService.adjustStock(5L, new StockAdjustmentRequest(8));

        assertThat(response.stockQuantity()).isEqualTo(10);
    }
}
