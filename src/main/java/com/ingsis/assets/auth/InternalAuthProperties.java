package com.ingsis.assets.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de la autenticación interna ({@code internal-auth.*}).
 *
 * <p>{@code enabled} se recibe como texto y solo admite {@code true} o {@code false}: la conversión
 * laxa de Spring aceptaría también {@code yes}, {@code on}, {@code 1}, etc., y un valor ambiguo o
 * mal escrito no debe poder apagar la autenticación sin que nadie lo note. Cualquier otro valor
 * hace fallar el arranque.
 *
 * @param enabled {@code "true"} (default) o {@code "false"}; se mapea a {@code
 *     INTERNAL_AUTH_ENABLED}. Usar {@link #isEnabled()}.
 * @param token secreto compartido con snippet-service; se mapea a {@code INTERNAL_API_TOKEN}
 */
@ConfigurationProperties("internal-auth")
public record InternalAuthProperties(@DefaultValue("true") String enabled, String token) {

  public InternalAuthProperties {
    String value = enabled == null ? "" : enabled.trim();
    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
      throw new IllegalArgumentException(
          "internal-auth.enabled (INTERNAL_AUTH_ENABLED) must be 'true' or 'false', got '"
              + enabled
              + "'");
    }
  }

  /** Si la autenticación interna está activa. */
  public boolean isEnabled() {
    return "true".equalsIgnoreCase(enabled.trim());
  }

  /** Nunca expone el token (los records lo incluirían en {@code toString}). */
  @Override
  public String toString() {
    return "InternalAuthProperties[enabled=" + isEnabled() + ", token=****]";
  }
}
