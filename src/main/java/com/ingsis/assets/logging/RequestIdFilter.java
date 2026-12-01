package com.ingsis.assets.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Puts the {@value #HEADER} sent by Snippets in the logging MDC as {@value #MDC_KEY} so business
 * logs can be correlated. A missing or malformed value is ignored. Runs before the internal token
 * filter so rejected requests are correlated too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Request-ID";
  public static final String MDC_KEY = "requestId";

  private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9._-]{8,64}$");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String id = request.getHeader(HEADER);
    boolean valid = id != null && VALID.matcher(id).matches();
    if (valid) {
      MDC.put(MDC_KEY, id);
    }
    try {
      chain.doFilter(request, response);
    } finally {
      if (valid) {
        MDC.remove(MDC_KEY);
      }
    }
  }
}
