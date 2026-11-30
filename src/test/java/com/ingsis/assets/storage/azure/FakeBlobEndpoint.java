package com.ingsis.assets.storage.azure;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal Blob Storage endpoint on a local port, so the real Azure SDK (pipeline, retry policy,
 * Netty HTTP client and its timeouts) runs against scripted answers without Azurite or Docker.
 */
final class FakeBlobEndpoint implements AutoCloseable {

  /** Throwaway account; the key is a dummy base64 value, the fake does not check signatures. */
  private static final String ACCOUNT = "devstoreaccount1";

  private static final String DUMMY_KEY = "ZmFrZS1ibG9iLWVuZHBvaW50LWtleQ==";

  /** One recorded request. */
  record Request(
      String method, String path, String query, Map<String, List<String>> headers, byte[] body) {

    String header(String name) {
      for (Map.Entry<String, List<String>> e : headers.entrySet()) {
        if (e.getKey().equalsIgnoreCase(name)) {
          return e.getValue().get(0);
        }
      }
      return null;
    }
  }

  /** One scripted answer. {@code hang} keeps the request open until the endpoint is closed. */
  record Answer(int status, Map<String, String> headers, byte[] body, boolean hang) {}

  private final HttpServer server;
  private final ExecutorService executor = Executors.newCachedThreadPool();
  private final Deque<Answer> answers = new ArrayDeque<>();
  private final List<Request> requests = new CopyOnWriteArrayList<>();
  private final CountDownLatch release = new CountDownLatch(1);
  private Answer fallback = status(500, null);

  FakeBlobEndpoint() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.setExecutor(executor);
    server.createContext("/", this::handle);
    server.start();
  }

  String connectionString() {
    return "DefaultEndpointsProtocol=http;AccountName="
        + ACCOUNT
        + ";AccountKey="
        + DUMMY_KEY
        + ";BlobEndpoint=http://127.0.0.1:"
        + server.getAddress().getPort()
        + "/"
        + ACCOUNT
        + ";";
  }

  /** Queues answers, consumed one per request in order. */
  synchronized FakeBlobEndpoint then(Answer... next) {
    answers.addAll(List.of(next));
    return this;
  }

  /** Answer used once the queue is empty. */
  synchronized FakeBlobEndpoint always(Answer answer) {
    fallback = answer;
    return this;
  }

  List<Request> requests() {
    return requests;
  }

  static Answer status(int status, String errorCode) {
    if (errorCode == null) {
      return new Answer(status, Map.of(), new byte[0], false);
    }
    byte[] body =
        ("<?xml version=\"1.0\" encoding=\"utf-8\"?><Error><Code>"
                + errorCode
                + "</Code><Message>fake</Message></Error>")
            .getBytes(StandardCharsets.UTF_8);
    return new Answer(
        status,
        Map.of("x-ms-error-code", errorCode, "Content-Type", "application/xml"),
        body,
        false);
  }

  static Answer blob(byte[] content, String contentType) {
    return new Answer(
        200,
        Map.of(
            "Content-Type", contentType, "x-ms-blob-type", "BlockBlob", "Accept-Ranges", "bytes"),
        content,
        false);
  }

  static Answer hang() {
    return new Answer(0, Map.of(), new byte[0], true);
  }

  private void handle(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readAllBytes();
    requests.add(
        new Request(
            exchange.getRequestMethod(),
            exchange.getRequestURI().getPath(),
            exchange.getRequestURI().getQuery(),
            Map.copyOf(exchange.getRequestHeaders()),
            body));
    Answer answer;
    synchronized (this) {
      answer = answers.isEmpty() ? fallback : answers.poll();
    }
    if (answer.hang()) {
      try {
        release.await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      exchange.close();
      return;
    }
    exchange.getResponseHeaders().add("x-ms-request-id", "fake-" + requests.size());
    exchange.getResponseHeaders().add("x-ms-version", "2025-11-05");
    exchange.getResponseHeaders().add("ETag", "\"0x8DCAFE\"");
    exchange
        .getResponseHeaders()
        .add(
            "Last-Modified",
            DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC)));
    answer.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
    boolean noBody = answer.body().length == 0 || "HEAD".equals(exchange.getRequestMethod());
    exchange.sendResponseHeaders(answer.status(), noBody ? -1 : answer.body().length);
    if (!noBody) {
      exchange.getResponseBody().write(answer.body());
    }
    exchange.close();
  }

  @Override
  public void close() {
    release.countDown();
    server.stop(0);
    executor.shutdownNow();
  }
}
