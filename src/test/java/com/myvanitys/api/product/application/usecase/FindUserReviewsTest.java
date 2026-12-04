package com.myvanitys.api.product.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.application.query.FindUserReviewsQuery;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FindUserReviewsTest {

  @Mock
  private ReviewRepository reviewRepository;

  @InjectMocks
  private FindUserReviews target;

  @Test
  void query_whenCalled_thenReturnsRepositoryPageForAuthenticatedUser() {
    // Given
    EntityId userId = new EntityId(UUID.randomUUID());
    ReviewWithProduct review = new ReviewWithProduct(
        EntityId.newId(), 5, "Great", Instant.parse("2025-01-01T00:00:00Z"),
        EntityId.newId(), "Product", "Brand", null);
    Page<ReviewWithProduct> expected = new Page<>(List.of(review), 0, 20, 1, 1);
    FindUserReviewsQuery query = new FindUserReviewsQuery(userId, 0, 20);

    when(reviewRepository.findPageByUserId(userId, 0, 20)).thenReturn(expected);

    // When
    Page<ReviewWithProduct> result = target.query(query);

    // Then
    assertThat(result).isEqualTo(expected);
    verify(reviewRepository).findPageByUserId(userId, 0, 20);
  }
}
