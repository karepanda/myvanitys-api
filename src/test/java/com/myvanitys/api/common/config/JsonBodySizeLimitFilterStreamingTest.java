package com.myvanitys.api.common.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.myvanitys.api.common.GlobalExceptionHandler;
import com.myvanitys.api.rest.v1.ProductsApiController;
import com.myvanitys.api.rest.v1.ProductsApiDelegate;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Proves the streamed (chunked / unknown {@code Content-Length}) path of {@link JsonBodySizeLimitFilter}
 * end to end: a body that overflows while being read by the message converter is translated by
 * {@code GlobalExceptionHandler} into the documented 413 {@code application/problem+json}, and the
 * delegate (controller) is never invoked.
 */
class JsonBodySizeLimitFilterStreamingTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void streamedJsonBodyOverLimit_isRejectedWith413_andControllerNotInvoked() throws Exception {
    ProductsApiDelegate delegate = mock(ProductsApiDelegate.class);

    MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new ProductsApiController(delegate))
        .setControllerAdvice(new GlobalExceptionHandler())
        .addFilters(new JsonBodySizeLimitFilter(objectMapper))
        .build();

    byte[] oversizedBody = ("{\"name\":\"" + "a".repeat(70 * 1024)
        + "\",\"brand\":\"Brand\",\"categoryId\":\"" + UUID.randomUUID()
        + "\",\"colorHex\":\"#FFFFFF\"}").getBytes(StandardCharsets.UTF_8);

    mvc.perform(chunkedPost("/myvanitys/api/v1/products", oversizedBody))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.type").value("https://api.myvanitys.com/problems/payload-too-large"))
        .andExpect(jsonPath("$.title").value("Payload Too Large"));

    verifyNoInteractions(delegate);
  }

  private static RequestBuilder chunkedPost(String uri, byte[] body) {
    return servletContext -> {
      MockHttpServletRequest request = new MockHttpServletRequest(servletContext) {
        @Override
        public int getContentLength() {
          return -1;
        }

        @Override
        public long getContentLengthLong() {
          return -1L;
        }
      };
      request.setMethod("POST");
      request.setRequestURI(uri);
      request.setContentType(MediaType.APPLICATION_JSON_VALUE);
      request.addHeader("X-Request-ID", UUID.randomUUID().toString());
      request.addHeader("X-Flow-ID", UUID.randomUUID().toString());
      request.addHeader("Accept-Language", "en-US");
      request.addHeader("User-Agent", "MyVanitysApp/1.0");
      request.setContent(body);
      return request;
    };
  }

}
