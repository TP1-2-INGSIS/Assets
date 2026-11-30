package com.ingsis.assets.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The real filter in front of the real application (test profile: H2 + in-memory blobs). */
@SpringBootTest
@ActiveProfiles("test")
class InternalAuthIntegrationTest {

  /** Same value as internal-auth.token in application-test.properties. */
  private static final String TOKEN = "test-internal-token-0123456789abcdef";

  @Autowired private WebApplicationContext context;

  @Autowired
  @Qualifier("internalAuthFilter")
  private FilterRegistrationBean<?> registration;

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilter(registration.getFilter(), "/*")
            .build();
  }

  @Test
  void requestWithoutTokenGets401ProblemDetail() throws Exception {
    UUID id = UUID.randomUUID();
    mvc.perform(post("/v1/assets/" + id).contentType(MediaType.TEXT_PLAIN).content("x"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.title").value("Unauthorized"))
        .andExpect(jsonPath("$.detail").value("Missing or invalid X-Internal-Token header"))
        .andExpect(jsonPath("$.instance").value("/v1/assets/" + id));
  }

  @Test
  void requestWithWrongTokenGets401() throws Exception {
    mvc.perform(get("/v1/assets/" + UUID.randomUUID()).header(InternalAuthFilter.HEADER, "nope"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));
  }

  @Test
  void requestWithTokenReachesTheApi() throws Exception {
    UUID id = UUID.randomUUID();
    mvc.perform(
            post("/v1/assets/" + id)
                .header(InternalAuthFilter.HEADER, TOKEN)
                .contentType(MediaType.TEXT_PLAIN)
                .content("let a = 1;"))
        .andExpect(status().isCreated());
    mvc.perform(get("/v1/assets/" + id).header(InternalAuthFilter.HEADER, TOKEN))
        .andExpect(status().isOk())
        .andExpect(content().string("let a = 1;"));
  }

  @Test
  void healthProbesDoNotNeedTheToken() throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
  }

  @Test
  void otherActuatorPathsNeedTheToken() throws Exception {
    mvc.perform(get("/actuator")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
  }
}
