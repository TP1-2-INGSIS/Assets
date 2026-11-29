package com.ingsis.assets.service;

import java.util.UUID;

/** Se intentó crear (POST) un asset para un {@code snippetId} que ya tiene registro. */
public class AssetAlreadyExistsException extends RuntimeException {

  private final UUID snippetId;

  public AssetAlreadyExistsException(UUID snippetId, Throwable cause) {
    super("Asset already exists for snippetId " + snippetId, cause);
    this.snippetId = snippetId;
  }

  public UUID getSnippetId() {
    return snippetId;
  }
}
