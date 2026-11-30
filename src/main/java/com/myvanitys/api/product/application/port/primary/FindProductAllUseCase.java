package com.myvanitys.api.product.application.port.primary;

import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;

public interface FindProductAllUseCase {

  /**
   * Retrieves a page of available products.
   *
   * @param page zero-based page index
   * @param size maximum number of products per page
   * @return a page of products
   */
  Page<Product> query(int page, int size);
}