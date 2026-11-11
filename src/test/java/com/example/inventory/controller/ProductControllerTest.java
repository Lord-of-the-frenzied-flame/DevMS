package com.example.inventory.controller;

import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.request.ProductRequest;
import com.example.inventory.dto.response.ImageUploadResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.exception.BadRequestException;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web-layer tests: request mapping, validation and JSON error format. The service is mocked. */
@WebMvcTest(ProductController.class)
@ActiveProfiles("test")
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ProductService productService;

    private static final ProductResponse WALLET = new ProductResponse(1L, "Classic Bifold Wallet", "desc",
            new BigDecimal("45.00"), 30, null, null, 1L, "Wallets");

    @Test
    void createProduct_validBody_returns201WithLocation() throws Exception {
        when(productService.createProduct(any(ProductRequest.class))).thenReturn(WALLET);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Classic Bifold Wallet","description":"desc",
                                 "price":45.00,"stockQuantity":30,"categoryId":1}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/products/1"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.categoryName").value("Wallets"));
    }

    @Test
    void createProduct_invalidBody_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  ","price":0,"stockQuantity":-1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.path").value("/api/products"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("name")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("price")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("stockQuantity")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("categoryId")))
                .andExpect(jsonPath("$.fieldErrors[*].message", hasItem("Price must be greater than zero")))
                .andExpect(jsonPath("$.fieldErrors[*].message", hasItem("Stock quantity cannot be negative")));

        verify(productService, never()).createProduct(any());
    }

    @Test
    void createProduct_malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Wallet\", \"price\": \"abc\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Malformed JSON")));
    }

    @Test
    void getProduct_found_returns200() throws Exception {
        when(productService.getProduct(1L)).thenReturn(WALLET);

        mockMvc.perform(get("/api/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Classic Bifold Wallet"))
                .andExpect(jsonPath("$.price").value(45.00));
    }

    @Test
    void getProduct_missing_returns404Json() throws Exception {
        when(productService.getProduct(99L)).thenThrow(new ResourceNotFoundException("Product", 99L));

        mockMvc.perform(get("/api/products/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Product not found with id 99"));
    }

    @Test
    void getProduct_nonNumericId_returns400() throws Exception {
        mockMvc.perform(get("/api/products/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("'id'")));
    }

    @Test
    void updateProduct_returns200() throws Exception {
        when(productService.updateProduct(eq(1L), any(ProductRequest.class))).thenReturn(WALLET);

        mockMvc.perform(put("/api/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Classic Bifold Wallet","price":45.00,"stockQuantity":30,"categoryId":1}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void deleteProduct_returns204() throws Exception {
        mockMvc.perform(delete("/api/products/1"))
                .andExpect(status().isNoContent());
        verify(productService).deleteProduct(1L);
    }

    @Test
    void deleteProduct_inUse_returns409() throws Exception {
        doThrow(new BusinessException("Product 1 cannot be deleted because it is part of existing orders"))
                .when(productService).deleteProduct(1L);

        mockMvc.perform(delete("/api/products/1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void getProducts_paginationParamsAreBoundAndPageMetadataReturned() throws Exception {
        when(productService.getProducts(any(PageParams.class), isNull(), isNull()))
                .thenReturn(new PageResponse<>(List.of(WALLET), 0, 10, 1, 1, true));

        mockMvc.perform(get("/api/products").param("page", "0").param("size", "10")
                        .param("sortBy", "price").param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Classic Bifold Wallet"))
                .andExpect(jsonPath("$.pageNumber").value(0))
                .andExpect(jsonPath("$.pageSize").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void getProducts_invalidPagination_returns400() throws Exception {
        mockMvc.perform(get("/api/products").param("page", "-1").param("size", "500").param("direction", "up"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("page")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("size")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("direction")));
    }

    @Test
    void searchProducts_passesQueryParameters() throws Exception {
        when(productService.searchProducts(eq("wallet"), eq(1L), eq(new BigDecimal("10")), eq(new BigDecimal("50")),
                eq(true), any(PageParams.class)))
                .thenReturn(new PageResponse<>(List.of(WALLET), 0, 10, 1, 1, true));

        mockMvc.perform(get("/api/products/search")
                        .param("name", "wallet").param("categoryId", "1")
                        .param("minPrice", "10").param("maxPrice", "50").param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1));
    }

    @Test
    void uploadImage_multipart_returns201() throws Exception {
        when(productService.uploadImage(eq(1L), any()))
                .thenReturn(new ImageUploadResponse(1L, "products/abc.png", "/api/products/1/image", "image/png", 16));

        mockMvc.perform(multipart("/api/products/1/image")
                        .file(new MockMultipartFile("file", "wallet.png", "image/png", new byte[16])))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imagePath").value("products/abc.png"))
                .andExpect(jsonPath("$.imageUrl").value("/api/products/1/image"));
    }

    @Test
    void uploadImage_unsupportedType_returns400() throws Exception {
        when(productService.uploadImage(eq(1L), any()))
                .thenThrow(new BadRequestException("Unsupported file type '.gif'. Allowed types: jpg, jpeg, png"));

        mockMvc.perform(multipart("/api/products/1/image")
                        .file(new MockMultipartFile("file", "anim.gif", "image/gif", new byte[4])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Unsupported file type")));
    }

    @Test
    void uploadImage_missingFilePart_returns400() throws Exception {
        mockMvc.perform(multipart("/api/products/1/image"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("file")));
    }
}
