package com.example.inventory.util;

import com.example.inventory.dto.request.PageParams;
import com.example.inventory.exception.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Stateless helper (not a Spring bean, hence in util/ and not service/).
 * Turns validated {@link PageParams} into a Spring Data {@link Pageable}.
 * Only whitelisted sort fields are accepted, so users cannot sort by
 * internal or non-existent properties.
 */
public final class PageableFactory {

    private PageableFactory() {
    }

    public static Pageable create(PageParams params, Set<String> allowedSortFields) {
        String sortBy = params.getSortBy() == null || params.getSortBy().isBlank() ? "id" : params.getSortBy();
        if (!allowedSortFields.contains(sortBy)) {
            throw new BadRequestException("Unsupported sortBy value '" + sortBy
                    + "'. Allowed values: " + allowedSortFields.stream().sorted().toList());
        }
        Sort.Direction direction = "desc".equalsIgnoreCase(params.getDirection())
                ? Sort.Direction.DESC
                : Sort.Direction.ASC;
        // Secondary sort on id keeps page contents stable when values are equal.
        Sort sort = Sort.by(direction, sortBy);
        if (!"id".equals(sortBy)) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "id"));
        }
        return PageRequest.of(params.getPage(), params.getSize(), sort);
    }
}
