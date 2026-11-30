package com.myvanitys.api.product.infrastructure.adapter.secondary;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.myvanitys.api.common.InfrastructureException;
import com.myvanitys.api.product.domain.exception.CategoryNotFoundException;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.port.secondary.CategoryRepository;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import com.myvanitys.api.product.domain.port.secondary.ProductUserRepository;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.infrastructure.exception.DatabaseException;
import com.myvanitys.api.product.infrastructure.exception.RepositoryResourceNotFoundException;
import com.myvanitys.api.product.infrastructure.persistence.entity.ProductEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import com.myvanitys.api.product.infrastructure.persistence.mapper.CategoryMapper;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ProductMapper;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ProductUserRelationMapper;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ReviewMapper;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaProductRepository;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
@AllArgsConstructor
@Slf4j
public class ProductRepositoryAdapter implements ProductRepository {

  private final CategoryRepository categoryRepository;

  private final ProductUserRepository productUserRepository;

  private final ReviewRepository reviewRepository;

  private final JpaProductRepository jpaProductRepository;

  private final ProductMapper productMapper;

  private final CategoryMapper categoryMapper;

  private final ProductUserRelationMapper productUserRelationMapper;

  private final ReviewMapper reviewMapper;

  @Override
  public Product save(Product product) {
    try {
      if (categoryRepository.findById(product.getCategory().categoryId()).isEmpty()) {
        throw new RepositoryResourceNotFoundException("Category not found with ID: " +
            product.getCategory().categoryId().getValue());
      }

      Optional<ProductEntity> existingProduct = jpaProductRepository.findById(product.getId().getValue());

      ProductEntity savedEntity;
      if (existingProduct.isPresent()) {
        savedEntity = existingProduct.get();
        savedEntity.setUpdatedAt(Instant.now());
        log.debug("Product already exists, updated timestamp: {}", product.getId().getValue());
      } else {
        ProductEntity entity = productMapper.toEntity(product);
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        savedEntity = jpaProductRepository.save(entity);
        log.debug("Created new product: {}", product.getId().getValue());
      }

      validateProductUserRelationsExist(product);
      saveNewProductUserRelations(product);
      saveNewProductReviews(product);

      return reconstructProductWithAllData(savedEntity);

    } catch (DataAccessException e) {
      log.error("Error saving product: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Save product", e);
    } catch (Exception e) {
      if (!(e instanceof InfrastructureException)) {
        log.error("Unexpected error saving product: {}", e.getMessage(), e);
        throw new DatabaseException("Error saving product", e);
      }
      throw e;
    }
  }

  @Override
  public Optional<Product> findById(EntityId productId) {
    try {
      return jpaProductRepository.findById(productId.getValue())
          .map(this::reconstructProductWithAllData);
    } catch (DataAccessException e) {
      log.error("Error finding product by ID: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find product by ID", e);
    }
  }

  @Override
  public boolean existsById(EntityId productId) {
    try {
      return jpaProductRepository.existsById(productId.getValue());
    } catch (DataAccessException e) {
      log.error("Error checking product existence: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Check product existence", e);
    }
  }

  @Override
  public Optional<Product> findByName(String productName, EntityId userId) {
    try {
      return jpaProductRepository.findByName(productName)
          .map(productEntity -> {
            Category category = getCategoryForProduct(productEntity);
            List<Review> reviews = getReviewsUserForProduct(productEntity.getProductId(), userId);
            Set<ProductUserRelation> relations = getRelationsForProduct(productEntity.getProductId());
            return Product.reconstruct(
                new EntityId(productEntity.getProductId()),
                productEntity.getName(),
                productEntity.getBrand(),
                category,
                productEntity.getColorHex(),
                reviews,
                relations
            );
          });
    } catch (DataAccessException e) {
      log.error("Error finding product by name: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find product by name", e);
    }
  }

  @Override
  public List<Product> findByUserId(UUID userId) {
    try {
      List<EntityId> productIds = productUserRepository.findProductIdsByUserId(new EntityId(userId));

      if (productIds.isEmpty()) {
        return Collections.emptyList();
      }

      List<UUID> productUuids = productIds.stream()
          .map(EntityId::getValue)
          .toList();

      List<ProductEntity> productEntities = jpaProductRepository.findAllById(productUuids);

      return productEntities.stream()
          .map(productEntity -> {
            Category category = getCategoryForProduct(productEntity);
            List<Review> reviews = getReviewsUserForProduct(productEntity.getProductId(), new EntityId(userId));
            Set<ProductUserRelation> relations = getRelationsForProduct(productEntity.getProductId());
            return Product.reconstruct(
                new EntityId(productEntity.getProductId()),
                productEntity.getName(),
                productEntity.getBrand(),
                category,
                productEntity.getColorHex(),
                reviews,
                relations
            );
          })
          .toList();
    } catch (DataAccessException e) {
      log.error("Error finding products by user ID: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find products by user ID", e);
    }
  }

