package com.myvanitys.api.product.domain.model;

import java.util.List;

/**
 * A page of results for a paginated read, carrying the metadata needed to render a pagination envelope.
 *
 * @param <T> the type of the items in the page
 */
public record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

  public Page {
    content = content == null ? List.of() : List.copyOf(content);
    if (page < 0) {
      throw new IllegalArgumentException("page must not be negative");
    }
    if (size < 1) {
      throw new IllegalArgumentException("size must be at least 1");
    }
    if (totalElements < 0) {
      throw new IllegalArgumentException("totalElements must not be negative");
    }
    if (totalPages < 0) {
      throw new IllegalArgumentException("totalPages must not be negative");
    }
  }
}
