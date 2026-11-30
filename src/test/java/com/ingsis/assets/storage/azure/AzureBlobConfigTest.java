package com.ingsis.assets.storage.azure;

import static org.assertj.core.api.Assertions.assertThat;

import com.azure.core.util.HttpClientOptions;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.common.policy.RequestRetryOptions;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/** The production defaults in application.properties and how they reach the SDK. */
class AzureBlobConfigTest {

  private static AzureBlobProperties productionDefaults() throws Exception {
    StandardEnvironment environment = new StandardEnvironment();
    new PropertiesPropertySourceLoader()
        .load("application", new ClassPathResource("application.properties"))
        .forEach(source -> environment.getPropertySources().addLast(source));
    return Binder.get(environment)
        .bind("azure.storage.client", AzureBlobProperties.class)
        .orElseThrow(IllegalStateException::new);
  }

  @Test
  void defaultsBoundTheTimeASnippetServiceRequestWaits() throws Exception {
    AzureBlobProperties defaults = productionDefaults();

    assertThat(defaults.connectTimeout()).isEqualTo(Duration.ofSeconds(3));
    assertThat(defaults.responseTimeout()).isEqualTo(Duration.ofSeconds(5));
    assertThat(defaults.maxTries()).isEqualTo(3);
    assertThat(defaults.retryDelay()).isEqualTo(Duration.ofMillis(200));
    assertThat(defaults.maxRetryDelay()).isEqualTo(Duration.ofSeconds(1));
    assertThat(defaults.operationTimeout()).isEqualTo(Duration.ofSeconds(8));
  }

  @Test
  void httpClientGetsConnectAndPerAttemptTimeouts() throws Exception {
    HttpClientOptions options = AzureBlobConfig.httpClientOptions(productionDefaults());

    assertThat(options.getConnectTimeout()).isEqualTo(Duration.ofSeconds(3));
    assertThat(options.getResponseTimeout()).isEqualTo(Duration.ofSeconds(5));
    assertThat(options.getReadTimeout()).isEqualTo(Duration.ofSeconds(5));
    assertThat(options.getWriteTimeout()).isEqualTo(Duration.ofSeconds(5));
  }

  @Test
  void retryPolicyIsExponentialAndBounded() throws Exception {
    RequestRetryOptions retry = AzureBlobConfig.retryOptions(productionDefaults());

    assertThat(retry.getMaxTries()).isEqualTo(3);
    assertThat(retry.getTryTimeoutDuration()).isEqualTo(Duration.ofSeconds(5));
    assertThat(retry.getRetryDelay()).isEqualTo(Duration.ofMillis(200));
    assertThat(retry.getMaxRetryDelay()).isEqualTo(Duration.ofSeconds(1));
  }

  @Test
  void beanBuildsAClientForTheConnectionString() throws Exception {
    try (FakeBlobEndpoint endpoint = new FakeBlobEndpoint()) {
      BlobServiceClient client =
          new AzureBlobConfig()
              .blobServiceClient(endpoint.connectionString(), productionDefaults());

      assertThat(client.getAccountName()).isEqualTo("devstoreaccount1");
    }
  }
}
