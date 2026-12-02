package com.myvanitys.api.product.infrastructure.adapter.secondary;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.exception.DatabaseException;
import com.myvanitys.api.product.infrastructure.persistence.entity.ProductUserEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ReviewMapper;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaProductUserRepository;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaReviewRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewRepositoryAdapterTest {

  @Mock
  private JpaReviewRepository jpaReviewRepository;

  @Mock
  private JpaProductUserRepository jpaProductUserRepository;

  @Mock
  private ReviewMapper reviewMapper;

  @InjectMocks
  private ReviewRepositoryAdapter target;

  @Nested
  class Save {

    @Test
    void when_validReview_then_saveSuccessfully() {
      // Arrange
      final UUID productId = UUID.randomUUID();
      final UUID userId = UUID.randomUUID();
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(productId)
          .userId(userId)
          .build();

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");

      final Review review = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(5)
          .comment("Great product")
          .productUserId(productUserId)
          .build();

      // Configurar el mock para findById de productUserId
      when(jpaProductUserRepository.findById(productUserId))
          .thenReturn(Optional.of(productUserEntity));

      when(reviewMapper.toEntity(review)).thenReturn(reviewEntity);
      when(jpaReviewRepository.save(reviewEntity)).thenReturn(reviewEntity);
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);

      // Act
      final Review result = target.save(review);

      // Assert
      assertThat(result).isEqualTo(review);
      verify(jpaReviewRepository).save(reviewEntity);
    }

    @Test
    void when_savingReviewThrowsDataAccessException_then_throwDatabaseException() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");

      final Review review = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      when(jpaProductUserRepository.findById(productUserId))
          .thenThrow(new DataAccessException("Test exception") {
          });

      // Act & Assert
      assertThatThrownBy(() -> target.save(review))
          .isInstanceOf(DatabaseException.class)
          .hasMessageContaining("Error saving review");
    }

    @Test
    void when_productUserRelationNotFound_then_throwEntityNotFoundException() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");

      final Review review = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      when(jpaProductUserRepository.findById(productUserId))
          .thenReturn(Optional.empty());

      // Act & Assert
      assertThatThrownBy(() -> target.save(review))
          .isInstanceOf(EntityNotFoundException.class)
          .hasMessageContaining("ProductUser relation not found for review");
    }
  }

  @Nested
  class FindById {

    @Test
    void when_reviewExists_then_returnReview() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(4)
          .comment("Good product")
          .productUserId(productUserId)
          .build();

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(UUID.randomUUID())
          .userId(UUID.randomUUID())
          .build();

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");

      final Review expectedReview = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      when(jpaReviewRepository.findById(reviewId)).thenReturn(Optional.of(reviewEntity));
      when(jpaProductUserRepository.findById(productUserId)).thenReturn(Optional.of(productUserEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(expectedReview);

      // Act
      final Optional<Review> result = target.findById(new EntityId(reviewId));

      // Assert
      assertThat(result)
          .isPresent()
          .contains(expectedReview);
    }

    @Test
    void when_reviewDoesNotExist_then_returnEmptyOptional() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();

      when(jpaReviewRepository.findById(reviewId)).thenReturn(Optional.empty());

      // Act
      final Optional<Review> result = target.findById(new EntityId(reviewId));

      // Assert
      assertThat(result).isEmpty();
    }

    @Test
    void when_findByIdThrowsDataAccessException_then_throwDatabaseException() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();

      when(jpaReviewRepository.findById(reviewId))
          .thenThrow(new DataAccessException("Test exception") {
          });

      // Act & Assert
      assertThatThrownBy(() -> target.findById(new EntityId(reviewId)))
          .isInstanceOf(DatabaseException.class)
          .hasMessageContaining("Error finding review");
    }
  }

  @Nested
  class DeleteById {

    @Test
    void when_validId_then_deleteSuccessfully() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();

      // Act
      target.deleteById(new EntityId(reviewId));

      // Assert
      verify(jpaReviewRepository).deleteById(reviewId);
    }

    @Test
    void when_deleteThrowsDataAccessException_then_throwDatabaseException() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();

      doThrow(new DataAccessException("Test exception") {
      })
          .when(jpaReviewRepository).deleteById(reviewId);

      // Act & Assert
      assertThatThrownBy(() -> target.deleteById(new EntityId(reviewId)))
          .isInstanceOf(DatabaseException.class)
          .hasMessageContaining("Error deleting review");
    }
  }

  @Nested
  class FindByProductId {

    @Test
    void when_reviewsExist_then_returnReviewList() {
      // Arrange
      final UUID productId = UUID.randomUUID();
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(productId)
          .userId(UUID.randomUUID())
          .build();

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(4)
          .comment("Good product")
          .productUserId(productUserId)
          .build();

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");
      final Review review = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      // Configurar para encontrar productUserEntities
      when(jpaProductUserRepository.findByProductId(productId))
          .thenReturn(List.of(productUserEntity));

      // Configurar para encontrar reviews
      when(jpaReviewRepository.findByProductUserId(productUserId))
          .thenReturn(List.of(reviewEntity));

      // Configurar el mapper
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);

      // Act
      final List<Review> result = target.findByProductId(new EntityId(productId));

      // Assert
      assertThat(result).hasSize(1);
      assertThat(result.getFirst()).isEqualTo(review);
    }

    @Test
    void when_noReviewsExist_then_returnEmptyList() {
      // Arrange
      final UUID productId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(productId)
          .userId(UUID.randomUUID())
          .build();

      // Configurar para encontrar productUserEntities
      when(jpaProductUserRepository.findByProductId(productId))
          .thenReturn(List.of(productUserEntity));

      // Configurar para encontrar NO reviews
      when(jpaReviewRepository.findByProductUserId(productUserId))
          .thenReturn(List.of());

      // Act
      final List<Review> result = target.findByProductId(new EntityId(productId));

      // Assert
      assertThat(result).isEmpty();
    }
  }

  @Nested
  class FindPageByProductId {

    @Test
    void when_reviewsExist_then_returnReviewPage() {
      // Arrange
      final UUID productId = UUID.randomUUID();
      final UUID reviewId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(4)
          .comment("Good product")
          .productUserId(productUserId)
          .build();

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");
      final Review review = Review.createWithExistingId(new EntityId(reviewId), new EntityId(productUserId), reviewDetails);

      final PageImpl<ReviewEntity> entityPage = new PageImpl<>(List.of(reviewEntity), PageRequest.of(0, 20), 1);

      when(jpaReviewRepository.findPageByProductId(eq(productId), any(Pageable.class))).thenReturn(entityPage);
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);

      // Act
      final Page<Review> result = target.findPageByProductId(new EntityId(productId), 0, 20);

      // Assert
      assertThat(result.content()).hasSize(1);
      assertThat(result.content().getFirst()).isEqualTo(review);
      assertThat(result.totalElements()).isEqualTo(1L);
      assertThat(result.page()).isZero();
      assertThat(result.size()).isEqualTo(20);
      verify(jpaReviewRepository).findPageByProductId(eq(productId), any(Pageable.class));
    }

    @Test
    void when_noReviewsExist_then_returnEmptyPage() {
      // Arrange
      final UUID productId = UUID.randomUUID();

      final PageImpl<ReviewEntity> entityPage = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);

      when(jpaReviewRepository.findPageByProductId(eq(productId), any(Pageable.class))).thenReturn(entityPage);

      // Act
      final Page<Review> result = target.findPageByProductId(new EntityId(productId), 0, 20);

      // Assert
      assertThat(result.content()).isEmpty();
      assertThat(result.totalElements()).isZero();
    }

    @Test
    void when_offsetExceedsIntegerMax_then_returnEmptyPageWithTotals() {
      // Arrange
      final UUID productId = UUID.randomUUID();

      when(jpaReviewRepository.countByProductId(productId)).thenReturn(3L);

      // Act
      final Page<Review> result = target.findPageByProductId(new EntityId(productId), Integer.MAX_VALUE, 2);

      // Assert
      assertThat(result.content()).isEmpty();
      assertThat(result.totalElements()).isEqualTo(3L);
      assertThat(result.totalPages()).isEqualTo(2);
      verify(jpaReviewRepository).countByProductId(productId);
      verify(jpaReviewRepository, never()).findPageByProductId(any(), any());
    }
  }

  @Nested
  class FindByUserId {

    @Test
    void when_reviewsExist_then_returnReviewList() {
      // Arrange
      final UUID userId = UUID.randomUUID();
      final UUID productId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();
      final UUID reviewId = UUID.randomUUID();

      final EntityId productUserEntityId = new EntityId(productUserId);
      final EntityId reviewEntityId = new EntityId(reviewId);

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(productId)
          .userId(userId)
          .build();

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(3)
          .comment("Average product")
          .productUserId(productUserId)
          .build();

      final ReviewDetails reviewDetails = ReviewDetails.create(5, "Great product");
      final Review review = Review.createWithExistingId(reviewEntityId, productUserEntityId, reviewDetails);

      // Configurar para encontrar productUserEntities
      when(jpaProductUserRepository.findByUserId(userId))
          .thenReturn(List.of(productUserEntity));

      // Configurar para encontrar reviews
      when(jpaReviewRepository.findByProductUserId(productUserId))
          .thenReturn(List.of(reviewEntity));

      // Configurar el mapper
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);

      // Act
      final List<Review> result = target.findByUserId(new EntityId(userId));

      // Assert
      assertThat(result).hasSize(1);
      assertThat(result.getFirst()).isEqualTo(review);
    }

    @Test
    void when_noReviewsExist_then_returnEmptyList() {
      // Arrange
      final UUID userId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(UUID.randomUUID())
          .userId(userId)
          .build();

      // Configurar para encontrar productUserEntities
      when(jpaProductUserRepository.findByUserId(userId))
          .thenReturn(List.of(productUserEntity));

      // Configurar para encontrar NO reviews
      when(jpaReviewRepository.findByProductUserId(productUserId))
          .thenReturn(List.of());

      // Act
      final List<Review> result = target.findByUserId(new EntityId(userId));

      // Assert
      assertThat(result).isEmpty();
    }
  }

  @Nested
  class FindByProductUserId {

    private static final UUID PRODUCT_USER_ID = UUID.fromString("d460f72a-f459-4651-9af0-6909ebace34d");
    private static final UUID REVIEW_ID = UUID.fromString("1078a7a5-3005-4db4-b1c6-1ddc2c013374");

    @Test
    void when_reviewsExist_then_returnMappedReviews() {
      // Arrange
      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(REVIEW_ID)
          .rating(4)
          .comment("Good product")
          .productUserId(PRODUCT_USER_ID)
          .build();
      final Review review = Review.createWithExistingId(
          new EntityId(REVIEW_ID),
          new EntityId(PRODUCT_USER_ID),
          ReviewDetails.create(4, "Good product"));

      when(jpaReviewRepository.findByProductUserId(PRODUCT_USER_ID)).thenReturn(List.of(reviewEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);

      // Act
      final List<Review> result = target.findByProductUserId(new EntityId(PRODUCT_USER_ID));

      // Assert
      assertThat(result).containsExactly(review);
      verify(reviewMapper).toDomain(reviewEntity);
    }

    @Test
    void when_noReviewsExist_then_returnEmptyList() {
      // Arrange
      when(jpaReviewRepository.findByProductUserId(PRODUCT_USER_ID)).thenReturn(List.of());

      // Act
      final List<Review> result = target.findByProductUserId(new EntityId(PRODUCT_USER_ID));

      // Assert
      assertThat(result).isEmpty();
      verifyNoInteractions(reviewMapper);
    }

    @Test
    void when_queryFails_then_throwDatabaseException() {
      // Arrange
      when(jpaReviewRepository.findByProductUserId(PRODUCT_USER_ID))
          .thenThrow(new DataAccessException("Test exception") {
          });

      // Act & Assert
      assertThatThrownBy(() -> target.findByProductUserId(new EntityId(PRODUCT_USER_ID)))
          .isInstanceOf(DatabaseException.class)
          .hasMessage("Error finding reviews by product-user relation");

      verifyNoInteractions(reviewMapper);
    }
  }

  @Nested
  class ExistsByReviewIdAndUserId {

    @Test
    void when_reviewExistsForUser_then_returnTrue() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID userId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(3)
          .comment("Average product")
          .productUserId(productUserId)
          .build();

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(UUID.randomUUID())
          .userId(userId)
          .build();

      when(jpaReviewRepository.findById(reviewId)).thenReturn(Optional.of(reviewEntity));
      when(jpaProductUserRepository.findById(productUserId)).thenReturn(Optional.of(productUserEntity));

      // Act
      boolean result = target.existsByReviewIdAndUserId(new EntityId(reviewId), new EntityId(userId));

      // Assert
      assertThat(result).isTrue();
    }

    @Test
    void when_reviewDoesNotExist_then_returnFalse() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID userId = UUID.randomUUID();

      when(jpaReviewRepository.findById(reviewId)).thenReturn(Optional.empty());

      // Act
      boolean result = target.existsByReviewIdAndUserId(new EntityId(reviewId), new EntityId(userId));

      // Assert
      assertThat(result).isFalse();
    }

    @Test
    void when_productUserRelationDoesNotBelongToUser_then_returnFalse() {
      // Arrange
      final UUID reviewId = UUID.randomUUID();
      final UUID userId = UUID.randomUUID();
      final UUID anotherUserId = UUID.randomUUID();
      final UUID productUserId = UUID.randomUUID();

      final ReviewEntity reviewEntity = ReviewEntity.builder()
          .reviewId(reviewId)
          .rating(3)
          .comment("Average product")
          .productUserId(productUserId)
          .build();

      final ProductUserEntity productUserEntity = ProductUserEntity.builder()
          .productUserId(productUserId)
          .productId(UUID.randomUUID())
          .userId(anotherUserId)  // Diferente usuario al solicitado
          .build();

      when(jpaReviewRepository.findById(reviewId)).thenReturn(Optional.of(reviewEntity));
      when(jpaProductUserRepository.findById(productUserId)).thenReturn(Optional.of(productUserEntity));

      // Act
      boolean result = target.existsByReviewIdAndUserId(new EntityId(reviewId), new EntityId(userId));

      // Assert
      assertThat(result).isFalse();
    }
  }
}
