package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.application.port.primary.FindProductReviewsUseCase;
import com.myvanitys.api.product.domain.exception.ProductNotFoundException;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindProductReviews implements FindProductReviewsUseCase {

  private final ProductRepository productRepository;

  private final ReviewRepository reviewRepository;

  @Override
  @Transactional(readOnly = true)
  public Page<Review> query(EntityId productId, int page, int size) {
    if (!productRepository.existsById(productId)) {
      throw new ProductNotFoundException("Product not found with ID: " + productId.getValue());
    }
    return reviewRepository.findPageByProductId(productId, page, size);
  }
}
