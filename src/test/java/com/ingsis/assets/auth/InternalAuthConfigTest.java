package com.ingsis.assets.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Startup behavior: fail fast without a token, WARN when disabled, never log the token. */
@ExtendWith(OutputCaptureExtension.class)
class InternalAuthConfigTest {

  private static final String TOKEN = "a-long-random-token-0123456789abcdef";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withBean(
              "handlerExceptionResolver",
              HandlerExceptionResolver.class,
              () -> (request, response, handler, ex) -> null)
          .withUserConfiguration(InternalAuthConfig.class);

  @Test
  void registersTheFilterByDefaultWhenTheTokenIsSet(CapturedOutput output) {
    runner
        .withPropertyValues("internal-auth.token=" + TOKEN)
        .run(context -> {
          assertThat(context).hasNotFailed();
          FilterRegistrationBean<?> registration = context.getBean(FilterRegistrationBean.class);
          assertThat(registration.getFilter()).isInstanceOf(InternalAuthFilter.class);
          assertThat(registration.getUrlPatterns()).containsExactly("/*");
        });
    assertThat(output).doesNotContain(TOKEN).doesNotContain("WARN");
  }

  @Test
  void refusesToStartWithoutToken() {
    runner.run(context ->
        assertThat(context)
            .hasFailed()
            .getFailure()
            .rootCause()
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("INTERNAL_API_TOKEN is not set"));
  }

  @Test
  void refusesToStartWithBlankToken() {
    runner
        .withPropertyValues("internal-auth.enabled=true", "internal-auth.token=   ")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void disabledSkipsTheFilterAndWarnsOnce(CapturedOutput output) {
    runner
        .withPropertyValues("internal-auth.enabled=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
        });
    assertThat(output).containsOnlyOnce("Internal authentication is DISABLED");
  }

  @Test
  void shortTokenStartsWithWarningAndWithoutLoggingIt(CapturedOutput output) {
    String shortToken = "short-but-set";
    runner
        .withPropertyValues("internal-auth.token=" + shortToken)
        .run(context -> assertThat(context).hasNotFailed());
    assertThat(output).contains("shorter than 32 characters").doesNotContain(shortToken);
  }

  @Test
  void propertiesNeverPrintTheToken() {
    assertThat(new InternalAuthProperties(true, TOKEN).toString())
        .doesNotContain(TOKEN)
        .contains("enabled=true");
  }
}
