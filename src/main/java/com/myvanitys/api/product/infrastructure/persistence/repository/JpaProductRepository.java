package com.myvanitys.api.product.infrastructure.persistence.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.myvanitys.api.product.infrastructure.persistence.entity.ProductEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface JpaProductRepository extends JpaRepository<ProductEntity, UUID> {

  /**
   * Finds products by user ID using JPQL
   */
  @Query("SELECT p FROM ProductEntity p JOIN ProductUserEntity pu ON p.productId = pu.productId WHERE pu.userId = :userId")
  List<ProductEntity> findByUserId(@Param("userId") UUID userId);

  /**
   * Finds product by name
   */
  Optional<ProductEntity> findByName(String name);

  /**
   * Finds product by brand
   */
  Optional<ProductEntity> findByBrand(String brand);

  /**
   * Finds products by category
   */
  List<ProductEntity> findByCategoryId(UUID categoryId);

  /**
   * Finds products whose name or brand contains the term, ignoring case.
   */
  @Query("SELECT p FROM ProductEntity p WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\' OR LOWER(p.brand) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\'")
  List<ProductEntity> searchByNameOrBrand(@Param("term") String term);

  @Query("SELECT p FROM ProductEntity p JOIN CategoryEntity c ON p.categoryId = c.categoryId WHERE c.name = :categoryName")
  List<ProductEntity> findByCategoryName(@Param("categoryName") String categoryName);

  @Query(
      "SELECT r FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId WHERE pu.productId = :productId and "
          + "pu.userId = :userId")
  List<ReviewEntity> findReviewsByProductIdAndUserId(@Param("productId") UUID productId, @Param("userId") UUID userId);

  @Query(
      "SELECT r FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId WHERE pu.productId = :productId")
  List<ReviewEntity> findReviewsByProductId(@Param("productId") UUID productId);

  /**
   * Finds a page of products by user ID using JPQL.
   */
  @Query("SELECT p FROM ProductEntity p JOIN ProductUserEntity pu ON p.productId = pu.productId WHERE pu.userId = :userId")
  Page<ProductEntity> findByUserIdPaged(@Param("userId") UUID userId, Pageable pageable);

  /**
   * Finds a page of products whose name or brand contains the term, ignoring case.
   */
  @Query("SELECT p FROM ProductEntity p WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\' OR LOWER(p.brand) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\'")
  Page<ProductEntity> searchByNameOrBrandPaged(@Param("term") String term, Pageable pageable);

  /**
   * Computes the average rating of the active reviews for each of the given products.
   */
  @Query(
      "SELECT pu.productId, AVG(r.rating) FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.productId IN :productIds AND r.deletedAt IS NULL GROUP BY pu.productId")
  List<Object[]> findAverageRatingsByProductIds(@Param("productIds") List<UUID> productIds);

  /**
   * Counts the products belonging to a user.
   */
  @Query("SELECT COUNT(p) FROM ProductEntity p JOIN ProductUserEntity pu ON p.productId = pu.productId WHERE pu.userId = :userId")
  long countByUserId(@Param("userId") UUID userId);

  /**
   * Counts the products whose name or brand contains the term, ignoring case.
   */
  @Query("SELECT COUNT(p) FROM ProductEntity p WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\' OR LOWER(p.brand) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\'")
  long countByNameOrBrand(@Param("term") String term);
}
