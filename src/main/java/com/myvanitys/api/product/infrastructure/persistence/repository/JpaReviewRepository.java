package com.myvanitys.api.product.infrastructure.persistence.repository;

import java.util.List;
import java.util.UUID;

import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;


@Repository
public interface JpaReviewRepository extends JpaRepository<ReviewEntity, UUID> {

  /**
   * Finds reviews by product ID through the product user relationship
   */
  List<ReviewEntity> findByProductUserId(UUID productUserId);

  /**
   * Finds a page of active (non-deleted) reviews for a product through the product user relationship.
   */
  @Query(
      "SELECT r FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.productId = :productId AND r.deletedAt IS NULL")
  Page<ReviewEntity> findPageByProductId(@Param("productId") UUID productId, Pageable pageable);

  /**
   * Counts the active (non-deleted) reviews for a product through the product user relationship.
   */
  @Query(
      "SELECT COUNT(r) FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.productId = :productId AND r.deletedAt IS NULL")
  long countByProductId(@Param("productId") UUID productId);

  /**
   * Finds a page of active (non-deleted) reviews written by a user, joined with the reviewed product,
   * ordered by creation date descending and review id ascending.
   */
  @Query(
      value = "SELECT r.reviewId AS id, r.rating AS rating, r.comment AS comment, r.createdAt AS createdAt, "
          + "p.productId AS productId, p.name AS productName, p.brand AS productBrand "
          + "FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "JOIN ProductEntity p ON pu.productId = p.productId "
          + "WHERE pu.userId = :userId AND r.deletedAt IS NULL "
          + "ORDER BY r.createdAt DESC, r.reviewId ASC",
      countQuery = "SELECT COUNT(r) FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.userId = :userId AND r.deletedAt IS NULL")
  Page<UserReviewProjection> findPageByUserId(@Param("userId") UUID userId, Pageable pageable);

  /**
   * Counts the active (non-deleted) reviews written by a user.
   */
  @Query(
      "SELECT COUNT(r) FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.userId = :userId AND r.deletedAt IS NULL")
  long countByUserId(@Param("userId") UUID userId);
}
