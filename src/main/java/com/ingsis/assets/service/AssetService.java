package com.ingsis.assets.service;

import com.ingsis.assets.persistence.AssetRecord;
import com.ingsis.assets.persistence.AssetRepository;
import com.ingsis.assets.storage.BlobStorage;
import com.ingsis.assets.storage.StoredBlob;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Lógica de dominio de Assets.
 *
 * <p>Orquesta el almacenamiento del contenido (a través del puerto {@link BlobStorage}, agnóstico
 * al proveedor) y el registro del {@code snippetId} en la DB propia de Assets. No conoce Azure:
 * solo la interfaz {@link BlobStorage}.
 */
@Service
public class AssetService {

  private static final Logger LOG = LoggerFactory.getLogger(AssetService.class);

  private final BlobStorage blobStorage;
  private final AssetRepository repository;
  private final String container;

  public AssetService(
      BlobStorage blobStorage,
      AssetRepository repository,
      @Value("${azure.storage.container}") String container) {
    this.blobStorage = blobStorage;
    this.repository = repository;
    this.container = container;
  }

  /**
   * Crea el asset de un {@code snippetId} que todavía no existe.
   *
   * <p>El registro se inserta (y se hace flush) antes de subir el blob, de modo que si dos POST
   * concurrentes compiten por el mismo id, el perdedor falla en la PK sin tocar el blob.
   *
   * @throws AssetAlreadyExistsException si ya existe el registro (pre-chequeo) o si otra
   *     transacción lo insertó primero (violación de PK)
   */
  @Transactional
  public void create(UUID snippetId, byte[] content, String contentType) {
    if (repository.existsById(snippetId)) {
      throw new AssetAlreadyExistsException(snippetId, null);
    }
    String blobName = snippetId.toString();
    try {
      repository.saveAndFlush(
          new AssetRecord(snippetId, container, blobName, contentType, content.length));
    } catch (DataIntegrityViolationException e) {
      throw new AssetAlreadyExistsException(snippetId, e);
    }
    put(snippetId, blobName, content, contentType);
    logStored(snippetId, content.length, contentType, "created");
  }

  /**
   * Guarda (crea o reemplaza; PUT es un upsert y nunca devuelve 404) el contenido asociado a un
   * {@code snippetId}.
   *
   * @return {@code true} si creó un registro nuevo; {@code false} si reemplazó uno existente
   */
  @Transactional
  public boolean save(UUID snippetId, byte[] content, String contentType) {
    String blobName = snippetId.toString();
    put(snippetId, blobName, content, contentType);

    Optional<AssetRecord> existing = repository.findById(snippetId);
    if (existing.isPresent()) {
      existing.get().update(contentType, content.length);
      logStored(snippetId, content.length, contentType, "replaced");
      return false;
    }
    repository.save(new AssetRecord(snippetId, container, blobName, contentType, content.length));
    logStored(snippetId, content.length, contentType, "created");
    return true;
  }

  /** Recupera el contenido asociado a un {@code snippetId}, si existe. */
  @Transactional(readOnly = true)
  public Optional<StoredBlob> find(UUID snippetId) {
    Optional<AssetRecord> record = repository.findById(snippetId);
    if (record.isEmpty()) {
      return Optional.empty();
    }
    return blobStorage.get(record.get().getContainer(), record.get().getBlobName());
  }

  /**
   * Borra el blob y su registro en DB.
   *
   * @return {@code true} si existía y fue borrado; {@code false} si no existía
   */
  @Transactional
  public boolean delete(UUID snippetId) {
    Optional<AssetRecord> record = repository.findById(snippetId);
    if (record.isEmpty()) {
      logDeleted(snippetId, false);
      return false;
    }
    try {
      blobStorage.delete(record.get().getContainer(), record.get().getBlobName());
    } catch (RuntimeException e) {
      logStorageFailure(snippetId, "delete", e);
      throw e;
    }
    repository.deleteById(snippetId);
    logDeleted(snippetId, true);
    return true;
  }

  private void put(UUID snippetId, String blobName, byte[] content, String contentType) {
    try {
      blobStorage.put(container, blobName, content, contentType);
    } catch (RuntimeException e) {
      logStorageFailure(snippetId, "put", e);
      throw e;
    }
  }

  private static final Pattern PLAIN_CONTENT_TYPE = Pattern.compile("^[\\w.+-]+/[\\w.+-]+$");

  private static void logStored(UUID snippetId, int size, String contentType, String mode) {
    String type =
        contentType != null && PLAIN_CONTENT_TYPE.matcher(contentType).matches()
            ? contentType
            : "other";
    afterCommit(
        snippetId,
        () ->
            LOG.info(
                "asset.stored snippetId={} sizeBytes={} contentType={} mode={}",
                snippetId,
                size,
                type,
                mode));
  }

  private static void logDeleted(UUID snippetId, boolean existed) {
    afterCommit(
        snippetId, () -> LOG.info("asset.deleted snippetId={} existed={}", snippetId, existed));
  }

  /**
   * Runs after the transaction commits (so a rollback never logs a success), or now without one.
   */
  private static void afterCommit(UUID snippetId, Runnable log) {
    Runnable withMdc =
        () -> {
          String previous = MDC.get("snippetId");
          MDC.put("snippetId", snippetId.toString());
          try {
            log.run();
          } finally {
            if (previous == null) {
              MDC.remove("snippetId");
            } else {
              MDC.put("snippetId", previous);
            }
          }
        };
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              withMdc.run();
            }
          });
    } else {
      withMdc.run();
    }
  }

  private static void afterNow(UUID snippetId, Runnable log) {
    String previous = MDC.get("snippetId");
    MDC.put("snippetId", snippetId.toString());
    try {
      log.run();
    } finally {
      if (previous == null) {
        MDC.remove("snippetId");
      } else {
        MDC.put("snippetId", previous);
      }
    }
  }

  private static void logStorageFailure(UUID snippetId, String operation, RuntimeException e) {
    String error = e.getClass().getSimpleName();
    afterNow(
        snippetId,
        () ->
            LOG.warn(
                "asset.storage.failed snippetId={} operation={} error={}",
                snippetId,
                operation,
                error));
  }
}
