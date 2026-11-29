package com.ingsis.assets.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ingsis.assets.persistence.AssetRecord;
import com.ingsis.assets.persistence.AssetRepository;
import com.ingsis.assets.storage.BlobStorage;
import com.ingsis.assets.storage.StoredBlob;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/** Service tests against H2 and the in-memory blob storage (test profile). */
@SpringBootTest
@ActiveProfiles("test")
class AssetServiceTest {

  @Autowired private AssetService service;
  @Autowired private AssetRepository repository;

  @Test
  void saveCreatesThenReplaces() {
    UUID id = UUID.randomUUID();

    assertTrue(service.save(id, "one".getBytes(), "text/plain"));
    assertFalse(service.save(id, "second".getBytes(), "text/x-ps"));

    AssetRecord record = repository.findById(id).orElseThrow();
    assertEquals("snippets", record.getContainer());
    assertEquals(id.toString(), record.getBlobName());
    assertEquals("text/x-ps", record.getContentType());
    assertEquals(6, record.getSize());
    assertNotNull(record.getCreatedAt());
    assertNotNull(record.getUpdatedAt());
    assertEquals(id, record.getSnippetId());
  }

  @Test
  void createStoresRecordAndBlob() {
    UUID id = UUID.randomUUID();

    service.create(id, "one".getBytes(), "text/plain");

    assertEquals(3, repository.findById(id).orElseThrow().getSize());
    assertArrayEquals("one".getBytes(), service.find(id).orElseThrow().content());
  }

  @Test
  void createFailsWhenRecordAlreadyExistsAndKeepsOriginalContent() {
    UUID id = UUID.randomUUID();
    service.create(id, "one".getBytes(), "text/plain");

    assertThrows(
        AssetAlreadyExistsException.class,
        () -> service.create(id, "two".getBytes(), "text/plain"));

    assertArrayEquals("one".getBytes(), service.find(id).orElseThrow().content());
  }

  @Test
  void createMapsPrimaryKeyViolationFromConcurrentInsertToConflict() {
    AssetRepository repo = mock(AssetRepository.class);
    BlobStorage blobs = mock(BlobStorage.class);
    UUID id = UUID.randomUUID();
    when(repo.existsById(id)).thenReturn(false);
    when(repo.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("asset_records_pkey"));
    AssetService racing = new AssetService(blobs, repo, "snippets");

    AssetAlreadyExistsException ex =
        assertThrows(
            AssetAlreadyExistsException.class, () -> racing.create(id, "x".getBytes(), null));

    assertEquals(id, ex.getSnippetId());
    verifyNoInteractions(blobs);
  }

  @Test
  void putUpsertsWhenMissing() {
    UUID id = UUID.randomUUID();
    assertTrue(service.save(id, "a".getBytes(), null));
  }

  @Test
  void findReturnsStoredContent() {
    UUID id = UUID.randomUUID();
    service.save(id, "hello".getBytes(), "text/plain");

    StoredBlob blob = service.find(id).orElseThrow();

    assertArrayEquals("hello".getBytes(), blob.content());
    assertEquals("text/plain", blob.contentType());
  }

  @Test
  void findReturnsEmptyWhenUnknown() {
    assertEquals(Optional.empty(), service.find(UUID.randomUUID()));
  }

  @Test
  void deleteRemovesBlobAndRecord() {
    UUID id = UUID.randomUUID();
    service.save(id, "x".getBytes(), null);

    assertTrue(service.delete(id));

    assertTrue(repository.findById(id).isEmpty());
    assertTrue(service.find(id).isEmpty());
  }

  @Test
  void deleteReturnsFalseWhenUnknown() {
    assertFalse(service.delete(UUID.randomUUID()));
  }
}
