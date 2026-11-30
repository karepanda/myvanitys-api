package com.myvanitys.api.product.infrastructure.adapter.primary;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;
import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.model.v1.AddReviewRequest;
import com.myvanitys.api.model.v1.CategoryResponse;
import com.myvanitys.api.model.v1.CreateProductRequest;
import com.myvanitys.api.model.v1.ProductPageResponse;
import com.myvanitys.api.model.v1.ProductResponse;
import com.myvanitys.api.model.v1.ReviewPageResponse;
import com.myvanitys.api.model.v1.ReviewResponse;
import com.myvanitys.api.product.application.command.AddProductToMyVanityCommand;
import com.myvanitys.api.product.application.command.AddReviewToProductCommand;
import com.myvanitys.api.product.application.command.CreateProductCommand;
import com.myvanitys.api.product.application.command.DeleteProductFromUserVanityCommand;
import com.myvanitys.api.product.application.port.primary.AddProductToMyVanityUseCase;
import com.myvanitys.api.product.application.port.primary.CreateProductUseCase;
import com.myvanitys.api.product.application.port.primary.DeleteProductFromUserVanityUseCase;
import com.myvanitys.api.product.application.port.primary.FindCategoriesUseCase;
import com.myvanitys.api.product.application.port.primary.FindProductAllUseCase;
import com.myvanitys.api.product.application.port.primary.FindProductReviewsUseCase;
import com.myvanitys.api.product.application.port.primary.FindProductUserUseCase;
import com.myvanitys.api.product.application.query.FindProductUserQuery;
import com.myvanitys.api.product.application.usecase.AddReviewToProduct;
import com.myvanitys.api.product.application.usecase.FindProductByTerm;
import com.myvanitys.api.product.domain.exception.ProductAlreadyInVanityException;
import com.myvanitys.api.product.domain.exception.ProductNotFoundException;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.CategoryCode;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.adapter.primary.mapper.ProductResponseMapper;
import com.myvanitys.api.auth.infrastructure.security.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductControllerTestIT extends AbstractIntegrationTest {

  @TestConfiguration
  @Profile("test")
  static class TestConfig {

    @Bean
    @Primary
    public CreateProductUseCase createProductUseCaseTest() {
      return mock(CreateProductUseCase.class);
    }

    @Bean
    @Primary
    public FindProductUserUseCase findProductUserUseCaseTest() {
      return mock(FindProductUserUseCase.class);
    }

    @Bean
    @Primary
    public ProductResponseMapper productResponseMapperTest() {
      return mock(ProductResponseMapper.class);
    }

    @Bean
    @Primary
    public AddReviewToProduct addReviewToProductTest() {
      return mock(AddReviewToProduct.class);
    }

    @Bean
    @Primary
    public TokenService tokenServiceTest() {
      return mock(TokenService.class);
    }

    @Bean
    @Primary
    public FindProductByTerm findProductByTermTest() {
      return mock(FindProductByTerm.class);
    }

    @Bean
    @Primary
    public FindProductAllUseCase findProductAllUseCaseTest() {
      return mock(FindProductAllUseCase.class);
    }

    @Bean
    @Primary
    public FindProductReviewsUseCase findProductReviewsUseCaseTest() {
      return mock(FindProductReviewsUseCase.class);
    }

    @Bean
    @Primary
    public AddProductToMyVanityUseCase addProductToMyVanityUseCaseTest() {
      return mock(AddProductToMyVanityUseCase.class);
    }

    @Bean
    @Primary
    public DeleteProductFromUserVanityUseCase deleteProductFromUserVanityUseCaseTest() {
      return mock(DeleteProductFromUserVanityUseCase.class);
    }

    @Bean
    @Primary
    public FindCategoriesUseCase findCategoriesUseCaseTest() {
      return mock(FindCategoriesUseCase.class);
    }
  }

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private CreateProductUseCase createProductUseCase;

  @Autowired
  private FindProductUserUseCase findProductUserUseCase;

  @Autowired
  private ProductResponseMapper productResponseMapper;

  @Autowired
  private AddReviewToProduct addReviewToProduct;

  @Autowired
  private TokenService tokenService;

  @Autowired
  private FindProductByTerm findProductByTerm;

  @Autowired
  private FindProductAllUseCase findProductAllUseCase;

  @Autowired
  private FindProductReviewsUseCase findProductReviewsUseCase;

  @Autowired
  private AddProductToMyVanityUseCase addProductToMyVanityUseCase;

  @Autowired
  private DeleteProductFromUserVanityUseCase deleteProductFromUserVanityUseCase;

  @Autowired
  private FindCategoriesUseCase findCategoriesUseCase;

  @BeforeEach
  void setUp() {
    reset(findProductUserUseCase, productResponseMapper, findProductByTerm, findProductAllUseCase, createProductUseCase, tokenService,
        addReviewToProduct, addProductToMyVanityUseCase, deleteProductFromUserVanityUseCase, findCategoriesUseCase,
        findProductReviewsUseCase);
  }

  private static final String ACCEPT_LANGUAGE = "en-US";

  private static final String USER_AGENT = "Mozilla/5.0 (Test)";

  @Test
  void shouldRateLimitAuthenticatedReadsAfterJwtAuthenticationAndExposeCorsHeaders() throws Exception {
    UUID userId = UUID.randomUUID();
    String authorization = "Bearer valid-rate-limit-token";
    String origin = "http://localhost:5173";
    List<Category> categories = List.of();
    List<CategoryResponse> responses = List.of();

    when(tokenService.extractUserId(authorization)).thenReturn(userId);
    when(findCategoriesUseCase.query()).thenReturn(categories);
    when(productResponseMapper.toCategoryResponseList(categories)).thenReturn(responses);

    for (int requestNumber = 1; requestNumber <= 120; requestNumber++) {
      mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/categories")
              .header(HttpHeaders.AUTHORIZATION, authorization)
              .header(HttpHeaders.ORIGIN, origin)
              .header("X-Request-ID", UUID.randomUUID().toString())
              .header("X-Flow-ID", UUID.randomUUID().toString())
              .header(HttpHeaders.ACCEPT_LANGUAGE, ACCEPT_LANGUAGE)
              .header(HttpHeaders.USER_AGENT, USER_AGENT))
          .andExpect(status().isOk());
    }

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/categories")
            .header(HttpHeaders.AUTHORIZATION, authorization)
            .header(HttpHeaders.ORIGIN, origin)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header(HttpHeaders.ACCEPT_LANGUAGE, ACCEPT_LANGUAGE)
            .header(HttpHeaders.USER_AGENT, USER_AGENT))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin))
        .andExpect(header().string(
            HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
            containsString(HttpHeaders.RETRY_AFTER)
        ))
        .andExpect(jsonPath("$.status").value(429));

    verify(tokenService, times(121)).extractUserId(authorization);
    verify(findCategoriesUseCase, times(120)).query();
  }

  @Test
  void shouldFindProductsByUserId() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    String acceptLanguage = "en-US";
    String userAgent = "Mozilla/5.0 (Test)";

    EntityId entityId = new EntityId(userId);

    Category category = new Category(new EntityId(UUID.randomUUID()), "Test Category", CategoryCode.FACE);
    Category category2 = new Category(new EntityId(UUID.randomUUID()), "Test Category2", CategoryCode.EYES);

    EntityId productId1 = new EntityId(UUID.randomUUID());
    EntityId productId2 = new EntityId(UUID.randomUUID());

    Set<ProductUserRelation> relations1 = new HashSet<>();
    relations1.add(ProductUserRelation.create(productId1, entityId));

    Set<ProductUserRelation> relations2 = new HashSet<>();
    relations2.add(ProductUserRelation.create(productId2, entityId));

    // Use factory methods to create products
    List<Product> domainProducts = Arrays.asList(
        Product.reconstruct(
            productId1,
            "Product 1",
            "Brand 1",
            category,
            "#FF0000",
            new ArrayList<>(),
            relations1
        ),
        Product.reconstruct(
            productId2,
            "Product 2",
            "Brand 2",
            category2,
            "#00FF00",
            new ArrayList<>(),
            relations2
        )
    );

    List<ProductResponse> responseProducts = Arrays.asList(
        new ProductResponse()
            .id(domainProducts.get(0).getId().getValue())
            .name(domainProducts.get(0).getName())
            .brand(domainProducts.get(0).getBrand())
            .colorHex(domainProducts.get(0).getColorHex()),
        new ProductResponse()
            .id(domainProducts.get(1).getId().getValue())
            .name(domainProducts.get(1).getName())
            .brand(domainProducts.get(1).getBrand())
            .colorHex(domainProducts.get(1).getColorHex())
    );

    Page<Product> domainPage = new Page<>(domainProducts, 0, 20, 2, 1);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(responseProducts)
        .page(0)
        .size(20)
        .totalElements(2L)
        .totalPages(1);

    when(findProductUserUseCase.query(any(FindProductUserQuery.class))).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);
    when(tokenService.extractUserId(anyString())).thenReturn(userId);

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", userId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", acceptLanguage)
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer 4/P7q7W91"))

        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(1))
        .andExpect(jsonPath("$.content[0].name").value("Product 1"))
        .andExpect(jsonPath("$.content[0].brand").value("Brand 1"))
        .andExpect(jsonPath("$.content[0].colorHex").value("#FF0000"))
        .andExpect(jsonPath("$.content[1].name").value("Product 2"))
        .andExpect(jsonPath("$.content[1].brand").value("Brand 2"))
        .andExpect(jsonPath("$.content[1].colorHex").value("#00FF00"));

    verify(findProductUserUseCase).query(any(FindProductUserQuery.class));
  }

  @Test
  void shouldReturnBadRequestWhenHeadersAreMissing() throws Exception {
    // Given
    UUID userId = UUID.randomUUID();
    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .colorHex("#FF5733");

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .content(new ObjectMapper().writeValueAsString(request)))
        .andExpect(status().isBadRequest());

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", userId)
            .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  void shouldReturnInternalServerErrorWhenFindProductsUserCaseFails() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();

    when(findProductUserUseCase.query(any(FindProductUserQuery.class)))
        .thenThrow(new RuntimeException("Internal service error"));
    when(tokenService.extractUserId(anyString())).thenReturn(userId);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", userId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isInternalServerError());
  }

  @Test
  void shouldReturnEmptyListWhenUserHasNoProducts() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();

    Page<Product> domainPage = new Page<>(Collections.emptyList(), 0, 20, 0, 0);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(Collections.emptyList())
        .page(0)
        .size(20)
        .totalElements(0L)
        .totalPages(0);

    when(findProductUserUseCase.query(any(FindProductUserQuery.class)))
        .thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage))
        .thenReturn(pageResponse);
    when(tokenService.extractUserId(anyString())).thenReturn(userId);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", userId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));
  }

  @Test
  void shouldAddReviewToProduct() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    String acceptLanguage = "en-US";
    String userAgent = "Mozilla/5.0 (Test)";

    System.out.println("Test userId: " + userId);

    EntityId entityId = new EntityId(userId);
    System.out.println("EntityId value: " + entityId.getValue());

    Category category = new Category(new EntityId(UUID.randomUUID()), "Test Category", CategoryCode.FACE);

    EntityId productId = new EntityId(UUID.randomUUID());
    EntityId reviewId = new EntityId(UUID.randomUUID());

    AddReviewRequest request = new AddReviewRequest()
        .rating(5)
        .comment("Great product");
    
    ProductUserRelation relation = ProductUserRelation.create(productId, entityId);
    Set<ProductUserRelation> relations = new HashSet<>();
    relations.add(relation);

    Review review = Review.createWithExistingId(reviewId, relation.getId(), ReviewDetails.create(5, "Great product"));
    List<Review> reviews = new ArrayList<>();
    reviews.add(review);

    Product updatedProduct = Product.reconstruct(
        productId,
        "Product 1",
        "Brand 1",
        category,
        "#FF0000",
        reviews,
        relations
    );

    ProductResponse expectedResponse = new ProductResponse()
        .id(productId.getValue())
        .name("Product 1")
        .brand("Brand 1")
        .colorHex("#FF0000")
        .averageRating(5.0f);

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(addReviewToProduct.execute(any(AddReviewToProductCommand.class))).thenReturn(updatedProduct);
    when(productResponseMapper.toResponse(updatedProduct)).thenReturn(expectedResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", acceptLanguage)
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(new ObjectMapper().writeValueAsString(request)))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.id").value(productId.getValue().toString()))
        .andExpect(jsonPath("$.name").value("Product 1"))
        .andExpect(jsonPath("$.brand").value("Brand 1"))
        .andExpect(jsonPath("$.colorHex").value("#FF0000"))
        .andExpect(jsonPath("$.averageRating").value(5));

    verify(addReviewToProduct).execute(any(AddReviewToProductCommand.class));
    verify(productResponseMapper).toResponse(updatedProduct);

  }

  @Test
  void shouldAddProductToUserVanity() throws Exception {
    // Given
    UUID productId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    String acceptLanguage = "en-US";
    String userAgent = "Mozilla/5.0 (Test)";

    EntityId entityUserId = new EntityId(userId);
    EntityId entityProductId = new EntityId(productId);

    Category category = new Category(new EntityId(UUID.randomUUID()), "Test Category", CategoryCode.FACE);

    Set<ProductUserRelation> relations = new HashSet<>();
    relations.add(ProductUserRelation.create(entityProductId, entityUserId));

    List<Review> reviews = new ArrayList<>();

    Product addedProduct = Product.reconstruct(
        entityProductId,
        "Product 1",
        "Brand 1",
        category,
        "#FF0000",
        reviews,
        relations
    );

    ProductResponse expectedResponse = new ProductResponse()
        .id(productId)
        .name("Product 1")
        .brand("Brand 1")
        .colorHex("#FF0000")
        .averageRating(0.0f);

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(addProductToMyVanityUseCase.execute(any(AddProductToMyVanityCommand.class))).thenReturn(addedProduct);
    when(productResponseMapper.toResponse(addedProduct)).thenReturn(expectedResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/add-to-vanity", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", acceptLanguage)
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(productId.toString()))
        .andExpect(jsonPath("$.name").value("Product 1"))
        .andExpect(jsonPath("$.brand").value("Brand 1"))
        .andExpect(jsonPath("$.colorHex").value("#FF0000"))
        .andExpect(jsonPath("$.averageRating").value(0.0));

    verify(addProductToMyVanityUseCase).execute(argThat(command ->
        command.productId().equals(entityProductId.getValue()) &&
            command.userId().equals(entityUserId.getValue())
    ));
    verify(productResponseMapper).toResponse(addedProduct);
  }

  @Test
  void shouldReturnConflictWhenAddingProductAlreadyInVanity() throws Exception {
    // Given
    UUID productId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(addProductToMyVanityUseCase.execute(any(AddProductToMyVanityCommand.class)))
        .thenThrow(new ProductAlreadyInVanityException("Product is already associated with the user"));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/add-to-vanity", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturnNotFoundWhenAddingProductThatDoesNotExist() throws Exception {
    // Given
    UUID productId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(addProductToMyVanityUseCase.execute(any(AddProductToMyVanityCommand.class)))
        .thenThrow(new ProductNotFoundException("Product does not exist"));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/add-to-vanity", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturnProductsBySearchTerm() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    final String searchTerm = "makeup";

    EntityId productId1 = new EntityId(UUID.randomUUID());
    EntityId productId2 = new EntityId(UUID.randomUUID());
    Category category = new Category(new EntityId(UUID.randomUUID()), "Test Category", CategoryCode.FACE);

    List<Product> domainProducts = List.of(
        Product.reconstruct(
            productId1,
            "Makeup palette",
            "Brand X",
            category,
            "#FF0000",
            new ArrayList<>(),
            new HashSet<>()
        ),
        Product.reconstruct(
            productId2,
            "Lipstick",
            "Makeup Brand",
            category,
            "#00FF00",
            new ArrayList<>(),
            new HashSet<>()
        )
    );

    List<ProductResponse> responseProducts = List.of(
        new ProductResponse()
            .id(productId1.getValue())
            .name("Makeup palette")
            .brand("Brand X")
            .colorHex("#FF0000")
            .averageRating(0.0f),
        new ProductResponse()
            .id(productId2.getValue())
            .name("Lipstick")
            .brand("Makeup Brand")
            .colorHex("#00FF00")
            .averageRating(0.0f)
    );

    Page<Product> domainPage = new Page<>(domainProducts, 0, 20, 2, 1);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(responseProducts)
        .page(0)
        .size(20)
        .totalElements(2L)
        .totalPages(1);

    when(findProductByTerm.query(searchTerm, 0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", searchTerm)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(jsonPath("$.content[0].name").value("Makeup palette"))
        .andExpect(jsonPath("$.content[0].brand").value("Brand X"))
        .andExpect(jsonPath("$.content[1].name").value("Lipstick"))
        .andExpect(jsonPath("$.content[1].brand").value("Makeup Brand"));

    verify(findProductByTerm).query(searchTerm, 0, 20);
    verify(productResponseMapper).toProductPageResponse(domainPage);
    verifyNoMoreInteractions(findProductByTerm, productResponseMapper);
  }

  @Test
  void whenProductsBySearchTermShouldReturnEmptyList() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    final String searchTerm = "Makeup";

    Page<Product> domainPage = new Page<>(Collections.emptyList(), 0, 20, 0, 0);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(Collections.emptyList())
        .page(0)
        .size(20)
        .totalElements(0L)
        .totalPages(0);

    when(findProductByTerm.query(searchTerm, 0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", searchTerm)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));

    verify(findProductByTerm).query(searchTerm, 0, 20);
    verify(productResponseMapper).toProductPageResponse(domainPage);
    verifyNoMoreInteractions(findProductByTerm, productResponseMapper);

  }

  @Test
  void shouldGetAllProductsWithCollectionStatus() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    EntityId productId1 = new EntityId(UUID.randomUUID());
    EntityId productId2 = new EntityId(UUID.randomUUID());
    Category category1 = new Category(new EntityId(UUID.randomUUID()), "Category 1", CategoryCode.FACE);
    Category category2 = new Category(new EntityId(UUID.randomUUID()), "Category 2", CategoryCode.EYES);

    List<Product> domainProducts = List.of(
        Product.reconstruct(
            productId1,
            "Product 1",
            "Brand 1",
            category1,
            "#FF0000",
            new ArrayList<>(),
            new HashSet<>()
        ),
        Product.reconstruct(
            productId2,
            "Product 2",
            "Brand 2",
            category2,
            "#00FF00",
            new ArrayList<>(),
            new HashSet<>()
        )
    );

    List<ProductResponse> responseProducts = List.of(
        new ProductResponse()
            .id(productId1.getValue())
            .name("Product 1")
            .brand("Brand 1")
            .colorHex("#FF0000")
            .averageRating(0.0f),
        new ProductResponse()
            .id(productId2.getValue())
            .name("Product 2")
            .brand("Brand 2")
            .colorHex("#00FF00")
            .averageRating(0.0f)
    );

    Page<Product> domainPage = new Page<>(domainProducts, 0, 20, 2, 1);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(responseProducts)
        .page(0)
        .size(20)
        .totalElements(2L)
        .totalPages(1);

    when(findProductAllUseCase.query(0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(jsonPath("$.content[0].id").value(productId1.getValue().toString()))
        .andExpect(jsonPath("$.content[0].name").value("Product 1"))
        .andExpect(jsonPath("$.content[0].brand").value("Brand 1"))
        .andExpect(jsonPath("$.content[0].colorHex").value("#FF0000"))
        .andExpect(jsonPath("$.content[1].id").value(productId2.getValue().toString()))
        .andExpect(jsonPath("$.content[1].name").value("Product 2"))
        .andExpect(jsonPath("$.content[1].brand").value("Brand 2"))
        .andExpect(jsonPath("$.content[1].colorHex").value("#00FF00"));

    verify(findProductAllUseCase).query(0, 20);
    verify(productResponseMapper).toProductPageResponse(domainPage);
    verifyNoMoreInteractions(findProductAllUseCase, productResponseMapper);
  }

  @Test
  void shouldReturnEmptyListWhenNoProductsExist() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    when(findProductAllUseCase.query(0, 20)).thenReturn(new Page<>(Collections.emptyList(), 0, 20, 0, 0));
    when(productResponseMapper.toProductPageResponse(any())).thenReturn(new ProductPageResponse()
        .content(Collections.emptyList()).page(0).size(20).totalElements(0L).totalPages(0));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));

    verify(findProductAllUseCase).query(0, 20);
    verify(productResponseMapper).toProductPageResponse(any());
    verifyNoMoreInteractions(findProductAllUseCase, productResponseMapper);
  }

  @Test
  void shouldReturnInternalServerErrorWhenFindAllProductsUseCaseFails() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    when(findProductAllUseCase.query(0, 20)).thenThrow(new RuntimeException("Database connection error"));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isInternalServerError());

    verify(findProductAllUseCase).query(0, 20);
    verifyNoMoreInteractions(findProductAllUseCase, productResponseMapper);
  }

  @Test
  void shouldReturnBadRequestWhenRequiredHeadersAreMissingForGetAllProducts() throws Exception {
    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  void shouldGetProductCategories() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();

    EntityId faceId = new EntityId(UUID.randomUUID());
    EntityId eyesId = new EntityId(UUID.randomUUID());
    Category face = new Category(faceId, "Face", CategoryCode.FACE);
    Category eyes = new Category(eyesId, "Eyes", CategoryCode.EYES);
    List<Category> domainCategories = List.of(face, eyes);

    List<CategoryResponse> responseCategories = List.of(
        new CategoryResponse()
            .id(faceId.getValue())
            .name("Face")
            .code(CategoryResponse.CodeEnum.FACE),
        new CategoryResponse()
            .id(eyesId.getValue())
            .name("Eyes")
            .code(CategoryResponse.CodeEnum.EYES)
    );

    when(findCategoriesUseCase.query()).thenReturn(domainCategories);
    when(productResponseMapper.toCategoryResponseList(domainCategories)).thenReturn(responseCategories);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/categories")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[0].id").value(faceId.getValue().toString()))
        .andExpect(jsonPath("$[0].name").value("Face"))
        .andExpect(jsonPath("$[0].code").value("FACE"))
        .andExpect(jsonPath("$[1].id").value(eyesId.getValue().toString()))
        .andExpect(jsonPath("$[1].name").value("Eyes"))
        .andExpect(jsonPath("$[1].code").value("EYES"));

    verify(findCategoriesUseCase).query();
    verify(productResponseMapper).toCategoryResponseList(domainCategories);
    verifyNoMoreInteractions(findCategoriesUseCase, productResponseMapper);
  }

  @Test
  void shouldReturnBadRequestWhenRequiredHeadersAreMissingForCategories() throws Exception {
    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/categories")
            .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  void shouldCreateProduct() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();

    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .categoryId(categoryId)
        .colorHex("#FF5733");

    EntityId productId = new EntityId(UUID.randomUUID());
    EntityId categoryEntityId = new EntityId(categoryId);
    Category category = new Category(categoryEntityId, "Test Category", CategoryCode.FACE);

    Product createdProduct = Product.reconstruct(
        productId,
        "Test Product",
        "Test Brand",
        category,
        "#FF5733",
        new ArrayList<>(),
        new HashSet<>()
    );

    ProductResponse expectedResponse = new ProductResponse()
        .id(productId.getValue())
        .name("Test Product")
        .brand("Test Brand")
        .colorHex("#FF5733")
        .averageRating(0.0f);

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(createProductUseCase.execute(any(CreateProductCommand.class))).thenReturn(createdProduct);
    when(productResponseMapper.toResponse(createdProduct)).thenReturn(expectedResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(new ObjectMapper().writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(productId.getValue().toString()))
        .andExpect(jsonPath("$.name").value("Test Product"))
        .andExpect(jsonPath("$.brand").value("Test Brand"))
        .andExpect(jsonPath("$.colorHex").value("#FF5733"))
        .andExpect(jsonPath("$.averageRating").value(0.0));

    verify(tokenService).extractUserId(anyString());
    verify(createProductUseCase).execute(any(CreateProductCommand.class));
    verify(productResponseMapper).toResponse(createdProduct);
  }

  @Test
  void shouldReturnInternalServerErrorWhenCreateProductUseCaseFails() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();

    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .categoryId(categoryId)
        .colorHex("#FF5733");

    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    when(createProductUseCase.execute(any(CreateProductCommand.class)))
        .thenThrow(new RuntimeException("Database connection error"));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(new ObjectMapper().writeValueAsString(request)))
        .andExpect(status().isInternalServerError());

    verify(tokenService).extractUserId(anyString());
    verify(createProductUseCase).execute(any(CreateProductCommand.class));
    verifyNoMoreInteractions(productResponseMapper);
  }

  @Test
  void shouldDeleteProductFromUserVanity() throws Exception {
    // Given
    UUID productId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    String acceptLanguage = "en-US";
    String userAgent = "Mozilla/1.0 (Test)";

    // Configure mocks
    when(tokenService.extractUserId(anyString())).thenReturn(userId);
    doNothing().when(deleteProductFromUserVanityUseCase).execute(any(DeleteProductFromUserVanityCommand.class));

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.delete("/api/v1/products/{productId}", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", acceptLanguage)
            .header("User-Agent", userAgent)
            .header("Authorization", "Bearer valid-jwt-token-here"))
        .andExpect(status().isNoContent());

    // Verify that the use case was called with the correct parameters
    verify(deleteProductFromUserVanityUseCase).execute(argThat(command ->
        command.productId().equals(productId) &&
            command.userId().equals(userId)
    ));
    verify(tokenService).extractUserId(anyString());
  }

  @Test
  void shouldGetProductReviews() throws Exception {
    // Given
    UUID requestId = UUID.randomUUID();
    UUID flowId = UUID.randomUUID();
    UUID productId = UUID.randomUUID();

    Review review = Review.createWithExistingId(
        new EntityId(UUID.randomUUID()),
        new EntityId(UUID.randomUUID()),
        ReviewDetails.create(5, "Great product"));

    Page<Review> domainPage = new Page<>(List.of(review), 0, 20, 1, 1);
    ReviewPageResponse pageResponse = new ReviewPageResponse()
        .content(List.of(new ReviewResponse()
            .id(review.getId().getValue())
            .rating(5)
            .comment("Great product")))
        .page(0)
        .size(20)
        .totalElements(1L)
        .totalPages(1);

    when(findProductReviewsUseCase.query(any(EntityId.class), eq(0), eq(20))).thenReturn(domainPage);
    when(productResponseMapper.toReviewPageResponse(domainPage)).thenReturn(pageResponse);

    // When/Then
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", requestId.toString())
            .header("X-Flow-ID", flowId.toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].rating").value(5))
        .andExpect(jsonPath("$.content[0].comment").value("Great product"))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.totalPages").value(1));

    verify(findProductReviewsUseCase).query(any(EntityId.class), eq(0), eq(20));
    verify(productResponseMapper).toReviewPageResponse(domainPage);
  }

  @Test
  void shouldReturnBadRequestWhenSizeIsZero() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .param("size", "0")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductAllUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenSizeExceedsMax() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .param("size", "101")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductAllUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenPageIsNegative() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .param("page", "-1")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductAllUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenPageIsNotANumber() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .param("page", "abc")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductAllUseCase);
  }

  @Test
  void shouldReturnOkWhenSizeIsAtMax() throws Exception {
    Page<Product> domainPage = new Page<>(Collections.emptyList(), 0, 100, 0, 0);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(Collections.emptyList())
        .page(0)
        .size(100)
        .totalElements(0L)
        .totalPages(0);

    when(findProductAllUseCase.query(0, 100)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products")
            .param("size", "100")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));

    verify(findProductAllUseCase).query(0, 100);
    verify(productResponseMapper).toProductPageResponse(domainPage);
  }

  @Test
  void shouldReturnBadRequestWhenSearchSizeExceedsMax() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", "makeup")
            .param("size", "101")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductByTerm);
  }

  @Test
  void shouldReturnBadRequestWhenUserProductsPageIsNegative() throws Exception {
    UUID userId = UUID.randomUUID();
    when(tokenService.extractUserId(anyString())).thenReturn(userId);

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", userId)
            .param("page", "-1")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductUserUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenReviewsSizeIsZero() throws Exception {
    UUID productId = UUID.randomUUID();

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/{productId}/reviews", productId)
            .param("size", "0")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductReviewsUseCase);
  }

  @Test
  void shouldReturnNotFoundWhenProductReviewsForMissingProduct() throws Exception {
    UUID productId = UUID.randomUUID();
    when(findProductReviewsUseCase.query(any(EntityId.class), eq(0), eq(20)))
        .thenThrow(new ProductNotFoundException("Product not found with ID: " + productId));

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("https://api.myvanitys.com/problems/resource-not-found"))
        .andExpect(jsonPath("$.title").value("Resource Not Found"));

    verify(findProductReviewsUseCase).query(any(EntityId.class), eq(0), eq(20));
  }

  @Test
  void shouldReturnForbiddenWhenPathUserIdDiffersFromAuthenticatedUser() throws Exception {
    UUID otherUserId = UUID.randomUUID();
    UUID authenticatedUserId = UUID.randomUUID();
    when(tokenService.extractUserId(anyString())).thenReturn(authenticatedUserId);

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/users/{userId}/products", otherUserId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(findProductUserUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenReviewRatingOutOfRange() throws Exception {
    UUID productId = UUID.randomUUID();
    String ratingTooLow = new ObjectMapper().writeValueAsString(
        new AddReviewRequest().rating(0).comment("Valid comment"));
    String ratingTooHigh = new ObjectMapper().writeValueAsString(
        new AddReviewRequest().rating(6).comment("Valid comment"));

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(ratingTooLow))
        .andExpect(status().isBadRequest());

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(ratingTooHigh))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(addReviewToProduct);
  }

  @Test
  void shouldReturnBadRequestWhenReviewCommentExceedsMaxLength() throws Exception {
    UUID productId = UUID.randomUUID();
    String body = new ObjectMapper().writeValueAsString(
        new AddReviewRequest().rating(5).comment("a".repeat(501)));

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products/{productId}/reviews", productId)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(body))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(addReviewToProduct);
  }

  @Test
  void shouldReturnBadRequestWhenProductColorHexHasInvalidFormat() throws Exception {
    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .categoryId(UUID.randomUUID())
        .colorHex("red");

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(new ObjectMapper().writeValueAsString(request)))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(createProductUseCase);
  }

  @Test
  void shouldReturnBadRequestWhenSearchQueryIsTooShort() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", "a")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductByTerm);
  }

  @Test
  void shouldReturnBadRequestWhenSearchQueryIsTooLong() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", "a".repeat(101))
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductByTerm);
  }

  @Test
  void shouldReturnBadRequestWhenSearchQueryIsTooShortAfterTrimming() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", " a ")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductByTerm);
  }

  @Test
  void shouldReturnBadRequestWhenSearchQueryIsOnlyWhitespace() throws Exception {
    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", "   ")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(findProductByTerm);
  }

  @Test
  void shouldAcceptSearchQueryWhoseRawLengthExceeds100WhenTrimmedIsValid() throws Exception {
    String query = "a".repeat(100) + "  ";
    Page<Product> domainPage = new Page<>(List.of(), 0, 20, 0, 0);
    ProductPageResponse pageResponse = new ProductPageResponse()
        .content(List.of())
        .page(0)
        .size(20)
        .totalElements(0L)
        .totalPages(0);

    when(findProductByTerm.query(query, 0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(pageResponse);

    mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/products/search")
            .param("query", query)
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT))
        .andExpect(status().isOk());

    verify(findProductByTerm).query(query, 0, 20);
  }

  @Test
  void shouldReturnPayloadTooLargeWhenJsonBodyExceedsLimit() throws Exception {
    String oversizedBody = "{\"name\":\"" + "a".repeat(70 * 1024)
        + "\",\"brand\":\"Brand\",\"categoryId\":\"" + UUID.randomUUID()
        + "\",\"colorHex\":\"#FFFFFF\"}";

    mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/products")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", UUID.randomUUID().toString())
            .header("X-Flow-ID", UUID.randomUUID().toString())
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer 4/P7q7W91")
            .content(oversizedBody))
        .andExpect(status().is(413));

    verifyNoInteractions(createProductUseCase);
  }
}
