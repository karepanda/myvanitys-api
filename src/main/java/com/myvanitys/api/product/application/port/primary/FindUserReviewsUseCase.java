package com.myvanitys.api.product.application.port.primary;

import com.myvanitys.api.product.application.query.FindUserReviewsQuery;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;

public interface FindUserReviewsUseCase {

  /**
   * Lists a page of reviews written by the authenticated user.
   *
   * @param query object containing the user and paging parameters
   * @return a page of the user's reviews with product data
   */
  Page<ReviewWithProduct> query(FindUserReviewsQuery query);
}
