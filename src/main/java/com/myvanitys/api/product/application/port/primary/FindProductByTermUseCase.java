package com.myvanitys.api.product.application.port.primary;

import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;

public interface FindProductByTermUseCase {

  /**
   * Lists a page of products whose name or brand matches the term.
   *
   * @param term the search term
   * @param page zero-based page index
   * @param size maximum number of products per page
   * @return a page of matching products
   */
  Page<Product> query(String term, int page, int size);

}
