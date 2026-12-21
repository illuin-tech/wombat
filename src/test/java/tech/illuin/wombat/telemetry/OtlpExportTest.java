package tech.illuin.wombat.telemetry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * A worker with OTLP export enabled pushes its metrics and logs to the per-signal endpoints of Prometheus' and Loki's OTLP
 * receivers, with the configured headers and the node's identity in the resource, and still serves /q/metrics. The sampled
 * metrics are pushed without their per-container tags (OtlpMeterFilter).
 */
@QuarkusTest
@TestProfile(OtlpExportTest.OtlpProfile.class)
class OtlpExportTest
{
    private static final Logger LOGGER = Logger.getLogger(OtlpExportTest.class);
    private static final String AUTHORIZATION = "Basic d29tYmF0OnNlY3JldA==";
    private static final long TIMEOUT_MILLIS = 20_000;

    @Inject
    MeterRegistry registry;

    @Test
    void worker_pushesItsMetricsOverOtlp() throws InterruptedException
    {
        Received metrics = awaitRequest("/api/v1/otlp/v1/metrics");

        assertEquals("application/x-protobuf", metrics.contentType());
        assertEquals(AUTHORIZATION, metrics.authorization());
        assertTrue(metrics.body().contains("wombat.mode"), "the resource names the node's mode");
        assertTrue(metrics.body().contains("worker"), "the node is a worker");
        assertTrue(metrics.body().contains("otlp-worker"), "the resource names the worker");
    }

    @Test
    void worker_pushesItsLogsOverOtlp() throws InterruptedException
    {
        LOGGER.info("otlp-export-test log line");

        Received logs = awaitRequest("/otlp/v1/logs");

        assertEquals(AUTHORIZATION, logs.authorization());
        assertTrue(logs.body().contains("otlp-worker"), "the resource names the worker");
    }

    @Test
    void worker_pushesItsSampledMetricsWithoutPerContainerTags() throws InterruptedException
    {
        for (String pod : List.of("otlp-test-pod-a", "otlp-test-pod-b"))
        {
            DistributionSummary.builder("wombat.k8s.container.cpu")
                .tag("wombat.environment", "otlp-test-env")
                .tag("wombat.k8s.namespace", "otlp-test-namespace")
                .tag("wombat.k8s.pod", pod)
                .tag("wombat.k8s.container", "otlp-test-container")
                .register(this.registry)
                .record(1_000_000);
        }

        Received metrics = awaitRequest("/api/v1/otlp/v1/metrics", r -> r.body().contains("wombat.k8s.container.cpu"));

        assertTrue(metrics.body().contains("otlp-test-namespace"), "the namespace is kept");
        assertFalse(metrics.body().contains("otlp-test-pod"), "the pods are aggregated");
        assertFalse(metrics.body().contains("otlp-test-container"), "the containers are aggregated");
        given().when().get("/q/metrics").then().statusCode(200).body(containsString("otlp-test-pod-a"));
    }

    @Test
    void worker_stillServesPrometheusMetrics()
    {
        given().when().get("/q/metrics").then().statusCode(200).body(containsString("jvm_"));
    }

    private static Received awaitRequest(String path) throws InterruptedException
    {
        return awaitRequest(path, r -> true);
    }

    private static Received awaitRequest(String path, Predicate<Received> matching) throws InterruptedException
    {
        long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            Optional<Received> found = OtlpReceiver.RECEIVED.stream().filter(r -> r.path().equals(path) && matching.test(r)).findFirst();
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(200);
        }
        List<String> paths = OtlpReceiver.RECEIVED.stream().map(Received::path).distinct().toList();
        throw new AssertionError("No OTLP request on " + path + " within " + TIMEOUT_MILLIS + "ms, received: " + paths);
    }

    record Received(String path, String contentType, String authorization, String body) {}

    public static class OtlpProfile implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            return Map.of(
                "wombat.mode", "worker",
                "wombat.worker.id", "otlp-worker",
                "wombat.worker.aggregator.url", "http://localhost:0",
                "wombat.worker.aggregator.api-key", "unused",
                "quarkus.otel.sdk.disabled", "false",
                "quarkus.otel.exporter.otlp.headers", "authorization=" + AUTHORIZATION,
                "quarkus.otel.metric.export.interval", "500ms",
                "quarkus.otel.blrp.schedule.delay", "200ms"
            );
        }

        @Override
        public List<TestResourceEntry> testResources()
        {
            return List.of(new TestResourceEntry(OtlpReceiver.class));
        }
    }

    /* Records every OTLP request and answers with an empty (valid) protobuf response. */
    public static class OtlpReceiver implements QuarkusTestResourceLifecycleManager
    {
        static final Queue<Received> RECEIVED = new ConcurrentLinkedQueue<>();
        private HttpServer server;

        @Override
        public Map<String, String> start()
        {
            try {
                this.server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
                this.server.createContext("/", OtlpReceiver::record);
                this.server.start();
                String base = "http://localhost:" + this.server.getAddress().getPort();
                return Map.of(
                    "quarkus.otel.exporter.otlp.metrics.endpoint", base + "/api/v1/otlp",
                    "quarkus.otel.exporter.otlp.logs.endpoint", base + "/otlp"
                );
            }
            catch (IOException e) {
                throw new IllegalStateException("Could not start the OTLP receiver", e);
            }
        }

        @Override
        public void stop()
        {
            if (this.server != null) {
                this.server.stop(0);
            }
        }

        private static void record(HttpExchange exchange) throws IOException
        {
            try (InputStream body = exchange.getRequestBody()) {
                RECEIVED.add(new Received(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    new String(body.readAllBytes(), StandardCharsets.ISO_8859_1)
                ));
                exchange.getResponseHeaders().add("Content-Type", "application/x-protobuf");
                exchange.sendResponseHeaders(200, -1);
            }
            finally {
                exchange.close();
            }
        }
    }
}
