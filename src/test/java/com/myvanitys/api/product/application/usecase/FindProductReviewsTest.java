package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.exception.ProductNotFoundException;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindProductReviewsTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ReviewRepository reviewRepository;

    @InjectMocks
    private FindProductReviews target;

    @Nested
    class Query {

        @Test
        void when_productExists_then_returnsPageOfReviews() {
            // Arrange
            EntityId productId = new EntityId(UUID.randomUUID());
            Page<Review> expected = new Page<>(List.of(), 0, 20, 0, 0);

            when(productRepository.existsById(productId)).thenReturn(true);
            when(reviewRepository.findPageByProductId(productId, 0, 20)).thenReturn(expected);

            // Act
            Page<Review> result = target.query(productId, 0, 20);

            // Assert
            assertThat(result).isEqualTo(expected);
            verify(reviewRepository).findPageByProductId(productId, 0, 20);
        }

        @Test
        void when_productDoesNotExist_then_throwsProductNotFoundException() {
            // Arrange
            EntityId productId = new EntityId(UUID.randomUUID());

            when(productRepository.existsById(productId)).thenReturn(false);

            // Act / Assert
            assertThatThrownBy(() -> target.query(productId, 0, 20))
                .isInstanceOf(ProductNotFoundException.class)
                .hasMessageContaining(productId.getValue().toString());

            verify(reviewRepository, never()).findPageByProductId(productId, 0, 20);
        }
    }
}
