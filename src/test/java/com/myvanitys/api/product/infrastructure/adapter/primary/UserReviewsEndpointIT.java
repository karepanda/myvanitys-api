package com.myvanitys.api.product.infrastructure.adapter.primary;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.crypto.SecretKey;

import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.adapter.secondary.CategoryRepositoryAdapter;
import com.myvanitys.api.product.infrastructure.adapter.secondary.ProductRepositoryAdapter;
import com.myvanitys.api.product.infrastructure.adapter.secondary.ProductUserRepositoryAdapter;
import com.myvanitys.api.product.infrastructure.adapter.secondary.ReviewRepositoryAdapter;
import io.jsonwebtoken.Jwts;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
@Transactional
class UserReviewsEndpointIT extends AbstractIntegrationTest {

  private static final String ENDPOINT = "/api/v1/users/me/reviews";
  private static final String ACCEPT_LANGUAGE = "en-US";
  private static final String USER_AGENT = "Mozilla/5.0 (Test)";

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private Key jwtSigningKey;

  @Autowired
  private CategoryRepositoryAdapter categoryRepositoryAdapter;

  @Autowired
  private ProductRepositoryAdapter productRepositoryAdapter;

  @Autowired
  private ProductUserRepositoryAdapter productUserRepositoryAdapter;

  @Autowired
  private ReviewRepositoryAdapter reviewRepositoryAdapter;

  @PersistenceContext
  private EntityManager entityManager;

  private UUID requestId;
  private UUID flowId;

  @BeforeEach
  void setUp() {
    requestId = UUID.randomUUID();
    flowId = UUID.randomUUID();
  }

  @Test
  void shouldReturnOnlyAuthenticatedUsersReviewsNewestFirst() throws Exception {
    // Given
    UUID userA = UUID.randomUUID();
    UUID userB = UUID.randomUUID();
    Category category = seededCategory();

    Product productAOld = persistProduct(category, "A old product", "Brand A", "#111111");
    Product productANew = persistProduct(category, "A new product", "Brand B", "#222222");
    Product productB = persistProduct(category, "B product", "Brand C", "#333333");

    Review reviewAOld = persistReview(productAOld, userA, 3, "A old review",
        Instant.parse("2025-01-01T00:00:00Z"));
    Review reviewANew = persistReview(productANew, userA, 5, "A new review",
        Instant.parse("2025-01-03T00:00:00Z"));
    Review reviewB = persistReview(productB, userB, 4, "B review",
        Instant.parse("2025-01-02T00:00:00Z"));

    flushAndClear();

    // When / Then
    mockMvc.perform(authorisedGet(bearerToken(userA)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(jsonPath("$.content[*].id", contains(
            reviewANew.getId().getValue().toString(),
            reviewAOld.getId().getValue().toString())))
        .andExpect(jsonPath("$.content[0].rating").value(5))
        .andExpect(jsonPath("$.content[0].comment").value("A new review"))
        .andExpect(jsonPath("$.content[0].productId").value(productANew.getId().getValue().toString()))
        .andExpect(jsonPath("$.content[0].productName").value("A new product"))
        .andExpect(jsonPath("$.content[0].productBrand").value("Brand B"))
        .andExpect(jsonPath("$.content[0].productImageUrl").value(nullValue()))
        .andExpect(jsonPath("$.content[0].userId").doesNotExist())
        .andExpect(jsonPath("$.content[*].id", not(
            hasItem(reviewB.getId().getValue().toString()))))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(1));
  }

  @Test
  void shouldReturnEmptyPageWhenUserHasNoReviews() throws Exception {
    // Given
    UUID user = UUID.randomUUID();

    // When / Then
    mockMvc.perform(authorisedGet(bearerToken(user)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(0))
        .andExpect(jsonPath("$.totalPages").value(0));
  }

  @Test
  void shouldReturnBadRequestForInvalidPagination() throws Exception {
    String token = bearerToken(UUID.randomUUID());

    mockMvc.perform(authorisedGet(token).param("page", "-1"))
        .andExpect(status().isBadRequest());

    mockMvc.perform(authorisedGet(token).param("size", "0"))
        .andExpect(status().isBadRequest());

    mockMvc.perform(authorisedGet(token).param("size", "101"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void shouldReturnUnauthorizedWithoutValidToken() throws Exception {
    mockMvc.perform(get(ENDPOINT)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header(HttpHeaders.ACCEPT_LANGUAGE, ACCEPT_LANGUAGE)
            .header(HttpHeaders.USER_AGENT, USER_AGENT))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.type").value("https://api.myvanitys.com/problems/unauthorized"));

    mockMvc.perform(authorisedGet("Bearer invalid-token"))
        .andExpect(status().isUnauthorized());
  }

  private Category seededCategory() {
    return categoryRepositoryAdapter.findByName("Face")
        .orElseThrow(() -> new IllegalStateException("Flyway seed category not found"));
  }

  private Product persistProduct(Category category, String name, String brand, String colorHex) {
    return productRepositoryAdapter.save(Product.reconstruct(
        EntityId.newId(), name, brand, category, colorHex, List.of(), Set.of()));
  }

  private Review persistReview(Product product, UUID userId, int rating, String comment,
      Instant createdAt) {
    EntityId userEntityId = new EntityId(userId);
    productUserRepositoryAdapter.saveProductUserRelationship(product.getId(), userEntityId);
    ProductUserRelation relation = productUserRepositoryAdapter
        .findByProductIdAndUserId(product.getId().getValue(), userId)
        .orElseThrow(() -> new IllegalStateException("Relation was not persisted"));

    Review review = Review.createWithExistingId(
        EntityId.newId(),
        relation.getId(),
        ReviewDetails.of(rating, comment, createdAt, createdAt, null));
    return reviewRepositoryAdapter.save(review);
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }

  private MockHttpServletRequestBuilder authorisedGet(String authorization) {
    return get(ENDPOINT)
        .header(HttpHeaders.AUTHORIZATION, authorization)
        .header("X-Request-ID", requestId.toString())
        .header("X-Flow-ID", flowId.toString())
        .header(HttpHeaders.ACCEPT_LANGUAGE, ACCEPT_LANGUAGE)
        .header(HttpHeaders.USER_AGENT, USER_AGENT);
  }

  private String bearerToken(UUID userId) {
    String token = Jwts.builder()
        .subject(userId.toString())
        .expiration(Date.from(Instant.now().plusSeconds(300)))
        .signWith((SecretKey) jwtSigningKey)
        .compact();
    return "Bearer " + token;
  }
}
