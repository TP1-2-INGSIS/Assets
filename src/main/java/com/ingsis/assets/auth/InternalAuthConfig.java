package com.ingsis.assets.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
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
 * está vacío. Con {@code INTERNAL_AUTH_ENABLED=false} no registra el filtro y deja una línea WARN.
 */
@Configuration
@EnableConfigurationProperties(InternalAuthProperties.class)
public class InternalAuthConfig {

  /** Largo mínimo recomendado del token; uno más corto solo genera un WARN. */
  static final int RECOMMENDED_TOKEN_LENGTH = 32;

  private static final Logger LOG = LoggerFactory.getLogger(InternalAuthConfig.class);

  public InternalAuthConfig(InternalAuthProperties properties) {
    if (!properties.enabled()) {
      LOG.warn(
          "Internal authentication is DISABLED (INTERNAL_AUTH_ENABLED=false): requests are"
              + " accepted without {}. Use only for tests or local development.",
          InternalAuthFilter.HEADER);
    }
  }

  @Bean
  @ConditionalOnBooleanProperty(name = "internal-auth.enabled", matchIfMissing = true)
  public FilterRegistrationBean<InternalAuthFilter> internalAuthFilter(
      InternalAuthProperties properties,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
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
