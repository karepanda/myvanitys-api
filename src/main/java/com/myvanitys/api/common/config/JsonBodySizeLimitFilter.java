package com.myvanitys.api.common.config;

import com.myvanitys.api.model.v1.ProblemDetail;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Rejects JSON request bodies larger than 64 KiB.
 *
 * <p>The limit is enforced on the wire regardless of how the body is framed: a request whose
 * {@code Content-Length} already exceeds the limit is rejected immediately, and a streamed
 * (chunked or unknown-length) request is read up to the limit so an oversized body is rejected
 * with a 413 before it ever reaches the controller. Accepted bodies are buffered (at most 64 KiB)
 * and re-served through a cached request wrapper.</p>
 *
 * <p>Only JSON requests are constrained; the multipart image-analysis upload retains its separate
 * 10 MB limit.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class JsonBodySizeLimitFilter extends OncePerRequestFilter {

  static final long MAX_JSON_BODY_BYTES = 64L * 1024L;

  private static final String PAYLOAD_TOO_LARGE_TYPE =
      "https://api.myvanitys.com/problems/payload-too-large";

  private static final String PAYLOAD_TOO_LARGE_DETAIL =
      "The request body exceeds the 64 KiB JSON limit";

  private final ObjectMapper objectMapper;

  public JsonBodySizeLimitFilter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  @Override
  protected void doFilterInternal(@NonNull HttpServletRequest request, HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    if (!isJsonRequest(request)) {
      filterChain.doFilter(request, response);
      return;
    }

    if (request.getContentLengthLong() > MAX_JSON_BODY_BYTES) {
      writePayloadTooLarge(request, response);
      return;
    }

    byte[] body = readUpTo(request.getInputStream(), (int) MAX_JSON_BODY_BYTES + 1);
    if (body.length > MAX_JSON_BODY_BYTES) {
      writePayloadTooLarge(request, response);
      return;
    }

    filterChain.doFilter(new CachedBodyRequestWrapper(request, body), response);
  }

  private boolean isJsonRequest(HttpServletRequest request) {
    String contentType = request.getContentType();
    if (contentType == null) {
      return false;
    }
    String mimeType = contentType;
    int semicolon = mimeType.indexOf(';');
    if (semicolon >= 0) {
      mimeType = mimeType.substring(0, semicolon).trim();
    }
    mimeType = mimeType.toLowerCase();
    return MediaType.APPLICATION_JSON_VALUE.equals(mimeType) || mimeType.endsWith("+json");
  }

  /**
   * Reads at most {@code limit} bytes from the stream, stopping as soon as the limit is reached.
   * The returned array has at most {@code limit} bytes, so a length of {@code limit} indicates the
   * body is at least that large (and therefore over the configured maximum).
   */
  private static byte[] readUpTo(ServletInputStream inputStream, int limit) throws IOException {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream(limit);
    byte[] chunk = new byte[8192];
    int remaining = limit;
    while (remaining > 0) {
      int read = inputStream.read(chunk, 0, Math.min(chunk.length, remaining));
      if (read == -1) {
        break;
      }
      buffer.write(chunk, 0, read);
      remaining -= read;
    }
    return buffer.toByteArray();
  }

  private void writePayloadTooLarge(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

    ProblemDetail problem = new ProblemDetail()
        .type(URI.create(PAYLOAD_TOO_LARGE_TYPE))
        .title("Payload Too Large")
        .status(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
        .detail(PAYLOAD_TOO_LARGE_DETAIL)
        .instance(URI.create(request.getRequestURI()));

    objectMapper.writeValue(response.getWriter(), problem);
  }

  /**
   * Serves the pre-read (and size-checked) body so the request can be consumed downstream without
   * re-reading the underlying stream.
   */
  private static final class CachedBodyRequestWrapper extends HttpServletRequestWrapper {

    private final byte[] body;

    CachedBodyRequestWrapper(HttpServletRequest request, byte[] body) {
      super(request);
      this.body = body;
    }

    @Override
    public ServletInputStream getInputStream() {
      ByteArrayInputStream delegate = new ByteArrayInputStream(body);
      return new ServletInputStream() {
        @Override
        public int read() {
          return delegate.read();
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
          throw new UnsupportedOperationException("Not supported by the cached request body");
        }
      };
    }

    @Override
    public BufferedReader getReader() throws IOException {
      String encoding = getCharacterEncoding();
      return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(body),
          encoding != null ? encoding : StandardCharsets.UTF_8.name()));
    }

    @Override
    public int getContentLength() {
      return body.length;
    }

    @Override
    public long getContentLengthLong() {
      return body.length;
    }
  }

}
