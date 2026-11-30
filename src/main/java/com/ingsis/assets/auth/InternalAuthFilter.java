package com.ingsis.assets.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Exige el secreto compartido {@code X-Internal-Token} en cada pedido. Solo snippet-service llama a
 * Assets, y lo hace con este header.
 *
 * <p>La comparación es en tiempo constante ({@link MessageDigest#isEqual}) sobre bytes UTF-8. Sin
 * token válido responde 401 con el mismo cuerpo {@code ProblemDetail} que el resto de la API
 * (delegando en los {@code @ExceptionHandler} de MVC). Quedan exentos únicamente {@code
 * /actuator/health} y {@code /actuator/health/**}, para los healthchecks.
 */
public class InternalAuthFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Internal-Token";

  /**
   * Rutas de health exentas. Se compara contra la URI cruda y solo se aceptan segmentos
   * alfanuméricos, así que {@code ..}, {@code ;} o caracteres codificados nunca califican: la ruta
   * que ve el filtro es exactamente la que despacha el servlet.
   */
  private static final Pattern HEALTH_PATH = Pattern.compile("/actuator/health(/[A-Za-z0-9_-]+)*");

  private static final Logger LOG = LoggerFactory.getLogger(InternalAuthFilter.class);

  private final byte[] expectedToken;
  private final HandlerExceptionResolver exceptionResolver;

  public InternalAuthFilter(String token, HandlerExceptionResolver exceptionResolver) {
    this.expectedToken = token.getBytes(StandardCharsets.UTF_8);
    this.exceptionResolver = exceptionResolver;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return HEALTH_PATH.matcher(path).matches();
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String provided = request.getHeader(HEADER);
    if (provided != null
        && MessageDigest.isEqual(expectedToken, provided.getBytes(StandardCharsets.UTF_8))) {
      chain.doFilter(request, response);
      return;
    }
    LOG.warn(
        "Rejected {} {}: {} header {}",
        request.getMethod(),
        request.getRequestURI(),
        HEADER,
        provided == null ? "missing" : "invalid");
    if (exceptionResolver.resolveException(
            request, response, null, new InternalAuthenticationException())
        == null) {
      response.sendError(HttpStatus.UNAUTHORIZED.value());
    }
  }
}
