package com.ingsis.assets.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.servlet.FilterChain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

class InternalAuthFilterTest {

  private static final String TOKEN = "s3cret-token-0123456789abcdef-XYZ";

  private final List<Exception> resolved = new ArrayList<>();

  /** Stands in for MVC's resolver: records the exception and answers 401. */
  private final HandlerExceptionResolver resolver =
      (request, response, handler, ex) -> {
        resolved.add(ex);
        response.setStatus(401);
        return new ModelAndView();
      };

  private final InternalAuthFilter filter = new InternalAuthFilter(TOKEN, resolver);

  private MockHttpServletResponse run(MockHttpServletRequest request, FilterChain chain)
      throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, chain);
    return response;
  }

  private static MockHttpServletRequest request(String uri, String token) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
    if (token != null) {
      request.addHeader(InternalAuthFilter.HEADER, token);
    }
    return request;
  }

  @Test
  void validTokenPassesThrough() throws Exception {
    MockFilterChain chain = new MockFilterChain();

    MockHttpServletResponse response = run(request("/v1/assets/x", TOKEN), chain);

    assertNotNull(chain.getRequest());
    assertEquals(200, response.getStatus());
    assertEquals(List.of(), resolved);
  }

  @Test
  void missingTokenIsRejectedThroughTheExceptionResolver() throws Exception {
    MockFilterChain chain = new MockFilterChain();

    MockHttpServletResponse response = run(request("/v1/assets/x", null), chain);

    assertNull(chain.getRequest());
    assertEquals(401, response.getStatus());
    assertEquals(1, resolved.size());
    assertInstanceOf(InternalAuthenticationException.class, resolved.get(0));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "wrong",
        "s3cret-token-0123456789abcdef-XY",
        "s3cret-token-0123456789abcdef-XYZ ",
        "S3CRET-TOKEN-0123456789ABCDEF-XYZ"
      })
  void wrongTokenIsRejected(String token) throws Exception {
    MockFilterChain chain = new MockFilterChain();

    MockHttpServletResponse response = run(request("/v1/assets/x", token), chain);

    assertNull(chain.getRequest());
    assertEquals(401, response.getStatus());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void healthEndpointsAreExempt(String uri) throws Exception {
    MockFilterChain chain = new MockFilterChain();

    run(request(uri, null), chain);

    assertNotNull(chain.getRequest());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/actuator",
        "/actuator/info",
        "/actuator/healthz",
        "/actuator/health/",
        "/actuator/health/../../v1/assets/x",
        "/actuator/health/%2e%2e/%2e%2e/v1/assets/x",
        "/actuator/health;x=y/../../v1/assets/x",
        "/v1/assets/actuator/health"
      })
  void everythingElseNeedsTheToken(String uri) throws Exception {
    MockFilterChain chain = new MockFilterChain();

    MockHttpServletResponse response = run(request(uri, null), chain);

    assertNull(chain.getRequest());
    assertEquals(401, response.getStatus());
  }

  @Test
  void healthExemptionHonorsTheContextPath() throws Exception {
    MockHttpServletRequest request = request("/ctx/actuator/health/liveness", null);
    request.setContextPath("/ctx");
    MockFilterChain chain = new MockFilterChain();

    run(request, chain);

    assertNotNull(chain.getRequest());
  }

  @Test
  void fallsBackToSendErrorWhenNoResolverHandlesIt() throws Exception {
    InternalAuthFilter unresolved =
        new InternalAuthFilter(TOKEN, (request, response, handler, ex) -> null);
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    unresolved.doFilter(request("/v1/assets/x", null), response, chain);

    assertNull(chain.getRequest());
    assertEquals(401, response.getStatus());
  }
}
