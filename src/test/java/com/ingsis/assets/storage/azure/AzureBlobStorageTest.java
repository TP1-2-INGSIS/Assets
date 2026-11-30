package com.ingsis.assets.storage.azure;

import static com.ingsis.assets.storage.azure.FakeBlobEndpoint.blob;
import static com.ingsis.assets.storage.azure.FakeBlobEndpoint.hang;
import static com.ingsis.assets.storage.azure.FakeBlobEndpoint.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.azure.storage.blob.models.BlobStorageException;
import com.ingsis.assets.storage.StoredBlob;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The adapter with the real SDK client built by {@link AzureBlobConfig} (retry policy, Netty HTTP
 * client and timeouts included), talking to a scripted local endpoint.
 */
class AzureBlobStorageTest {

  /** Fast settings so retry and timeout tests take about a second. */
  private static final AzureBlobProperties FAST =
      new AzureBlobProperties(
          Duration.ofSeconds(1),
          Duration.ofMillis(300),
          3,
          Duration.ofMillis(20),
          Duration.ofMillis(50),
          Duration.ofSeconds(5));

  private FakeBlobEndpoint endpoint;

  @BeforeEach
  void setUp() throws Exception {
    endpoint = new FakeBlobEndpoint();
  }

  @AfterEach
  void tearDown() {
    endpoint.close();
  }

  private AzureBlobStorage storage(AzureBlobProperties properties) {
    return new AzureBlobStorage(
        AzureBlobConfig.clientBuilder(endpoint.connectionString(), properties).buildClient(),
        properties);
  }

  @Test
  void putUploadsContentAndContentTypeInOneRequest() {
    endpoint.then(status(201, null));

    storage(FAST).put("snippets", "k", "let a = 1;".getBytes(StandardCharsets.UTF_8), "text/plain");

    assertThat(endpoint.requests()).hasSize(1);
    FakeBlobEndpoint.Request request = endpoint.requests().get(0);
    assertThat(request.method()).isEqualTo("PUT");
    assertThat(request.path()).isEqualTo("/devstoreaccount1/snippets/k");
    assertThat(request.header("x-ms-blob-type")).isEqualTo("BlockBlob");
    assertThat(request.header("x-ms-blob-content-type")).isEqualTo("text/plain");
    assertThat(request.header("If-None-Match")).isNull();
    assertThat(new String(request.body(), StandardCharsets.UTF_8)).isEqualTo("let a = 1;");
  }

  @Test
  void putWithoutContentTypeSendsNoContentTypeHeader() {
    endpoint.then(status(201, null));

    storage(FAST).put("snippets", "k", new byte[] {1, 2}, null);

    assertThat(endpoint.requests().get(0).header("x-ms-blob-content-type")).isNull();
  }

  @Test
  void putCreatesTheContainerWhenMissingAndRetriesOnce() {
    endpoint.then(status(404, "ContainerNotFound"), status(201, null), status(201, null));

    storage(FAST).put("snippets", "k", new byte[] {1}, "text/plain");

    assertThat(endpoint.requests()).hasSize(3);
    assertThat(endpoint.requests().get(1).path()).isEqualTo("/devstoreaccount1/snippets");
    assertThat(endpoint.requests().get(1).query()).contains("restype=container");
    assertThat(endpoint.requests().get(2).path()).isEqualTo("/devstoreaccount1/snippets/k");
  }

  @Test
  void putPropagatesOtherStorageErrorsWithoutRetrying() {
    endpoint.then(status(403, "AuthenticationFailed"));

    assertThatThrownBy(() -> storage(FAST).put("snippets", "k", new byte[] {1}, null))
        .isInstanceOf(BlobStorageException.class);
    assertThat(endpoint.requests()).hasSize(1);
  }

  @Test
  void transientErrorsAreRetried() {
    endpoint.then(status(503, "ServerBusy"), status(500, "InternalError"), status(201, null));

    storage(FAST).put("snippets", "k", new byte[] {1}, null);

    assertThat(endpoint.requests()).hasSize(3);
  }

  @Test
  void getDownloadsContentAndTypeInOneRequest() {
    endpoint.then(blob(new byte[] {7, 8}, "text/plain"));

    StoredBlob stored = storage(FAST).get("snippets", "k").orElseThrow();

    assertThat(stored.content()).containsExactly(7, 8);
    assertThat(stored.contentType()).isEqualTo("text/plain");
    assertThat(endpoint.requests()).hasSize(1);
    assertThat(endpoint.requests().get(0).method()).isEqualTo("GET");
  }

  @Test
  void getReturnsEmptyWhenBlobOrContainerIsMissing() {
    endpoint.then(status(404, "BlobNotFound"), status(404, "ContainerNotFound"));
    AzureBlobStorage storage = storage(FAST);

    assertThat(storage.get("snippets", "k")).isEqualTo(Optional.empty());
    assertThat(storage.get("snippets", "k")).isEqualTo(Optional.empty());
  }

  @Test
  void getPropagatesOtherStorageErrors() {
    endpoint.then(status(403, "AuthorizationFailure"));

    assertThatThrownBy(() -> storage(FAST).get("snippets", "k"))
        .isInstanceOf(BlobStorageException.class);
  }

  @Test
  void deleteReportsWhetherTheBlobExisted() {
    endpoint.then(status(202, null), status(404, "BlobNotFound"));
    AzureBlobStorage storage = storage(FAST);

    assertThat(storage.delete("snippets", "k")).isTrue();
    assertThat(storage.delete("snippets", "k")).isFalse();
    assertThat(endpoint.requests().get(0).method()).isEqualTo("DELETE");
  }

  @Test
  void hangingStorageFailsAfterMaxTriesResponseTimeouts() {
    endpoint.always(hang());
    long start = System.nanoTime();

    assertThatThrownBy(() -> storage(FAST).get("snippets", "k")).isInstanceOf(Exception.class);

    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
    assertThat(endpoint.requests()).hasSize(3);
    assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
  }

  @Test
  void operationTimeoutCapsTheWholeCallIncludingRetries() {
    endpoint.always(hang());
    AzureBlobProperties slowTries =
        new AzureBlobProperties(
            Duration.ofSeconds(1),
            Duration.ofSeconds(10),
            3,
            Duration.ofMillis(20),
            Duration.ofMillis(50),
            Duration.ofMillis(500));
    AzureBlobStorage storage = storage(slowTries);
    long start = System.nanoTime();

    assertThatThrownBy(() -> storage.put("snippets", "k", new byte[] {1}, null))
        .isInstanceOf(Exception.class);
    assertThatThrownBy(() -> storage.delete("snippets", "k")).isInstanceOf(Exception.class);

    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
    assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
  }
}
