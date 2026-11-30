package com.ingsis.assets.storage.azure;

import com.azure.core.util.BinaryData;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.models.BlobDownloadContentResponse;
import com.azure.storage.blob.models.BlobErrorCode;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.models.BlobStorageException;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.ingsis.assets.storage.BlobStorage;
import com.ingsis.assets.storage.StoredBlob;
import java.time.Duration;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Implementación de {@link BlobStorage} sobre Azure Blob Storage.
 *
 * <p>Este es el único punto del servicio que conoce el SDK de Azure. El resto del código depende
 * exclusivamente de la interfaz {@link BlobStorage}.
 *
 * <p>Cada operación es una sola llamada a Azure, acotada por {@code operationTimeout} (reintentos
 * incluidos), así el peor caso de un pedido es un único timeout y no la suma de varios. El
 * container solo se crea cuando una subida falla con {@code ContainerNotFound} (primer uso).
 */
@Component
@Profile("!test")
public class AzureBlobStorage implements BlobStorage {

  private static final int NOT_FOUND = 404;

  private final BlobServiceClient serviceClient;
  private final Duration timeout;

  public AzureBlobStorage(BlobServiceClient serviceClient, AzureBlobProperties properties) {
    this.serviceClient = serviceClient;
    this.timeout = properties.operationTimeout();
  }

  @Override
  public void put(String container, String key, byte[] content, String contentType) {
    BlobContainerClient containerClient = serviceClient.getBlobContainerClient(container);
    BlobClient blobClient = containerClient.getBlobClient(key);
    BlobParallelUploadOptions options =
        new BlobParallelUploadOptions(BinaryData.fromBytes(content));
    if (contentType != null) {
      options.setHeaders(new BlobHttpHeaders().setContentType(contentType));
    }
    try {
      blobClient.uploadWithResponse(options, timeout, Context.NONE);
    } catch (BlobStorageException e) {
      if (!BlobErrorCode.CONTAINER_NOT_FOUND.equals(e.getErrorCode())) {
        throw e;
      }
      containerClient.createIfNotExistsWithResponse(null, timeout, Context.NONE);
      blobClient.uploadWithResponse(options, timeout, Context.NONE);
    }
  }

  @Override
  public Optional<StoredBlob> get(String container, String key) {
    BlobClient blobClient = serviceClient.getBlobContainerClient(container).getBlobClient(key);
    try {
      BlobDownloadContentResponse response =
          blobClient.downloadContentWithResponse(null, null, timeout, Context.NONE);
      return Optional.of(
          new StoredBlob(
              response.getValue().toBytes(), response.getDeserializedHeaders().getContentType()));
    } catch (BlobStorageException e) {
      // BlobNotFound o ContainerNotFound: en ambos casos el blob no existe.
      if (e.getStatusCode() == NOT_FOUND) {
        return Optional.empty();
      }
      throw e;
    }
  }

  @Override
  public boolean delete(String container, String key) {
    BlobClient blobClient = serviceClient.getBlobContainerClient(container).getBlobClient(key);
    return Boolean.TRUE.equals(
        blobClient.deleteIfExistsWithResponse(null, null, timeout, Context.NONE).getValue());
  }
}
