package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.product.application.port.primary.FindUserReviewsUseCase;
import com.myvanitys.api.product.application.query.FindUserReviewsQuery;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindUserReviews implements FindUserReviewsUseCase {

  private final ReviewRepository reviewRepository;

  @Override
  @Transactional(readOnly = true)
  public Page<ReviewWithProduct> query(FindUserReviewsQuery query) {
    return reviewRepository.findPageByUserId(query.userId(), query.page(), query.size());
  }
}
