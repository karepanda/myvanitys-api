package com.myvanitys.api.auth.infrastructure.adapter.primary;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import com.myvanitys.api.common.GlobalExceptionHandler;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

class RefreshResponseWriteIT {
  @RestController
  static class ResponseController {
    @PostMapping("/api/v1/auth/refresh")
    Map<String, String> refresh() {
      return Map.of("token", "synthetic-access-token");
    }
  }

  @Test
  void responseWrite_whenIOExceptionOccurs_thenMvcHandlesWrappedFailure() throws Exception {
    var mvc = MockMvcBuilders.standaloneSetup(new ResponseController())
        .setControllerAdvice(new GlobalExceptionHandler())
        .addFilters(failFirstWrite()).build();

    var result = mvc.perform(post("/api/v1/auth/refresh")).andReturn();

    assertThat(result.getResolvedException())
        .isInstanceOf(org.springframework.http.converter.HttpMessageNotWritableException.class)
        .hasRootCauseInstanceOf(IOException.class);
    assertThat(result.getResponse().getStatus()).isEqualTo(500);
  }

  private Filter failFirstWrite() {
    return (request, response, chain) -> chain.doFilter(request, new HttpServletResponseWrapper((HttpServletResponse) response) {
      private boolean failed;
      @Override
      public ServletOutputStream getOutputStream() throws IOException {
        var delegate = super.getOutputStream();
        return new ServletOutputStream() {
          @Override public boolean isReady() { return delegate.isReady(); }
          @Override public void setWriteListener(WriteListener listener) { delegate.setWriteListener(listener); }
          @Override public void write(int value) throws IOException {
            if (!failed) {
              failed = true;
              throw new IOException("Synthetic response write failure");
            }
            delegate.write(value);
          }
        };
      }
    });
  }
}
