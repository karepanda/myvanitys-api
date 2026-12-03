package com.myvanitys.api.product.infrastructure.adapter.primary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.myvanitys.api.auth.infrastructure.security.AuthenticatedUserContext;
import com.myvanitys.api.common.UnauthorizedException;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.model.v1.AddReviewRequest;
import com.myvanitys.api.model.v1.CategoryResponse;
import com.myvanitys.api.model.v1.CreateProductRequest;
import com.myvanitys.api.model.v1.ProductPageResponse;
import com.myvanitys.api.model.v1.ProductResponse;
import com.myvanitys.api.model.v1.ReviewPageResponse;
import com.myvanitys.api.model.v1.UserReviewPageResponse;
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
import com.myvanitys.api.product.application.port.primary.FindUserReviewsUseCase;
import com.myvanitys.api.product.application.query.FindUserReviewsQuery;
import com.myvanitys.api.product.application.usecase.AddReviewToProduct;
import com.myvanitys.api.product.application.usecase.FindProductByTerm;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.CategoryCode;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.product.infrastructure.adapter.primary.mapper.ProductResponseMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ProductControllerTest {

  private static final UUID REQUEST_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
  private static final UUID FLOW_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
  private static final UUID AUTHENTICATED_USER_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
  private static final UUID PRODUCT_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
  private static final UUID CREATED_PRODUCT_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
  private static final UUID CATEGORY_ID = UUID.fromString("dddddddd-0000-0000-0000-000000000001");
  private static final String ACCEPT_LANGUAGE = "en-US";
  private static final String USER_AGENT = "Mozilla/5.0 (Test)";

  private FindProductUserUseCase findProductUserUseCase;
  private FindProductAllUseCase findProductAllUseCase;
  private ProductResponseMapper productResponseMapper;
  private CreateProductUseCase createProductUseCase;
  private AuthenticatedUserContext context;
  private AddReviewToProduct addReviewToProduct;
  private FindProductByTerm findProductByTerm;
  private AddProductToMyVanityUseCase addProductToMyVanityUseCase;
  private DeleteProductFromUserVanityUseCase deleteProductFromUserVanityUseCase;
  private FindCategoriesUseCase findCategoriesUseCase;
  private FindProductReviewsUseCase findProductReviewsUseCase;
  private FindUserReviewsUseCase findUserReviewsUseCase;
  private ProductController controller;

  @BeforeEach
  void setUp() {
    findProductUserUseCase = mock(FindProductUserUseCase.class);
    findProductAllUseCase = mock(FindProductAllUseCase.class);
    productResponseMapper = mock(ProductResponseMapper.class);
    createProductUseCase = mock(CreateProductUseCase.class);
    context = new AuthenticatedUserContext();
    addReviewToProduct = mock(AddReviewToProduct.class);
    findProductByTerm = mock(FindProductByTerm.class);
    addProductToMyVanityUseCase = mock(AddProductToMyVanityUseCase.class);
    deleteProductFromUserVanityUseCase = mock(DeleteProductFromUserVanityUseCase.class);
    findCategoriesUseCase = mock(FindCategoriesUseCase.class);
    findProductReviewsUseCase = mock(FindProductReviewsUseCase.class);
    findUserReviewsUseCase = mock(FindUserReviewsUseCase.class);
    controller = new ProductController(
        findProductUserUseCase,
        findProductAllUseCase,
        productResponseMapper,
        createProductUseCase,
        context,
        addReviewToProduct,
        findProductByTerm,
        addProductToMyVanityUseCase,
        deleteProductFromUserVanityUseCase,
        findCategoriesUseCase,
        findProductReviewsUseCase,
        findUserReviewsUseCase
    );
  }

  @Test
  void shouldReturn403WhenPathUserIdDoesNotMatchAuthenticatedUser() {
    UUID authenticatedUserId = UUID.randomUUID();
    UUID pathUserId = UUID.randomUUID();
    context.setUserId(authenticatedUserId);

    ResponseEntity<ProductPageResponse> response = controller.findProductsByUserId(
        pathUserId, UUID.randomUUID(), UUID.randomUUID(), "en-US", "Mozilla/5.0", 0, 20);

    assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    verify(findProductUserUseCase, never()).query(any());
  }

  @Test
  void shouldReturn200WhenPathUserIdMatchesAuthenticatedUser() {
    UUID userId = UUID.randomUUID();
    context.setUserId(userId);

    when(findProductUserUseCase.query(any())).thenReturn(new Page<>(List.of(), 0, 20, 0, 0));
    when(productResponseMapper.toProductPageResponse(any())).thenReturn(new ProductPageResponse());

    ResponseEntity<ProductPageResponse> response = controller.findProductsByUserId(
        userId, UUID.randomUUID(), UUID.randomUUID(), "en-US", "Mozilla/5.0", 0, 20);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    verify(findProductUserUseCase).query(org.mockito.ArgumentMatchers.argThat(
        query -> query.userId().getValue().equals(userId) && query.page() == 0 && query.size() == 20));
  }

  @Test
  void createProduct_shouldComposeCommandFromRequestAndAuthenticatedUser() {
    // Given
    context.setUserId(AUTHENTICATED_USER_ID);
    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .categoryId(CATEGORY_ID)
        .colorHex("#FF5733");
    Product createdProduct = mock(Product.class);
    ProductResponse expectedResponse = new ProductResponse()
        .id(CREATED_PRODUCT_ID)
        .name("Test Product")
        .brand("Test Brand")
        .colorHex("#FF5733");

    when(createProductUseCase.execute(any(CreateProductCommand.class))).thenReturn(createdProduct);
    when(productResponseMapper.toResponse(createdProduct)).thenReturn(expectedResponse);

    // When
    ResponseEntity<ProductResponse> response = controller.createProduct(
        REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, request);

    // Then
    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());

    ArgumentCaptor<CreateProductCommand> commandCaptor = ArgumentCaptor.forClass(CreateProductCommand.class);
    verify(createProductUseCase).execute(commandCaptor.capture());
    CreateProductCommand command = commandCaptor.getValue();
    assertEquals("Test Product", command.name());
    assertEquals("Test Brand", command.brand());
    assertEquals(CATEGORY_ID, command.categoryId().getValue());
    assertEquals("#FF5733", command.colorHex());
    assertEquals(AUTHENTICATED_USER_ID, command.userId().getValue());

    verify(productResponseMapper).toResponse(createdProduct);
  }

  @Test
  void searchProducts_shouldReturnMappedPageWithoutAuthenticatedUser() {
    // Given
    String searchTerm = "makeup";
    Page<Product> domainPage = new Page<>(List.of(mock(Product.class)), 0, 20, 1, 1);
    ProductPageResponse expectedResponse = new ProductPageResponse()
        .content(List.of(new ProductResponse().id(PRODUCT_ID).name("Makeup palette")))
        .page(0)
        .size(20)
        .totalElements(1L)
        .totalPages(1);

    when(findProductByTerm.query(searchTerm, 0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(expectedResponse);

    // When
    ResponseEntity<ProductPageResponse> response = controller.searchProducts(
        searchTerm, REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, 0, 20);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
    assertSame(expectedResponse, response.getBody());
    verify(findProductByTerm).query(searchTerm, 0, 20);
    verify(productResponseMapper).toProductPageResponse(domainPage);
  }

  @Test
  void addReviewToProduct_shouldComposeCommandWithTimestamps() {
    // Given
    context.setUserId(AUTHENTICATED_USER_ID);
    AddReviewRequest request = new AddReviewRequest()
        .rating(4)
        .comment("Great product");
    Product updatedProduct = mock(Product.class);
    ProductResponse expectedResponse = new ProductResponse()
        .id(PRODUCT_ID)
        .name("Updated product");

    when(addReviewToProduct.execute(any(AddReviewToProductCommand.class))).thenReturn(updatedProduct);
    when(productResponseMapper.toResponse(updatedProduct)).thenReturn(expectedResponse);

    // When
    Instant before = Instant.now();
    ResponseEntity<ProductResponse> response = controller.addReviewToProduct(
        PRODUCT_ID, REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, request);
    Instant after = Instant.now();

    // Then
    assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());

    ArgumentCaptor<AddReviewToProductCommand> commandCaptor = ArgumentCaptor.forClass(AddReviewToProductCommand.class);
    verify(addReviewToProduct).execute(commandCaptor.capture());
    AddReviewToProductCommand command = commandCaptor.getValue();
    assertEquals(AUTHENTICATED_USER_ID, command.userId().getValue());
    assertEquals(PRODUCT_ID, command.productId().getValue());
    assertEquals(4, command.reviewDetails().rating());
    assertEquals("Great product", command.reviewDetails().comment());

    Instant createdAt = command.reviewDetails().createdAt().asInstant();
    assertNotNull(createdAt);
    assertFalse(createdAt.isBefore(before));
    assertFalse(createdAt.isAfter(after));
    assertEquals(createdAt, command.reviewDetails().updatedAt().asInstant());
    assertNull(command.reviewDetails().deletedAt());

    verify(productResponseMapper).toResponse(updatedProduct);
  }

  @Test
  void getProductReviews_shouldReturnMappedPage() {
    // Given
    Page<Review> domainPage = new Page<>(List.of(), 0, 20, 0, 0);
    ReviewPageResponse expectedResponse = new ReviewPageResponse()
        .content(List.of())
        .page(0)
        .size(20)
        .totalElements(0L)
        .totalPages(0);

    when(findProductReviewsUseCase.query(any(EntityId.class), org.mockito.ArgumentMatchers.eq(0),
        org.mockito.ArgumentMatchers.eq(20))).thenReturn(domainPage);
    when(productResponseMapper.toReviewPageResponse(domainPage)).thenReturn(expectedResponse);

    // When
    ResponseEntity<ReviewPageResponse> response = controller.getProductReviews(
        PRODUCT_ID, REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, 0, 20);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());
    verify(findProductReviewsUseCase).query(org.mockito.ArgumentMatchers.argThat(
        id -> id.getValue().equals(PRODUCT_ID)), org.mockito.ArgumentMatchers.eq(0),
        org.mockito.ArgumentMatchers.eq(20));
  }

  @Test
  void getMyReviews_shouldUseAuthenticatedUserAndReturnMappedPage() {
    // Given
    context.setUserId(AUTHENTICATED_USER_ID);
    Page<ReviewWithProduct> domainPage = new Page<>(List.of(), 0, 20, 0, 0);
    UserReviewPageResponse expectedResponse = new UserReviewPageResponse()
        .content(List.of())
        .page(0)
        .size(20)
        .totalElements(0L)
        .totalPages(0);

    when(findUserReviewsUseCase.query(any(FindUserReviewsQuery.class)))
        .thenReturn(domainPage);
    when(productResponseMapper.toUserReviewPageResponse(domainPage)).thenReturn(expectedResponse);

    // When
    ResponseEntity<UserReviewPageResponse> response = controller.getMyReviews(
        REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, 0, 20);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());
    verify(findUserReviewsUseCase).query(org.mockito.ArgumentMatchers.argThat(
        query -> query.userId().getValue().equals(AUTHENTICATED_USER_ID)
            && query.page() == 0
            && query.size() == 20));
  }

  @Test
  void getMyReviews_shouldThrowUnauthorizedWhenNoAuthenticatedUser() {
    // When
    UnauthorizedException exception = assertThrows(UnauthorizedException.class,
        () -> controller.getMyReviews(REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, 0, 20));

    // Then
    assertEquals("No authenticated user in request context", exception.getMessage());
    verify(findUserReviewsUseCase, never()).query(any());
  }

  @Test
  void addProductToUserVanity_shouldComposeCommandFromPathAndAuthenticatedUser() {
    // Given
    context.setUserId(AUTHENTICATED_USER_ID);
    Product addedProduct = mock(Product.class);
    ProductResponse expectedResponse = new ProductResponse()
        .id(PRODUCT_ID)
        .name("Added product");

    when(addProductToMyVanityUseCase.execute(any(AddProductToMyVanityCommand.class))).thenReturn(addedProduct);
    when(productResponseMapper.toResponse(addedProduct)).thenReturn(expectedResponse);

    // When
    ResponseEntity<ProductResponse> response = controller.addProductToUserVanity(
        PRODUCT_ID, REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, null);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());

    ArgumentCaptor<AddProductToMyVanityCommand> commandCaptor = ArgumentCaptor.forClass(AddProductToMyVanityCommand.class);
    verify(addProductToMyVanityUseCase).execute(commandCaptor.capture());
    assertEquals(PRODUCT_ID, commandCaptor.getValue().productId());
    assertEquals(AUTHENTICATED_USER_ID, commandCaptor.getValue().userId());

    verify(productResponseMapper).toResponse(addedProduct);
  }

  @Test
  void getAllProductsWithCollectionStatus_shouldReturnMappedPageWithoutAuthenticatedUser() {
    // Given
    Page<Product> domainPage = new Page<>(List.of(mock(Product.class)), 0, 20, 1, 1);
    ProductPageResponse expectedResponse = new ProductPageResponse()
        .content(List.of(new ProductResponse().id(PRODUCT_ID).name("Product 1")))
        .page(0)
        .size(20)
        .totalElements(1L)
        .totalPages(1);

    when(findProductAllUseCase.query(0, 20)).thenReturn(domainPage);
    when(productResponseMapper.toProductPageResponse(domainPage)).thenReturn(expectedResponse);

    // When
    ResponseEntity<ProductPageResponse> response = controller.getAllProductsWithCollectionStatus(
        REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, 0, 20);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(expectedResponse, response.getBody());
    verify(findProductAllUseCase, times(1)).query(0, 20);
    verify(productResponseMapper).toProductPageResponse(domainPage);
  }

  @Test
  void deleteProductByUser_shouldComposeCommandAndReturnNoContent() {
    // Given
    context.setUserId(AUTHENTICATED_USER_ID);

    // When
    ResponseEntity<Void> response = controller.deleteProductByUser(
        PRODUCT_ID, REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT);

    // Then
    assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    assertNull(response.getBody());

    ArgumentCaptor<DeleteProductFromUserVanityCommand> commandCaptor =
        ArgumentCaptor.forClass(DeleteProductFromUserVanityCommand.class);
    verify(deleteProductFromUserVanityUseCase, times(1)).execute(commandCaptor.capture());
    assertEquals(PRODUCT_ID, commandCaptor.getValue().productId());
    assertEquals(AUTHENTICATED_USER_ID, commandCaptor.getValue().userId());
  }

  @Test
  void getProductCategories_shouldReturnMappedListWithoutAuthenticatedUser() {
    // Given
    Category face = new Category(new EntityId(UUID.randomUUID()), "Face", CategoryCode.FACE);
    Category eyes = new Category(new EntityId(UUID.randomUUID()), "Eyes", CategoryCode.EYES);
    List<Category> domainCategories = List.of(face, eyes);
    CategoryResponse faceResponse = new CategoryResponse()
        .id(face.categoryId().getValue())
        .name("Face")
        .code(CategoryResponse.CodeEnum.FACE);
    CategoryResponse eyesResponse = new CategoryResponse()
        .id(eyes.categoryId().getValue())
        .name("Eyes")
        .code(CategoryResponse.CodeEnum.EYES);
    List<CategoryResponse> mappedResponses = List.of(faceResponse, eyesResponse);

    when(findCategoriesUseCase.query()).thenReturn(domainCategories);
    when(productResponseMapper.toCategoryResponseList(domainCategories)).thenReturn(mappedResponses);

    // When
    ResponseEntity<List<CategoryResponse>> response = controller.getProductCategories(
        REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(mappedResponses, response.getBody());
    verify(findCategoriesUseCase).query();
    verify(productResponseMapper).toCategoryResponseList(domainCategories);
  }

  @Test
  void createProduct_shouldThrowUnauthorizedWhenNoAuthenticatedUser() {
    // Given
    CreateProductRequest request = new CreateProductRequest()
        .name("Test Product")
        .brand("Test Brand")
        .categoryId(CATEGORY_ID)
        .colorHex("#FF5733");

    // When
    UnauthorizedException exception = assertThrows(UnauthorizedException.class,
        () -> controller.createProduct(REQUEST_ID, FLOW_ID, ACCEPT_LANGUAGE, USER_AGENT, request));

    // Then
    assertEquals("No authenticated user in request context", exception.getMessage());
    verify(createProductUseCase, never()).execute(any(CreateProductCommand.class));
    verify(productResponseMapper, never()).toResponse(any(Product.class));
  }
}
