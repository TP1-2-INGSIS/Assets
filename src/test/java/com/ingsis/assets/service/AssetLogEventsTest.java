package com.ingsis.assets.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.assets.persistence.AssetRecord;
import com.ingsis.assets.persistence.AssetRepository;
import com.ingsis.assets.storage.BlobStorage;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AssetLogEventsTest {

  private final AssetRepository repository = mock(AssetRepository.class);
  private final BlobStorage blobs = mock(BlobStorage.class);
  private final AssetService service = new AssetService(blobs, repository, "snippets");
  private final UUID id = UUID.randomUUID();

  @Test
  void createLogsStoredCreated(CapturedOutput output) {
    service.create(id, "abc".getBytes(), "text/plain");

    assertThat(output.getOut())
        .contains(
            "asset.stored snippetId=" + id + " sizeBytes=3 contentType=text/plain mode=created")
        .doesNotContain("abc");
    assertThat(MDC.get("snippetId")).isNull();
  }

  @Test
  void saveLogsCreatedThenReplaced(CapturedOutput output) {
    service.save(id, "abcd".getBytes(), "text/plain");
    when(repository.findById(id))
        .thenReturn(Optional.of(new AssetRecord(id, "snippets", id.toString(), "text/plain", 4)));
    service.save(id, "abcde".getBytes(), "text/plain");

    assertThat(output.getOut())
        .contains(
            "asset.stored snippetId=" + id + " sizeBytes=4 contentType=text/plain mode=created")
        .contains(
            "asset.stored snippetId=" + id + " sizeBytes=5 contentType=text/plain mode=replaced");
  }

  @Test
  void deleteLogsExistedTrueAndFalse(CapturedOutput output) {
    service.delete(id);
    when(repository.findById(id))
        .thenReturn(Optional.of(new AssetRecord(id, "snippets", id.toString(), null, 1)));
    service.delete(id);

    assertThat(output.getOut())
        .contains("asset.deleted snippetId=" + id + " existed=false")
        .contains("asset.deleted snippetId=" + id + " existed=true");
  }

  @Test
  void storageFailureLogsWarnAndRethrows(CapturedOutput output) {
    doThrow(new IllegalStateException("secret-sas-token"))
        .when(blobs)
        .put(any(), any(), any(), any());

    assertThatThrownBy(() -> service.save(id, "x".getBytes(), null))
        .isInstanceOf(IllegalStateException.class);

    assertThat(output.getOut())
        .contains("WARN")
        .contains(
            "asset.storage.failed snippetId=" + id + " operation=put error=IllegalStateException")
        .doesNotContain("secret-sas-token");
    assertThat(MDC.get("snippetId")).isNull();
  }
}
