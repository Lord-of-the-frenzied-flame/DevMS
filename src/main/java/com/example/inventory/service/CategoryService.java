package com.example.inventory.service;

import com.example.inventory.dto.request.CategoryRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.CategoryResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.entity.Category;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CategoryRepository;
import com.example.inventory.repository.ProductRepository;
import com.example.inventory.util.PageableFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
public class CategoryService {

    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "name");

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> getCategories(PageParams pageParams) {
        return PageResponse.from(
                categoryRepository.findAll(PageableFactory.create(pageParams, SORTABLE_FIELDS)),
                CategoryResponse::from);
    }

    @Transactional(readOnly = true)
    public CategoryResponse getCategory(Long id) {
        return CategoryResponse.from(findCategory(id));
    }

    /** All products of one category (uses the derived query findByCategoryId). */
    @Transactional(readOnly = true)
    public List<ProductResponse> getProductsOfCategory(Long id) {
        findCategory(id);
        return productRepository.findByCategoryId(id).stream().map(ProductResponse::from).toList();
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new BusinessException("Category with name '" + name + "' already exists");
        }
        return CategoryResponse.from(categoryRepository.save(new Category(name, request.description())));
    }

    @Transactional
    public CategoryResponse updateCategory(Long id, CategoryRequest request) {
        Category category = findCategory(id);
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new BusinessException("Category with name '" + name + "' already exists");
        }
        category.setName(name);
        category.setDescription(request.description());
        return CategoryResponse.from(category);
    }

    /** A category can only be deleted when no product uses it. */
    @Transactional
    public void deleteCategory(Long id) {
        Category category = findCategory(id);
        if (productRepository.existsByCategoryId(id)) {
            throw new BusinessException("Category " + id + " cannot be deleted because it still has products");
        }
        categoryRepository.delete(category);
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }
}
