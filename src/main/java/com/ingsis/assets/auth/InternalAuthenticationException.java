package com.ingsis.assets.auth;

/** El pedido no trae el header {@code X-Internal-Token} o trae uno distinto del configurado. */
public class InternalAuthenticationException extends RuntimeException {

  public InternalAuthenticationException() {
    super("Missing or invalid " + InternalAuthFilter.HEADER + " header");
  }
}
