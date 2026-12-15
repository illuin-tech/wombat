# Telemetry of Wombat itself

Wombat's own metrics (JVM, HTTP server, datasources, Wombat's meters) and logs can be collected in two ways:

- **Pull:** Prometheus scrapes `/q/metrics`, and a log collector reads the container's stdout. This is always on, and it is enough for a single instance.
- **Push over OTLP:** each instance sends its metrics and logs to an [OpenTelemetry](https://opentelemetry.io/) (OTLP) endpoint itself. This is off by default. It suits a [distributed setup](distributed.md): workers on other clusters push to one backend next to the aggregator, with no agent beside them and nothing to scrape across networks.

## Enabling the OTLP export

The export is configured with the standard [Quarkus OpenTelemetry properties](https://quarkus.io/guides/opentelemetry#configuration-reference):

```yaml
quarkus:
  otel:
    sdk:
      disabled: false  # off by default
    exporter:
      otlp:
        # One endpoint per signal: the exporter appends /v1/metrics and /v1/logs to it
        metrics:
          endpoint: "https://telemetry.example.com/api/v1/otlp"  # Prometheus' OTLP receiver
        logs:
          endpoint: "https://telemetry.example.com/otlp"         # Loki's OTLP receiver
        # Sent with every export, e.g. the basic auth of the endpoint's ingress
        headers: "authorization=Basic <base64 of user:password>"
    metric:
      export:
        interval: 60s  # the default
```

As environment variables, e.g. in Kubernetes:

| Variable                                       | Example                                            |
|------------------------------------------------|----------------------------------------------------|
| `QUARKUS_OTEL_SDK_DISABLED`                    | `false`                                            |
| `QUARKUS_OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`  | `https://telemetry.example.com/api/v1/otlp`        |
| `QUARKUS_OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`     | `https://telemetry.example.com/otlp`               |
| `QUARKUS_OTEL_EXPORTER_OTLP_HEADERS`           | `authorization=Basic …` (from a Secret)            |

With a single OTLP endpoint for both signals, such as an OpenTelemetry Collector or Grafana Alloy, set `quarkus.otel.exporter.otlp.endpoint` alone.

The export is over HTTP (`http/protobuf`), the protocol that Prometheus' and Loki's receivers accept. Set `quarkus.otel.exporter.otlp.protocol=grpc` for a gRPC receiver. Traces are not exported.

`/q/metrics` is still served with the export on: both can be used at once.

## Telling the nodes apart

Each instance adds its identity to the OpenTelemetry resource of everything it exports:

| Attribute             | Value                                                   |
|-----------------------|---------------------------------------------------------|
| `service.name`        | `wombat` (`quarkus.application.name`)                   |
| `service.instance.id` | one per instance                                        |
| `wombat.mode`         | `standalone`, `aggregator` or `worker`                  |
| `wombat.worker.id`    | the worker's `wombat.worker.id`, on workers only        |

Add your own attributes with `quarkus.otel.resource.attributes`, e.g. `cluster=paris`.

**In Prometheus,** resource attributes go to the `target_info` series by default. To get them as labels on every series instead, promote them:

```yaml
otlp:
  promote_resource_attributes: [wombat.mode, wombat.worker.id]
```

With the Prometheus Operator, this is `spec.otlp.promoteResourceAttributes`.

**In Loki,** `service.name` becomes a stream label by default. List `wombat.worker.id` in `limits_config.otlp_config.resource_attributes` to make it one too.

## Receivers

- **Prometheus:** start it with `--web.enable-otlp-receiver`, or set `spec.enableOTLPReceiver: true` with the Prometheus Operator. Metrics are received on `/api/v1/otlp/v1/metrics`.
- **Loki 3:** OTLP is on by default. Logs are received on `/otlp/v1/logs`.
- Both receivers trust their callers. When they are exposed outside the cluster, put them behind an ingress with authentication, and set the matching `headers` on the instances.

## Limits

- **Outages:** the exporter retries and buffers in memory only. Metrics and logs produced while the endpoint is unreachable for longer than its retries are lost, and so are those still buffered when the instance stops.
- **Metric names:** metrics are converted by Micrometer's OpenTelemetry bridge, then translated by the receiver. Prometheus adds unit and `_total` suffixes, so names can differ slightly from those of `/q/metrics`.
