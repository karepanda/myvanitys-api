package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.product.application.query.FindProductUserQuery;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindProductByUserTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private FindProductByUser target;

    @Nested
    class Query {
        @Test
        void when_givenValidQuery_then_returnsPageOfProducts() {
            // Arrange
            final UUID userIdValue = UUID.fromString("11111111-1111-1111-1111-111111111111");
            final EntityId userId = new EntityId(userIdValue);
            final FindProductUserQuery query = new FindProductUserQuery(userId, 0, 20);

            final Product product1 = Product.newProduct("Product 1", "Brand 1", "#FF0000");
            final Product product2 = Product.newProduct("Product 2", "Brand 2", "#00FF00");
            final Page<Product> expectedPage = new Page<>(List.of(product1, product2), 0, 20, 2, 1);

            when(productRepository.findAllProductDetailsByUserId(userIdValue, 0, 20)).thenReturn(expectedPage);

            // Act
            final Page<Product> result = target.query(query);

            // Assert
            assertThat(result).isEqualTo(expectedPage);
        }

        @Test
        void when_givenQueryReturnsEmptyPage_then_returnsEmptyProductPage() {
            // Arrange
            final UUID userIdValue = UUID.fromString("22222222-2222-2222-2222-222222222222");
            final EntityId userId = new EntityId(userIdValue);
            final FindProductUserQuery query = new FindProductUserQuery(userId, 1, 50);

            when(productRepository.findAllProductDetailsByUserId(userIdValue, 1, 50))
                .thenReturn(new Page<>(List.of(), 1, 50, 0, 0));

            // Act
            final Page<Product> result = target.query(query);

            // Assert
            assertThat(result.content()).isEmpty();
        }
    }
}
