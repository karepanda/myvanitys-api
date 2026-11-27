package com.myvanitys.api.product.application.port.primary;

import com.myvanitys.api.product.application.query.FindProductUserQuery;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;

public interface FindProductUserUseCase {

  /**
   * Lists a page of products associated with a specific user.
   *
   * @param query object containing the user and paging parameters
   * @return a page of products associated with the user
   */
  Page<Product> query(FindProductUserQuery query);

}
