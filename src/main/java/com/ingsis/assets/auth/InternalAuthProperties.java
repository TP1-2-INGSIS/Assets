package com.ingsis.assets.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de la autenticación interna ({@code internal-auth.*}).
 *
 * @param enabled si es {@code false} se aceptan pedidos sin token (solo tests/local); se mapea a
 *     {@code INTERNAL_AUTH_ENABLED}
 * @param token secreto compartido con snippet-service; se mapea a {@code INTERNAL_API_TOKEN}
 */
@ConfigurationProperties("internal-auth")
public record InternalAuthProperties(@DefaultValue("true") boolean enabled, String token) {

  /** Nunca expone el token (los records lo incluirían en {@code toString}). */
  @Override
  public String toString() {
    return "InternalAuthProperties[enabled=" + enabled + ", token=****]";
  }
}