  @Override
  public void deleteById(EntityId productId) {
    try {
      UUID uuid = productId.getValue();
      jpaProductRepository.deleteById(uuid);
      log.debug("Product deleted successfully with ID: {}", productId.getValue());
    } catch (DataAccessException e) {
      log.error("Error deleting product with ID {}: {}", productId.getValue(), e.getMessage(), e);
      throw DatabaseException.queryError("Delete product by ID", e);
    }
  }

  @Override
  public Page<Product> findAll(int page, int size) {
    try {
      if (exceedsJpaOffsetLimit(page, size)) {
        return emptyPageWithTotals(page, size, jpaProductRepository.count());
      }
      Pageable pageable = PageRequest.of(page, size, Sort.by("productId"));
      return mapEntityPageToDomainPage(jpaProductRepository.findAll(pageable));
    } catch (DataAccessException e) {
      log.error("Error finding all products: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find all products", e);
    }
  }

  @Override
  public Page<Product> findAllProductDetailsByUserId(UUID userId, int page, int size) {
    try {
      if (exceedsJpaOffsetLimit(page, size)) {
        return emptyPageWithTotals(page, size, jpaProductRepository.countByUserId(userId));
      }
      Pageable pageable = PageRequest.of(page, size, Sort.by("productId"));
      return mapEntityPageToDomainPage(jpaProductRepository.findByUserIdPaged(userId, pageable));
    } catch (DataAccessException e) {
      log.error("Error finding products by user ID: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find products by user ID", e);
    }
  }

  @Override
  public Page<Product> searchProductDetailsByNameOrBrand(String term, int page, int size) {
    try {
      String escapedTerm = escapeLikeWildcards(term);
      if (exceedsJpaOffsetLimit(page, size)) {
        return emptyPageWithTotals(page, size, jpaProductRepository.countByNameOrBrand(escapedTerm));
      }
      Pageable pageable = PageRequest.of(page, size, Sort.by("productId"));
      return mapEntityPageToDomainPage(jpaProductRepository.searchByNameOrBrandPaged(escapedTerm, pageable));
    } catch (DataAccessException e) {
      log.error("Error searching products: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Search products", e);
    }
  }

