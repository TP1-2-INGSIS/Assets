package com.ingsis.assets.storage.azure;

import com.azure.core.util.HttpClientOptions;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.common.policy.RequestRetryOptions;
import com.azure.storage.common.policy.RetryPolicyType;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Configuración del cliente de Azure Blob Storage.
 *
 * <p>Construye el {@link BlobServiceClient} a partir de la connection string, con timeouts y
 * reintentos explícitos ({@link AzureBlobProperties}): los defaults del SDK permiten que una sola
 * llamada tarde minutos (sin timeout por intento, 60 s de respuesta, 4 intentos con esperas de
 * hasta 120 s), y quien espera es snippet-service. Es el único punto, junto con {@link
 * AzureBlobStorage}, que depende del SDK de Azure.
 */
@Configuration
@Profile("!test")
@EnableConfigurationProperties(AzureBlobProperties.class)
public class AzureBlobConfig {

  @Bean
  public BlobServiceClient blobServiceClient(
      @Value("${azure.storage.connection-string}") String connectionString,
      AzureBlobProperties properties) {
    return clientBuilder(connectionString, properties).buildClient();
  }

  /** Builder con timeouts y reintentos aplicados; los tests le inyectan un endpoint falso. */
  static BlobServiceClientBuilder clientBuilder(
      String connectionString, AzureBlobProperties properties) {
    return new BlobServiceClientBuilder()
        .connectionString(connectionString)
        .clientOptions(httpClientOptions(properties))
        .retryOptions(retryOptions(properties));
  }

  /** Timeouts del cliente HTTP (Netty), por intento. */
  static HttpClientOptions httpClientOptions(AzureBlobProperties properties) {
    return new HttpClientOptions()
        .setConnectTimeout(properties.connectTimeout())
        .setResponseTimeout(properties.responseTimeout())
        .setReadTimeout(properties.responseTimeout())
        .setWriteTimeout(properties.responseTimeout());
  }

  /**
   * Reintentos exponenciales sobre errores transitorios (IO, timeouts, 429/500/503). El timeout por
   * intento es {@code responseTimeout} redondeado hacia arriba a segundos enteros (el SDK exige al
   * menos 1 s); por debajo de eso manda el timeout de respuesta del cliente HTTP.
   */
  static RequestRetryOptions retryOptions(AzureBlobProperties properties) {
    long tryTimeoutSeconds = Math.max(1, (properties.responseTimeout().toMillis() + 999) / 1000);
    return new RequestRetryOptions(
        RetryPolicyType.EXPONENTIAL,
        properties.maxTries(),
        Duration.ofSeconds(tryTimeoutSeconds),
        properties.retryDelay(),
        properties.maxRetryDelay(),
        null);
  }
}
