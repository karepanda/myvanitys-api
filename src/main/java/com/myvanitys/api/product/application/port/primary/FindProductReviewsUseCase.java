package com.myvanitys.api.product.application.port.primary;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Review;

public interface FindProductReviewsUseCase {

  /**
   * Retrieves a page of reviews for a product.
   *
   * @param productId the product ID
   * @param page zero-based page index
   * @param size maximum number of reviews per page
   * @return a page of reviews for the product
   */
  Page<Review> query(EntityId productId, int page, int size);
}
