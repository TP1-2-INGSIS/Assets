package com.ingsis.assets.auth;

import jakarta.servlet.Filter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Registra {@link InternalAuthFilter} delante de toda la aplicación.
 *
 * <p>Falla al arrancar si la autenticación está habilitada (default) y {@code INTERNAL_API_TOKEN}
 * está vacío, o si {@code INTERNAL_AUTH_ENABLED} no es {@code true}/{@code false}. Con {@code
 * INTERNAL_AUTH_ENABLED=false} el filtro queda sin registrar y se loguea una línea WARN. La
 * decisión sale siempre de {@link InternalAuthProperties#isEnabled()} (no de una condición sobre el
 * texto de la propiedad), así un valor raro no puede hacer desaparecer el filtro en silencio.
 */
@Configuration
@EnableConfigurationProperties(InternalAuthProperties.class)
public class InternalAuthConfig {

  /** Largo mínimo recomendado del token; uno más corto solo genera un WARN. */
  static final int RECOMMENDED_TOKEN_LENGTH = 32;

  private static final Logger LOG = LoggerFactory.getLogger(InternalAuthConfig.class);

  public InternalAuthConfig(InternalAuthProperties properties) {
    if (!properties.isEnabled()) {
      LOG.warn(
          "Internal authentication is DISABLED (INTERNAL_AUTH_ENABLED=false): requests are"
              + " accepted without {}. Use only for tests or local development.",
          InternalAuthFilter.HEADER);
    }
  }

  @Bean
  public FilterRegistrationBean<? extends Filter> internalAuthFilter(
      InternalAuthProperties properties,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
    if (!properties.isEnabled()) {
      // Registro deshabilitado: Spring Boot no lo agrega al contenedor (y el filtro no hace nada).
      FilterRegistrationBean<Filter> disabled =
          new FilterRegistrationBean<>(
              (request, response, chain) -> chain.doFilter(request, response));
      disabled.setEnabled(false);
      return disabled;
    }
    String token = properties.token();
    if (token == null || token.isBlank()) {
      throw new IllegalStateException(
          "INTERNAL_API_TOKEN is not set: assets-service refuses to start without it. Set"
              + " INTERNAL_AUTH_ENABLED=false only for tests or local development.");
    }
    if (token.length() < RECOMMENDED_TOKEN_LENGTH) {
      LOG.warn(
          "INTERNAL_API_TOKEN is shorter than {} characters; use a longer random value.",
          RECOMMENDED_TOKEN_LENGTH);
    }
    FilterRegistrationBean<InternalAuthFilter> registration =
        new FilterRegistrationBean<>(new InternalAuthFilter(token, exceptionResolver));
    registration.addUrlPatterns("/*");
    // Después de los filtros de encoding y observabilidad de Spring Boot, antes del resto.
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }
}
