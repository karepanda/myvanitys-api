package com.myvanitys.api.product.infrastructure.adapter.secondary;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.exception.CategoryNotFoundException;
import com.myvanitys.api.product.domain.model.*;
import com.myvanitys.api.product.domain.port.secondary.CategoryRepository;
import com.myvanitys.api.product.domain.port.secondary.ProductUserRepository;
import com.myvanitys.api.product.domain.port.secondary.ReviewRepository;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.exception.DatabaseException;
import com.myvanitys.api.product.infrastructure.exception.RepositoryResourceNotFoundException;
import com.myvanitys.api.product.infrastructure.persistence.entity.ProductEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ProductMapper;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ProductUserRelationMapper;
import com.myvanitys.api.product.infrastructure.persistence.mapper.ReviewMapper;
import com.myvanitys.api.product.infrastructure.persistence.repository.JpaProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductRepositoryAdapterTest {

  @Mock
  private CategoryRepository categoryRepository;

  @Mock
  private ProductUserRepository productUserRepository;

  @Mock
  private ReviewRepository reviewRepository;

  @Mock
  private JpaProductRepository jpaProductRepository;

  @Mock
  private ProductMapper productMapper;

  @Mock
  private ProductUserRelationMapper productUserRelationMapper;

  @Mock
  private ReviewMapper reviewMapper;

  @InjectMocks
  private ProductRepositoryAdapter target;

  private Review review;

  private ReviewEntity reviewEntity;

  private Category category;

  private UUID categoryId;

  private EntityId categoryEntityId;

  @BeforeEach
  void setUp() {
    categoryId = UUID.randomUUID();
    categoryEntityId = new EntityId(categoryId);
    category = new Category(categoryEntityId, "Test Category", CategoryCode.FACE);

    review = Review.createWithExistingId(
        EntityId.newId(),
        EntityId.newId(),
        ReviewDetails.of(3, "Test review", Instant.now(), Instant.now(), null));

    // Create ReviewEntity for mocking
    reviewEntity = new ReviewEntity();
    reviewEntity.setReviewId(review.getId().getValue());
    reviewEntity.setProductUserId(review.getProductUserId().getValue());
    reviewEntity.setRating(3);
    reviewEntity.setComment("Test review");
    reviewEntity.setCreatedAt(Instant.now());
    reviewEntity.setUpdatedAt(Instant.now());
  }

  private ProductEntity createValidProductEntity(UUID productId, String name, String brand) {
    ProductEntity entity = new ProductEntity();
    entity.setProductId(productId);
    entity.setCategoryId(categoryId);
    entity.setName(name != null && !name.trim().isEmpty() ? name : "Default Name");
    entity.setBrand(brand != null && !brand.trim().isEmpty() ? brand : "Default Brand");
    entity.setColorHex("#FFFFFF");
    return entity;
  }

  @Nested
  @DisplayName("save")
  class Save {

    @Test
    void when_givenNewProduct_then_returnsSavedProduct() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);
      final Product product = Product.reconstruct(
          productEntityId,
          "Test Product",
          "Test Brand",
          category,
          "#FFFFFF",
          List.of(review),
          Set.of()
      );

      final ProductEntity productEntity = createValidProductEntity(productId, "Test Product", "Test Brand");
      final ProductEntity savedProductEntity = createValidProductEntity(productId, "Test Product", "Test Brand");
      savedProductEntity.setCreatedAt(Instant.now());

      when(categoryRepository.findById(categoryEntityId)).thenReturn(Optional.of(category));
      when(jpaProductRepository.findById(productId)).thenReturn(Optional.empty());
      when(productMapper.toEntity(product)).thenReturn(productEntity);
      when(jpaProductRepository.save(any(ProductEntity.class))).thenReturn(savedProductEntity);
      when(reviewRepository.findById(review.getId())).thenReturn(Optional.empty());

      // Mock para reconstructProductWithAllData
      when(categoryRepository.findById(new EntityId(categoryId))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findReviewsByProductId(productId)).thenReturn(List.of(reviewEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);
      when(productUserRepository.findByProductId(productId)).thenReturn(List.of());

      // When
      final Product result = target.save(product);

      // Then
      assertThat(result).isNotNull();
      verify(categoryRepository, times(2)).findById(categoryEntityId);
      verify(jpaProductRepository).findById(productId);
      verify(productMapper).toEntity(product);
      verify(jpaProductRepository).save(any(ProductEntity.class));
      verify(reviewRepository).save(review);
      verify(jpaProductRepository).findReviewsByProductId(productId);
      verify(reviewMapper).toDomain(reviewEntity);
      verify(productUserRepository).findByProductId(productId);
    }

    @Test
    void when_givenExistingProduct_then_doesNotSaveProductEntityAgain() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);
      final EntityId userId = EntityId.newId();

      Set<ProductUserRelation> relations = new HashSet<>();
      relations.add(ProductUserRelation.create(productEntityId, userId));

      final Product product = Product.reconstruct(
          productEntityId,
          "Test Product",
          "Test Brand",
          category,
          "#FFFFFF",
          List.of(review),
          relations
      );

      final ProductEntity existingProductEntity = createValidProductEntity(productId, "Test Product", "Test Brand");
      existingProductEntity.setCreatedAt(Instant.now().minusSeconds(3600));

      when(categoryRepository.findById(categoryEntityId)).thenReturn(Optional.of(category));
      when(jpaProductRepository.findById(productId)).thenReturn(Optional.of(existingProductEntity));
      when(productUserRepository.existsByProductIdAndUserId(productEntityId, userId)).thenReturn(true);
      when(reviewRepository.findById(review.getId())).thenReturn(Optional.empty());

      // Mock para reconstructProductWithAllData
      when(categoryRepository.findById(new EntityId(categoryId))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findReviewsByProductId(productId)).thenReturn(List.of(reviewEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);
      when(productUserRepository.findByProductId(productId)).thenReturn(List.of(relations.iterator().next()));

      // When
      final Product result = target.save(product);

      // Then
      assertThat(result).isNotNull();
      verify(categoryRepository, times(2)).findById(categoryEntityId);
      verify(jpaProductRepository).findById(productId);
      verify(jpaProductRepository, never()).save(any());
      verify(productUserRepository).existsByProductIdAndUserId(productEntityId, userId);
      verify(reviewRepository).save(review);
    }

    @Test
    void when_productUserRelationDoesNotExist_then_throwsRepositoryResourceNotFoundException() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);
      final EntityId userId = EntityId.newId();

      Set<ProductUserRelation> relations = new HashSet<>();
      relations.add(ProductUserRelation.create(productEntityId, userId));

      final Product product = Product.reconstruct(
          productEntityId,
          "Test Product",
          "Test Brand",
          category,
          "#FFFFFF",
          List.of(review),
          relations
      );

      final ProductEntity existingProductEntity = createValidProductEntity(productId, "Test Product", "Test Brand");

      when(categoryRepository.findById(categoryEntityId)).thenReturn(Optional.of(category));
      when(jpaProductRepository.findById(productId)).thenReturn(Optional.of(existingProductEntity));
      when(productUserRepository.existsByProductIdAndUserId(productEntityId, userId)).thenReturn(false);

      // When & Then
      assertThatThrownBy(() -> target.save(product))
          .isInstanceOf(RepositoryResourceNotFoundException.class)
          .hasMessageContaining("ProductUser relation must exist before adding reviews");

      verify(categoryRepository).findById(categoryEntityId);
      verify(productUserRepository).existsByProductIdAndUserId(productEntityId, userId);
      verify(reviewRepository, never()).save(any());
    }

    @Test
    void when_categoryDoesNotExist_then_throwsRepositoryResourceNotFoundException() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);
      final Product product = Product.reconstruct(
          productEntityId,
          "Test Product",
          "Test Brand",
          category,
          "#FFFFFF",
          List.of(),
          Set.of()
      );

      when(categoryRepository.findById(categoryEntityId)).thenReturn(Optional.empty());

      // When & Then
      assertThatThrownBy(() -> target.save(product))
          .isInstanceOf(RepositoryResourceNotFoundException.class)
          .hasMessageContaining("Category not found");

      verify(categoryRepository).findById(categoryEntityId);
      verify(productMapper, never()).toEntity(any());
      verify(jpaProductRepository, never()).save(any());
    }

    @Test
    void when_dataAccessExceptionOccurs_then_throwsDatabaseException() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);
      final Product product = Product.reconstruct(
          productEntityId,
          "Test Product",
          "Test Brand",
          category,
          "#FFFFFF",
          List.of(),
          Set.of()
      );

      final ProductEntity productEntity = createValidProductEntity(productId, "Test Product", "Test Brand");

      when(categoryRepository.findById(categoryEntityId)).thenReturn(Optional.of(category));
      when(jpaProductRepository.findById(productId)).thenReturn(Optional.empty());
      when(productMapper.toEntity(product)).thenReturn(productEntity);
      when(jpaProductRepository.save(any(ProductEntity.class))).thenThrow(mock(DataAccessException.class));

      // When & Then
      assertThatThrownBy(() -> target.save(product))
          .isInstanceOf(DatabaseException.class)
          .hasMessageContaining("Save product");
    }
  }

  @Nested
  @DisplayName("findById")
  class FindById {

    @Test
    void when_productExists_then_returnsProduct() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);

      final ProductEntity productEntity = createValidProductEntity(productId, "Test Product", "Test Brand");

      when(jpaProductRepository.findById(productId)).thenReturn(Optional.of(productEntity));
      when(categoryRepository.findById(new EntityId(categoryId))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findReviewsByProductId(productId)).thenReturn(List.of(reviewEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);
      when(productUserRepository.findByProductId(productId)).thenReturn(List.of());

      // When
      final Optional<Product> result = target.findById(productEntityId);

      // Then
      assertThat(result).isPresent();
      verify(jpaProductRepository).findById(productId);
      verify(categoryRepository).findById(new EntityId(categoryId));
      verify(jpaProductRepository).findReviewsByProductId(productId);
      verify(reviewMapper).toDomain(reviewEntity);
      verify(productUserRepository).findByProductId(productId);
    }

    @Test
    void when_productDoesNotExist_then_returnsEmpty() {
      // Given
      final UUID productId = UUID.randomUUID();
      final EntityId productEntityId = new EntityId(productId);

      when(jpaProductRepository.findById(productId)).thenReturn(Optional.empty());

      // When
      final Optional<Product> result = target.findById(productEntityId);

      // Then
      assertThat(result).isEmpty();
      verify(jpaProductRepository).findById(productId);
      verify(categoryRepository, never()).findById(any());
      verify(jpaProductRepository, never()).findReviewsByProductId(any());
      verify(reviewMapper, never()).toDomain(any());
      verify(productUserRepository, never()).findByProductId(any());
    }
  }

  @Nested
  @DisplayName("findByUserId")
  class FindByUserId {

    @Test
    void when_userHasProducts_then_returnsListOfProducts() {
      // Given
      final UUID userId = UUID.randomUUID();
      final EntityId userEntityId = new EntityId(userId);

      final EntityId productEntityId1 = EntityId.newId();
      final EntityId productEntityId2 = EntityId.newId();

      final ProductEntity productEntity1 = createValidProductEntity(productEntityId1.getValue(), "Product 1", "Brand 1");
      final ProductEntity productEntity2 = createValidProductEntity(productEntityId2.getValue(), "Product 2", "Brand 2");

      when(productUserRepository.findProductIdsByUserId(userEntityId))
          .thenReturn(List.of(productEntityId1, productEntityId2));
      when(jpaProductRepository.findAllById(List.of(productEntityId1.getValue(), productEntityId2.getValue())))
          .thenReturn(List.of(productEntity1, productEntity2));

      when(categoryRepository.findById(new EntityId(categoryId))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findReviewsByProductIdAndUserId(any(UUID.class), eq(userId)))
          .thenReturn(List.of(reviewEntity));
      when(reviewMapper.toDomain(reviewEntity)).thenReturn(review);
      when(productUserRepository.findByProductId(any(UUID.class))).thenReturn(List.of());

      // When
      final List<Product> result = target.findByUserId(userId);

      // Then
      assertThat(result).hasSize(2);
      verify(productUserRepository).findProductIdsByUserId(userEntityId);
      verify(jpaProductRepository).findAllById(List.of(
          productEntityId1.getValue(),
          productEntityId2.getValue()));
    }

    @Test
    void when_userHasNoProducts_then_returnsEmptyList() {
      // Given
      final UUID userId = UUID.randomUUID();
      final EntityId userEntityId = new EntityId(userId);

      when(productUserRepository.findProductIdsByUserId(userEntityId))
          .thenReturn(List.of());

      // When
      final List<Product> result = target.findByUserId(userId);

      // Then
      assertThat(result).isEmpty();
      verify(productUserRepository).findProductIdsByUserId(userEntityId);
      verify(jpaProductRepository, never()).findAllById(any());
    }
  }

  @Nested
  @DisplayName("findAll")
  class FindAll {

    @Test
    void when_thereAreProducts_then_returnsPageOfAllProducts() {
      // Given
      final EntityId productEntityId1 = EntityId.newId();
      final EntityId productEntityId2 = EntityId.newId();

      final ProductEntity productEntity1 = createValidProductEntity(productEntityId1.getValue(), "Product 1", "Brand 1");
      final ProductEntity productEntity2 = createValidProductEntity(productEntityId2.getValue(), "Product 2", "Brand 2");

      final PageImpl<ProductEntity> entityPage = new PageImpl<>(
          List.of(productEntity1, productEntity2), PageRequest.of(0, 20), 2);

      when(jpaProductRepository.findAll(any(Pageable.class))).thenReturn(entityPage);
      when(jpaProductRepository.findAverageRatingsByProductIds(anyList()))
          .thenReturn(List.<Object[]>of(new Object[]{productEntityId1.getValue(), 4.0}));
      when(categoryRepository.findById(new EntityId(categoryId))).thenReturn(Optional.of(category));

      // When
      final Page<Product> result = target.findAll(0, 20);

      // Then
      assertThat(result.content()).hasSize(2);
      assertThat(result.totalElements()).isEqualTo(2L);
      assertThat(result.content().get(0).getAverageRating()).isEqualTo(4);
      assertThat(result.content().get(1).getAverageRating()).isZero();
      verify(jpaProductRepository).findAll(any(Pageable.class));
      verify(jpaProductRepository).findAverageRatingsByProductIds(
          List.of(productEntityId1.getValue(), productEntityId2.getValue()));
      verify(categoryRepository, times(2)).findById(new EntityId(categoryId));
    }

    @Test
    void when_noProductsExist_then_returnsEmptyPage() {
      // Given
      final PageImpl<ProductEntity> entityPage = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);

      when(jpaProductRepository.findAll(any(Pageable.class))).thenReturn(entityPage);

      // When
      final Page<Product> result = target.findAll(0, 20);

      // Then
      assertThat(result.content()).isEmpty();
      verify(jpaProductRepository).findAll(any(Pageable.class));
      verify(jpaProductRepository, never()).findAverageRatingsByProductIds(anyList());
      verify(categoryRepository, never()).findById(any());
    }

    @Test
    void when_offsetExceedsIntegerMax_then_returnsEmptyPageWithTotals() {
      // Given
      when(jpaProductRepository.count()).thenReturn(5L);

      // When
      final Page<Product> result = target.findAll(Integer.MAX_VALUE, 2);

      // Then
      assertThat(result.content()).isEmpty();
      assertThat(result.totalElements()).isEqualTo(5L);
      assertThat(result.totalPages()).isEqualTo(3);
      verify(jpaProductRepository).count();
      verify(jpaProductRepository, never()).findAll(any(Pageable.class));
      verify(jpaProductRepository, never()).findAverageRatingsByProductIds(anyList());
    }
  }

  @Nested
  @DisplayName("paged product detail reads")
  class PagedProductDetailReads {

    @Test
    void findAllProductDetailsByUserId_then_returnsAverageRatingAndNoReviews() {
      // Given
      final UUID userId = UUID.randomUUID();
      final UUID productId1 = UUID.randomUUID();
      final UUID productId2 = UUID.randomUUID();
      final ProductEntity productEntity1 = createValidProductEntity(productId1, "Product 1", "Brand 1");
      final ProductEntity productEntity2 = createValidProductEntity(productId2, "Product 2", "Brand 2");

      final PageImpl<ProductEntity> entityPage = new PageImpl<>(
          List.of(productEntity1, productEntity2), PageRequest.of(0, 20), 2);

      when(jpaProductRepository.findByUserIdPaged(eq(userId), any(Pageable.class))).thenReturn(entityPage);
      when(categoryRepository.findById(any(EntityId.class))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findAverageRatingsByProductIds(anyList()))
          .thenReturn(List.<Object[]>of(new Object[]{productId1, 5.0}));

      // When
      final Page<Product> result = target.findAllProductDetailsByUserId(userId, 0, 20);

      // Then
      assertThat(result.content()).hasSize(2);

      final Product first = result.content().get(0);
      assertThat(first.getReviews()).isEmpty();
      assertThat(first.getUserRelations()).isEmpty();
      assertThat(first.getAverageRating()).isEqualTo(5);

      final Product second = result.content().get(1);
      assertThat(second.getReviews()).isEmpty();
      assertThat(second.getUserRelations()).isEmpty();
      assertThat(second.getAverageRating()).isZero();

      verify(jpaProductRepository).findByUserIdPaged(eq(userId), any(Pageable.class));
      verify(jpaProductRepository).findAverageRatingsByProductIds(List.of(productId1, productId2));
      verify(productUserRepository, never()).findByProductId(any(UUID.class));
    }

    @Test
    void searchProductDetailsByNameOrBrand_then_returnsAverageRatingAndNoReviews() {
      // Given
      final String term = "serum";
      final UUID productId = UUID.randomUUID();
      final ProductEntity productEntity = createValidProductEntity(productId, "Serum", "BrandY");

      final PageImpl<ProductEntity> entityPage = new PageImpl<>(List.of(productEntity), PageRequest.of(0, 20), 1);

      when(jpaProductRepository.searchByNameOrBrandPaged(eq(term), any(Pageable.class))).thenReturn(entityPage);
      when(categoryRepository.findById(any(EntityId.class))).thenReturn(Optional.of(category));
      when(jpaProductRepository.findAverageRatingsByProductIds(anyList())).thenReturn(List.of());

      // When
      final Page<Product> result = target.searchProductDetailsByNameOrBrand(term, 0, 20);

      // Then
      assertThat(result.content()).hasSize(1);
      final Product product = result.content().get(0);
      assertThat(product.getReviews()).isEmpty();
      assertThat(product.getUserRelations()).isEmpty();

      verify(jpaProductRepository).searchByNameOrBrandPaged(eq(term), any(Pageable.class));
      verify(productUserRepository, never()).findByProductId(any(UUID.class));
    }

    @Test
    void when_categoryNotFound_then_throwsCategoryNotFoundException() {
      // Given
      final UUID userId = UUID.randomUUID();
      final UUID productId = UUID.randomUUID();
      final ProductEntity productEntity = createValidProductEntity(productId, "Product", "Brand");

      final PageImpl<ProductEntity> entityPage = new PageImpl<>(List.of(productEntity), PageRequest.of(0, 20), 1);

      when(jpaProductRepository.findByUserIdPaged(eq(userId), any(Pageable.class))).thenReturn(entityPage);
      when(jpaProductRepository.findAverageRatingsByProductIds(anyList())).thenReturn(List.of());
      when(categoryRepository.findById(any(EntityId.class))).thenReturn(Optional.empty());

      // When / Then
      assertThatThrownBy(() -> target.findAllProductDetailsByUserId(userId, 0, 20))
          .isInstanceOf(CategoryNotFoundException.class)
          .hasMessageContaining("Category not found for product: " + productId);

      verify(jpaProductRepository).findAverageRatingsByProductIds(anyList());
    }

    @Test
    void when_userReadOffsetExceedsIntegerMax_then_returnsEmptyPageWithTotals() {
      // Given
      final UUID userId = UUID.randomUUID();
      when(jpaProductRepository.countByUserId(userId)).thenReturn(10L);

      // When
      final Page<Product> result = target.findAllProductDetailsByUserId(userId, Integer.MAX_VALUE, 2);

      // Then
      assertThat(result.content()).isEmpty();
      assertThat(result.totalElements()).isEqualTo(10L);
      assertThat(result.totalPages()).isEqualTo(5);
      verify(jpaProductRepository).countByUserId(userId);
      verify(jpaProductRepository, never()).findByUserIdPaged(any(), any());
      verify(jpaProductRepository, never()).findAverageRatingsByProductIds(anyList());
    }

    @Test
    void when_searchOffsetExceedsIntegerMax_then_returnsEmptyPageWithTotals() {
      // Given
      final String term = "serum";
      when(jpaProductRepository.countByNameOrBrand(term)).thenReturn(0L);

      // When
      final Page<Product> result = target.searchProductDetailsByNameOrBrand(term, Integer.MAX_VALUE, 2);

      // Then
      assertThat(result.content()).isEmpty();
      assertThat(result.totalElements()).isZero();
      verify(jpaProductRepository).countByNameOrBrand(term);
      verify(jpaProductRepository, never()).searchByNameOrBrandPaged(any(), any());
      verify(jpaProductRepository, never()).findAverageRatingsByProductIds(anyList());
    }
  }
}