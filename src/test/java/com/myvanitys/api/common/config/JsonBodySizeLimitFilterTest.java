package com.myvanitys.api.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

class JsonBodySizeLimitFilterTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  private final JsonBodySizeLimitFilter filter = new JsonBodySizeLimitFilter(objectMapper);

  @Test
  void whenContentTypeIsNotJson_thenPassesRequestThroughUnwrapped() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setContentType(MediaType.TEXT_PLAIN_VALUE);
    request.setContent("not json".getBytes(StandardCharsets.UTF_8));
    MockHttpServletResponse response = new MockHttpServletResponse();
    boolean[] invoked = { false };

    filter.doFilter(request, response, (req, res) -> {
      invoked[0] = true;
      assertThat(req).isSameAs(request);
    });

    assertThat(invoked[0]).isTrue();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  @Test
  void whenContentLengthExceedsLimit_thenReturns413WithoutInvokingChain() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setContentType(MediaType.APPLICATION_JSON_VALUE);
    request.setContent(new byte[(int) JsonBodySizeLimitFilter.MAX_JSON_BODY_BYTES + 1]);
    MockHttpServletResponse response = new MockHttpServletResponse();
    boolean[] invoked = { false };

    filter.doFilter(request, response, (req, res) -> invoked[0] = true);

    assertThat(invoked[0]).isFalse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
    assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(response.getContentAsString(StandardCharsets.UTF_8))
        .contains("https://api.myvanitys.com/problems/payload-too-large")
        .contains("Payload Too Large");
  }

  @Test
  void whenStreamedJsonBodyExceedsLimit_thenReturns413WithoutInvokingChain() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getContentType()).thenReturn(MediaType.APPLICATION_JSON_VALUE);
    when(request.getContentLengthLong()).thenReturn(-1L);
    when(request.getRequestURI()).thenReturn("/api/v1/products");
    when(request.getInputStream()).thenReturn(
        new ByteArrayServletInputStream(new byte[(int) JsonBodySizeLimitFilter.MAX_JSON_BODY_BYTES + 1]));
    MockHttpServletResponse response = new MockHttpServletResponse();
    boolean[] invoked = { false };

    filter.doFilter(request, response, (req, res) -> invoked[0] = true);

    assertThat(invoked[0]).isFalse();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
    assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
  }

  @Test
  void whenStreamedJsonBodyWithinLimit_thenChainsWithCachedBody() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    when(request.getContentType()).thenReturn(MediaType.APPLICATION_JSON_VALUE);
    when(request.getContentLengthLong()).thenReturn(-1L);
    byte[] body = "{\"code\":\"x\"}".getBytes(StandardCharsets.UTF_8);
    when(request.getInputStream()).thenReturn(new ByteArrayServletInputStream(body));
    MockHttpServletResponse response = new MockHttpServletResponse();
    boolean[] invoked = { false };

    filter.doFilter(request, response, (req, res) -> {
      invoked[0] = true;
      HttpServletRequestWrapper wrapped = (HttpServletRequestWrapper) req;
      assertThat(drain(wrapped.getInputStream())).isEqualTo(body.length);
    });

    assertThat(invoked[0]).isTrue();
    assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  private static long drain(InputStream in) throws IOException {
    byte[] buffer = new byte[4096];
    long total = 0;
    int read;
    while ((read = in.read(buffer)) != -1) {
      total += read;
    }
    return total;
  }

  private static final class ByteArrayServletInputStream extends ServletInputStream {

    private final ByteArrayInputStream delegate;

    ByteArrayServletInputStream(byte[] data) {
      this.delegate = new ByteArrayInputStream(data);
    }

    @Override
    public int read() {
      return delegate.read();
    }

    @Override
    public int read(byte[] buffer, int offset, int length) {
      return delegate.read(buffer, offset, length);
    }

    @Override
    public boolean isFinished() {
      return delegate.available() == 0;
    }

    @Override
    public boolean isReady() {
      return true;
    }

    @Override
    public void setReadListener(ReadListener readListener) {
      throw new UnsupportedOperationException("Not used in tests");
    }
  }

}