  /**
   * Escapes LIKE wildcards ({@code %}, {@code _}) and the escape character itself ({@code \}) so a
   * user-provided search term is matched literally rather than interpreted as a wildcard pattern.
   */
  private static String escapeLikeWildcards(String term) {
    if (term == null) {
      return null;
    }
    return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  /**
   * Spring Data JPA cannot address offsets beyond {@link Integer#MAX_VALUE}; such a page is always beyond the last row,
   * so the contract's empty-page response is returned with the real totals instead of overflowing.
   */
  private static boolean exceedsJpaOffsetLimit(int page, int size) {
    return (long) page * (long) size > Integer.MAX_VALUE;
  }

  private Page<Product> emptyPageWithTotals(int page, int size, long totalElements) {
    int totalPages = size == 0 ? 1 : (int) Math.ceil((double) totalElements / (double) size);
    return new Page<>(List.of(), page, size, totalElements, totalPages);
  }

  /**
   * Maps a page of product entities to a page of domain products reconstructed with their average rating and no
   * reviews or user relations.
   */
  private Page<Product> mapEntityPageToDomainPage(org.springframework.data.domain.Page<ProductEntity> entityPage) {
    List<UUID> productIds = entityPage.getContent().stream()
        .map(ProductEntity::getProductId)
        .toList();
    Map<UUID, Integer> averageRatings = computeAverageRatings(productIds);

    List<Product> content = entityPage.getContent().stream()
        .map(entity -> {
          final Category category = getCategoryOrThrow(entity);
          final int averageRating = averageRatings.getOrDefault(entity.getProductId(), 0);
          return Product.reconstructWithAverageRating(
              new EntityId(entity.getProductId()),
              entity.getName(),
              entity.getBrand(),
              category,
              entity.getColorHex(),
              averageRating);
        })
        .toList();

    return new Page<>(content, entityPage.getNumber(), entityPage.getSize(),
        entityPage.getTotalElements(), entityPage.getTotalPages());
  }

  private Map<UUID, Integer> computeAverageRatings(List<UUID> productIds) {
    if (productIds.isEmpty()) {
      return Map.of();
    }

    Map<UUID, Integer> ratings = new HashMap<>();
    for (Object[] row : jpaProductRepository.findAverageRatingsByProductIds(productIds)) {
      UUID productId = (UUID) row[0];
      Number average = (Number) row[1];
      ratings.put(productId, average == null ? 0 : (int) Math.round(average.doubleValue()));
    }
    return ratings;
  }

  private Category getCategoryOrThrow(ProductEntity entity) {
    return categoryRepository.findById(new EntityId(entity.getCategoryId()))
        .orElseThrow(() -> new CategoryNotFoundException("Category not found for product: " + entity.getProductId()));
  }

  /**
   * Reconstructs a complete Product domain object with all its data
   */
  private Product reconstructProductWithAllData(ProductEntity productEntity) {
    Category category = getCategoryForProduct(productEntity);
    List<Review> reviews = getReviewsForProduct(productEntity.getProductId());
    Set<ProductUserRelation> relations = getRelationsForProduct(productEntity.getProductId());

    return Product.reconstruct(
        new EntityId(productEntity.getProductId()),
        productEntity.getName(),
        productEntity.getBrand(),
        category,
        productEntity.getColorHex(),
        reviews,
        relations
    );
  }

  private void validateProductUserRelationsExist(Product product) {
    product.getUserRelations().forEach(relation -> {
      if (!productUserRepository.existsByProductIdAndUserId(
          relation.getProductId(), relation.getUserId())) {
        throw new RepositoryResourceNotFoundException(
            "ProductUser relation must exist before adding reviews. Product: " +
                relation.getProductId().getValue() + ", User: " + relation.getUserId().getValue());
      }
    });
  }

  private void saveNewProductUserRelations(Product product) {
    product.getUserRelations().forEach(relation -> {
      try {
        productUserRepository.saveProductUserRelationship(
            relation.getProductId(), relation.getUserId());
      } catch (DataIntegrityViolationException e) {
        log.warn("Product relation {} already exists", relation.getProductId().getValue(), e);
      }
    });
  }

  private void saveNewProductReviews(Product product) {
    product.getReviews().stream()
        .filter(review -> reviewRepository.findById(review.getId()).isEmpty())
        .forEach(review -> {
          reviewRepository.save(review);
          log.debug("Saved new review: {}", review.getId().getValue());
        });
  }

  /**
   * Helper method to get a product's category using CategoryRepository
   */
  private Category getCategoryForProduct(ProductEntity productEntity) {
    try {
      UUID categoryId = productEntity.getCategoryId();
      if (categoryId == null) {
        return null;
      }

      return categoryRepository.findById(new EntityId(categoryId))
          .orElse(null);
    } catch (DataAccessException e) {
      log.error("Error loading category for product: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find category by ID", e);
    }
  }

  /**
   * ✅ OPTIMIZADO: Get reviews for a specific user and product using JpaProductRepository
   */
  private List<Review> getReviewsUserForProduct(UUID productId, EntityId userId) {
    try {
      List<ReviewEntity> reviewEntities = jpaProductRepository.findReviewsByProductIdAndUserId(
          productId, userId.getValue());

      return reviewEntities.stream()
          .map(reviewMapper::toDomain)
          .toList();
    } catch (DataAccessException e) {
      log.error("Error loading reviews for product and user: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find reviews by product ID and user ID", e);
    }
  }

  /**
   * ✅ OPTIMIZADO: Get all reviews for a product using JpaProductRepository
   */
  private List<Review> getReviewsForProduct(UUID productId) {
    try {
      List<ReviewEntity> reviewEntities = jpaProductRepository.findReviewsByProductId(productId);

      return reviewEntities.stream()
          .map(reviewMapper::toDomain)
          .toList();
    } catch (DataAccessException e) {
      log.error("Error loading reviews for product: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find reviews by product ID", e);
    }
  }

  /**
   * Get all user relations for a product using ProductUserRepository
   */
  private Set<ProductUserRelation> getRelationsForProduct(UUID productId) {
    try {
      List<ProductUserRelation> relations = productUserRepository.findByProductId(productId);
      return Set.copyOf(relations);
    } catch (DataAccessException e) {
      log.error("Error loading relations for product: {}", e.getMessage(), e);
      throw DatabaseException.queryError("Find relations by product ID", e);
    }
  }
}