package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Pagination and sorting query parameters, bound with @ModelAttribute:
 * {@code ?page=0&size=10&sortBy=price&direction=asc}.
 * Which sortBy values are allowed is decided per resource in the service layer.
 */
@Schema(description = "Pagination and sorting parameters")
public class PageParams {

    public static final int MAX_PAGE_SIZE = 100;

    @Schema(description = "Page number, starting at 0", example = "0", defaultValue = "0")
    @Min(value = 0, message = "page must be 0 or greater")
    private int page = 0;

    @Schema(description = "Page size (1-100)", example = "10", defaultValue = "10")
    @Min(value = 1, message = "size must be at least 1")
    @Max(value = MAX_PAGE_SIZE, message = "size must be at most " + MAX_PAGE_SIZE)
    private int size = 10;

    @Schema(description = "Field to sort by", example = "id", defaultValue = "id")
    private String sortBy = "id";

    @Schema(description = "Sort direction", example = "asc", defaultValue = "asc", allowableValues = {"asc", "desc"})
    @Pattern(regexp = "(?i)asc|desc", message = "direction must be 'asc' or 'desc'")
    private String direction = "asc";

    public PageParams() {
    }

    public PageParams(int page, int size, String sortBy, String direction) {
        this.page = page;
        this.size = size;
        this.sortBy = sortBy;
        this.direction = direction;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }

    public String getSortBy() {
        return sortBy;
    }

    public void setSortBy(String sortBy) {
        this.sortBy = sortBy;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }
}
