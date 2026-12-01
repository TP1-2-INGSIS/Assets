package com.ingsis.assets.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class AssetLogAfterCommitTest {

  @Autowired private AssetService service;
  @Autowired private PlatformTransactionManager transactionManager;

  @Test
  void rolledBackStoreIsNotLogged(CapturedOutput output) {
    UUID id = UUID.randomUUID();
    new TransactionTemplate(transactionManager)
        .executeWithoutResult(status -> {
          service.save(id, "abc".getBytes(), "text/plain");
          status.setRollbackOnly();
        });

    assertThat(output.getOut()).doesNotContain("asset.stored snippetId=" + id);
  }

  @Test
  void committedStoreIsLoggedWithPlainContentTypeOnly(CapturedOutput output) {
    UUID id = UUID.randomUUID();
    service.save(id, "abc".getBytes(), "text/plain; charset=secret-param");

    assertThat(output.getOut())
        .contains("asset.stored snippetId=" + id + " sizeBytes=3 contentType=other mode=created")
        .doesNotContain("secret-param");
  }

  @Test
  void committedStoreKeepsAPlainContentType(CapturedOutput output) {
    UUID id = UUID.randomUUID();
    service.save(id, "abc".getBytes(), "text/plain");

    assertThat(output.getOut()).contains("snippetId=" + id + " sizeBytes=3 contentType=text/plain");
  }
}
