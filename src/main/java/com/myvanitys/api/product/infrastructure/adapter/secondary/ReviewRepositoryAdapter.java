package com.myvanitys.api.product.infrastructure.adapter.secondary;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.infrastructure.exception.DatabaseException;
import com.myvanitys.api.product.infrastructure.persistence.entity.ProductUserEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ReviewMapper;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaProductUserRepository;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaReviewRepository;
import com.myvanitys.api.product.infrastructure.persistence.repository.UserReviewProjection;
import jakarta.persistence.EntityNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;


@Component
@AllArgsConstructor
public class ReviewRepositoryAdapter implements ReviewRepository {

  private final JpaReviewRepository jpaReviewRepository;

  private final JpaProductUserRepository jpaProductUserRepository;

  private final ReviewMapper reviewMapper;

  @Override
  @Transactional
  public Review save(Review review) {
    try {
      validateProductUserExists(review);

      ReviewEntity entity = reviewMapper.toEntity(review);

      Instant now = Instant.now();
      if (entity.getCreatedAt() == null) {
        entity.setCreatedAt(now);
      }
      entity.setUpdatedAt(now);

      ReviewEntity savedEntity = jpaReviewRepository.save(entity);

      return reviewMapper.toDomain(savedEntity);
    } catch (DataAccessException e) {
      throw new DatabaseException("Error saving review", e);
    }
  }

  private void validateProductUserExists(Review review) {
    EntityId productUserId = review.getProductUserId();
    UUID productUserUUID = productUserId.getValue();

    jpaProductUserRepository.findById(productUserUUID)
        .orElseThrow(() -> new EntityNotFoundException(
            "ProductUser relation not found for review: " + review.getId().getValue()));
  }

  @Override
  public Optional<Review> findById(EntityId reviewId) {
    try {
      UUID uuid = reviewId.getValue();
      Optional<ReviewEntity> reviewEntity = jpaReviewRepository.findById(uuid);
      if (reviewEntity.isEmpty()) {
        return Optional.empty();
      }

      UUID productUserUUID = reviewEntity.get().getProductUserId();
      if (jpaProductUserRepository.findById(productUserUUID).isEmpty()) {
        return Optional.empty();
      }

      return reviewEntity.map(reviewMapper::toDomain);
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding review", e);
    }
  }

  @Override
  @Transactional
  public void deleteById(EntityId reviewId) {
    try {
      UUID uuid = reviewId.getValue();
      jpaReviewRepository.deleteById(uuid);
    } catch (DataAccessException e) {
      throw new DatabaseException("Error deleting review", e);
    }
  }

  @Override
  public List<Review> findByProductId(EntityId productId) {
    try {
      UUID uuid = productId.getValue();

      List<ProductUserEntity> productUserEntities = jpaProductUserRepository.findByProductId(uuid);

      return productUserEntities.stream()
          .flatMap(productUserEntity -> {
            UUID productUserUUID = productUserEntity.getProductUserId();

            return jpaReviewRepository.findByProductUserId(productUserUUID)
                .stream()
                .map(reviewMapper::toDomain);
          })
          .toList();
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding reviews by product", e);
    }
  }

  @Override
  public List<Review> findByUserId(EntityId userId) {
    try {
      UUID uuid = userId.getValue();

      List<ProductUserEntity> productUserEntities = jpaProductUserRepository.findByUserId(uuid);

      return productUserEntities.stream()
          .flatMap(productUserEntity -> {
            UUID productUserUUID = productUserEntity.getProductUserId();

            return jpaReviewRepository.findByProductUserId(productUserUUID)
                .stream()
                .map(reviewMapper::toDomain);
          })
          .toList();
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding reviews by user", e);
    }
  }

  @Override
  public Page<Review> findPageByProductId(EntityId productId, int page, int size) {
    try {
      if (exceedsJpaOffsetLimit(page, size)) {
        return emptyPageWithTotals(page, size, jpaReviewRepository.countByProductId(productId.getValue()));
      }
      Pageable pageable = PageRequest.of(page, size,
          Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("reviewId")));
      org.springframework.data.domain.Page<ReviewEntity> entityPage =
          jpaReviewRepository.findPageByProductId(productId.getValue(), pageable);

      List<Review> content = entityPage.getContent().stream()
          .map(reviewMapper::toDomain)
          .toList();

      return new Page<>(content, entityPage.getNumber(), entityPage.getSize(),
          entityPage.getTotalElements(), entityPage.getTotalPages());
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding reviews by product", e);
    }
  }

  private static boolean exceedsJpaOffsetLimit(int page, int size) {
    return (long) page * (long) size > Integer.MAX_VALUE;
  }

  private static <T> Page<T> emptyPageWithTotals(int page, int size, long totalElements) {
    int totalPages = size == 0 ? 1 : (int) Math.ceil((double) totalElements / (double) size);
    return new Page<>(List.of(), page, size, totalElements, totalPages);
  }

  @Override
  public Page<ReviewWithProduct> findPageByUserId(EntityId userId, int page, int size) {
    try {
      if (exceedsJpaOffsetLimit(page, size)) {
        return emptyPageWithTotals(page, size, jpaReviewRepository.countByUserId(userId.getValue()));
      }

      Pageable pageable = PageRequest.of(page, size);
      org.springframework.data.domain.Page<UserReviewProjection> projectionPage =
          jpaReviewRepository.findPageByUserId(userId.getValue(), pageable);

      List<ReviewWithProduct> content = projectionPage.getContent().stream()
          .map(this::toReviewWithProduct)
          .toList();

      return new Page<>(content, projectionPage.getNumber(), projectionPage.getSize(),
          projectionPage.getTotalElements(), projectionPage.getTotalPages());
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding reviews by user", e);
    }
  }

  private ReviewWithProduct toReviewWithProduct(UserReviewProjection projection) {
    return new ReviewWithProduct(
        EntityId.of(projection.getId()),
        projection.getRating(),
        projection.getComment(),
        projection.getCreatedAt(),
        EntityId.of(projection.getProductId()),
        projection.getProductName(),
        projection.getProductBrand(),
        null);
  }

  @Override
  public List<Review> findByProductUserId(EntityId productUserId) {
    try {
      return jpaReviewRepository.findByProductUserId(productUserId.getValue()).stream()
          .map(reviewMapper::toDomain)
          .toList();
    } catch (DataAccessException e) {
      throw new DatabaseException("Error finding reviews by product-user relation", e);
    }
  }

  @Override
  public boolean existsByReviewIdAndUserId(EntityId reviewId, EntityId userId) {
    try {
      UUID reviewUuid = reviewId.getValue();
      UUID userUuid = userId.getValue();

      Optional<ReviewEntity> reviewEntityOpt = jpaReviewRepository.findById(reviewUuid);

      if (reviewEntityOpt.isEmpty()) {
        return false;
      }

      UUID productUserUUID = reviewEntityOpt.get().getProductUserId();

      return jpaProductUserRepository.findById(productUserUUID)
          .map(productUserEntity -> productUserEntity.getUserId().equals(userUuid))
          .orElse(false);
    } catch (DataAccessException e) {
      throw new DatabaseException("Error checking if review exists", e);
    }
  }
}
