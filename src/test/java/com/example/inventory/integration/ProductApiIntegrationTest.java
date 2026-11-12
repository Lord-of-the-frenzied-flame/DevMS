package com.example.inventory.integration;

import com.example.inventory.TestData;
import com.example.inventory.entity.Category;
import com.example.inventory.entity.Product;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderItemRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import com.example.inventory.service.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full-stack tests for products, categories, customers, image upload and error handling. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private FileStorageService fileStorageService;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;

    private Long walletsId;
    private Long beltsId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM customer_favorite_products");
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        customerRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        Category wallets = categoryRepository.save(new Category("Wallets", null));
        Category belts = categoryRepository.save(new Category("Belts", null));
        walletsId = wallets.getId();
        beltsId = belts.getId();
        productRepository.save(new Product("Classic Bifold Wallet", null, new BigDecimal("45.00"), 30, wallets));
        productRepository.save(new Product("Minimalist Card Holder", null, new BigDecimal("25.00"), 0, wallets));
        productRepository.save(new Product("Brown Dress Belt", null, new BigDecimal("39.90"), 4, belts));
        productRepository.save(new Product("Black Casual Belt", null, new BigDecimal("35.00"), 15, belts));
    }

    // ------------------------------------------------------------ product CRUD

    @Test
    void productCrud_fullCycle() throws Exception {
        String body = mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Leather Tote Bag","description":"Large tote",
                                 "price":120.00,"stockQuantity":8,"categoryId":%d}""".formatted(walletsId)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/products/")))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();

        mockMvc.perform(get("/api/products/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Leather Tote Bag"));

        mockMvc.perform(put("/api/products/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Leather Tote Bag XL","price":135.50,"stockQuantity":6,"categoryId":%d}"""
                                .formatted(beltsId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Leather Tote Bag XL"))
                .andExpect(jsonPath("$.price").value(135.50))
                .andExpect(jsonPath("$.categoryName").value("Belts"));

        mockMvc.perform(delete("/api/products/" + id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/products/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void createProduct_invalid_returns400() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"price\":-5,\"stockQuantity\":-1,\"categoryId\":%d}".formatted(walletsId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    // ------------------------------------------------------------ search, pagination, sorting

    @Test
    void listProducts_paginatedAndSortedByPriceDesc() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("page", "0").param("size", "2")
                        .param("sortBy", "price").param("direction", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Classic Bifold Wallet"))
                .andExpect(jsonPath("$.content[1].name").value("Brown Dress Belt"))
                .andExpect(jsonPath("$.pageNumber").value(0))
                .andExpect(jsonPath("$.pageSize").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/products")
                        .param("page", "1").param("size", "2")
                        .param("sortBy", "price").param("direction", "desc"))
                .andExpect(jsonPath("$.content[0].name").value("Black Casual Belt"))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void listProducts_unsupportedSortField_returns400() throws Exception {
        mockMvc.perform(get("/api/products").param("sortBy", "version"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unsupported sortBy value 'version'")));
    }

    @Test
    void listProducts_byCategory() throws Exception {
        mockMvc.perform(get("/api/products").param("categoryId", String.valueOf(beltsId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void searchProducts_combinesFilters() throws Exception {
        mockMvc.perform(get("/api/products/search")
                        .param("minPrice", "30").param("maxPrice", "50")
                        .param("categoryId", String.valueOf(beltsId))
                        .param("sortBy", "price").param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Black Casual Belt"));

        mockMvc.perform(get("/api/products/search").param("name", "WALLET"))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/products/search").param("categoryId", String.valueOf(walletsId)).param("inStock", "true"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Classic Bifold Wallet"));

        mockMvc.perform(get("/api/products/search").param("minPrice", "60").param("maxPrice", "10"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void lowStockAndStockAdjustment() throws Exception {
        mockMvc.perform(get("/api/products/low-stock").param("threshold", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        Long beltId = productRepository.findByNameContainingIgnoreCase("Brown",
                org.springframework.data.domain.Pageable.unpaged()).getContent().get(0).getId();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/products/" + beltId + "/stock")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"adjustment\": 6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(10));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/products/" + beltId + "/stock")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"adjustment\": -11}"))
                .andExpect(status().isConflict());
    }

    // ------------------------------------------------------------ image upload

    @Test
    void uploadImage_savesFileOnDisk_storesPath_andCanBeDownloaded() throws Exception {
        Long id = anyProductId();
        MockMultipartFile file = new MockMultipartFile("file", "wallet.png", "image/png", TestData.pngBytes());

        String body = mockMvc.perform(multipart("/api/products/" + id + "/image").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(id))
                .andExpect(jsonPath("$.imagePath").value(startsWith("products/")))
                .andExpect(jsonPath("$.imageUrl").value("/api/products/" + id + "/image"))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        String imagePath = json.get("imagePath").asText();

        // physically on disk
        Path onDisk = fileStorageService.getRootLocation().resolve(imagePath);
        assertThat(Files.exists(onDisk)).isTrue();
        // stored in the database
        assertThat(productRepository.findById(id).orElseThrow().getImagePath()).isEqualTo(imagePath);
        // retrievable through the API
        mockMvc.perform(get("/api/products/" + id + "/image"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(TestData.pngBytes()));
        // product JSON shows the image
        mockMvc.perform(get("/api/products/" + id))
                .andExpect(jsonPath("$.imagePath").value(imagePath));

        // uploading a new image replaces the old file
        mockMvc.perform(multipart("/api/products/" + id + "/image")
                        .file(new MockMultipartFile("file", "new.jpg", "image/jpeg", TestData.jpegBytes())))
                .andExpect(status().isCreated());
        assertThat(Files.exists(onDisk)).isFalse();
    }

    @Test
    void uploadImage_invalidFileType_returns400_andKeepsProductUnchanged() throws Exception {
        Long id = anyProductId();

        mockMvc.perform(multipart("/api/products/" + id + "/image")
                        .file(new MockMultipartFile("file", "doc.pdf", "application/pdf", "%PDF-1.4".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Unsupported file type '.pdf'")));

        mockMvc.perform(multipart("/api/products/" + id + "/image")
                        .file(new MockMultipartFile("file", "fake.png", "image/png", "<script>".getBytes())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("not a valid PNG image")));

        assertThat(productRepository.findById(id).orElseThrow().getImagePath()).isNull();
    }

    @Test
    void uploadImage_unknownProduct_returns404() throws Exception {
        mockMvc.perform(multipart("/api/products/999999/image")
                        .file(new MockMultipartFile("file", "wallet.png", "image/png", TestData.pngBytes())))
                .andExpect(status().isNotFound());
    }

    @Test
    void getImage_whenProductHasNoImage_returns404() throws Exception {
        mockMvc.perform(get("/api/products/" + anyProductId() + "/image"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("has no image")));
    }

    // ------------------------------------------------------------ categories & customers

    @Test
    void category_duplicateName_returns409_andDeleteWithProducts_returns409() throws Exception {
        mockMvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"wallets\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Category name cannot be blank"));
        mockMvc.perform(delete("/api/categories/" + walletsId))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/categories/" + walletsId + "/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void customer_crud_validation_andUniqueEmail() throws Exception {
        String body = mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Giorgi","lastName":"Kapanadze","email":"Giorgi@Example.com","phone":"+995555000111"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("giorgi@example.com"))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();

        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Other","lastName":"Person","email":"giorgi@example.com"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("already exists")));

        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Bad","lastName":"Email","email":"not-an-email"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));

        mockMvc.perform(put("/api/customers/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Giorgi","lastName":"K.","email":"giorgi@example.com"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("K."));

        mockMvc.perform(get("/api/customers").param("sortBy", "lastName"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete("/api/customers/" + id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/customers/" + id)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------ misc error handling

    @Test
    void unknownEndpoint_returnsJson404() throws Exception {
        mockMvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void wrongHttpMethod_returns405() throws Exception {
        mockMvc.perform(put("/api/products"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void swaggerDocsAreAvailable() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Inventory & Order Management API"))
                .andExpect(jsonPath("$.paths['/api/products/{id}/image'].post").exists());
    }

    private Long anyProductId() {
        return productRepository.findAll().get(0).getId();
    }
}
