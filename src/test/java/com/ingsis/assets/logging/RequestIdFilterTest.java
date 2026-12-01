package com.ingsis.assets.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

  private final RequestIdFilter filter = new RequestIdFilter();

  private String seenDuring(String header) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/permissions");
    if (header != null) {
      request.addHeader(RequestIdFilter.HEADER, header);
    }
    AtomicReference<String> seen = new AtomicReference<>();
    filter.doFilter(
        request,
        new MockHttpServletResponse(),
        (req, res) -> seen.set(MDC.get(RequestIdFilter.MDC_KEY)));
    return seen.get();
  }

  @Test
  void validIdIsInTheMdcDuringTheRequestAndClearedAfter() throws Exception {
    assertThat(seenDuring("req-1234.abc_XYZ")).isEqualTo("req-1234.abc_XYZ");
    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "short",
        "has space in it",
        "bad/char/1234",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
      })
  void malformedIdIsIgnored(String header) throws Exception {
    assertThat(seenDuring(header)).isNull();
  }

  @Test
  void missingHeaderLeavesTheMdcEmpty() throws Exception {
    assertThat(seenDuring(null)).isNull();
  }

  @Test
  void mdcIsClearedWhenTheChainFails() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/x");
    request.addHeader(RequestIdFilter.HEADER, "req-12345678");
    assertThatThrownBy(() ->
            filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> {
                  throw new IllegalStateException("boom");
                }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }
}
