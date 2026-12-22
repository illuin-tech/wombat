# Telemetry of Wombat itself

Wombat has its own metrics (JVM, HTTP server, datasources, Wombat's meters) and logs, there are two ways to collect them:
* **pull**: Prometheus scrapes `/q/metrics`, and a log collector reads the container's stdout. This is always on, and enough for a single instance
* **push over OTLP**: each instance sends its metrics and logs to an [OpenTelemetry](https://opentelemetry.io/) (OTLP) endpoint. This is off by default

Pushing is a good fit for a [distributed setup](distributed.md): workers on other clusters can push to a single backend next to the aggregator, without an agent beside them or anything to scrape across networks.

Both can be used at once, `/q/metrics` is still served when the export is on.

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

Or with environment variables, e.g. in Kubernetes:

| Variable                                       | Example                                            |
|------------------------------------------------|----------------------------------------------------|
| `QUARKUS_OTEL_SDK_DISABLED`                    | `false`                                            |
| `QUARKUS_OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`  | `https://telemetry.example.com/api/v1/otlp`        |
| `QUARKUS_OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`     | `https://telemetry.example.com/otlp`               |
| `QUARKUS_OTEL_EXPORTER_OTLP_HEADERS`           | `authorization=Basic …` (from a Secret)            |

If you have a single OTLP endpoint for both signals (e.g. an OpenTelemetry Collector or Grafana Alloy), you only need to set `quarkus.otel.exporter.otlp.endpoint`.

The export goes over HTTP (`http/protobuf`), which is what the Prometheus and Loki receivers accept.
For a gRPC receiver, set `quarkus.otel.exporter.otlp.protocol=grpc`.

> 💡 Only metrics and logs are exported, not traces.

## Telling the nodes apart

Each instance adds its identity to the OpenTelemetry resource of everything it exports:

| Attribute             | Value                                                   |
|-----------------------|---------------------------------------------------------|
| `service.name`        | `wombat` (`quarkus.application.name`)                   |
| `service.instance.id` | one per instance                                        |
| `wombat.mode`         | `standalone`, `aggregator` or `worker`                  |
| `wombat.worker.id`    | the worker's `wombat.worker.id`, on workers only        |

You can add your own with `quarkus.otel.resource.attributes`, e.g. `cluster=paris`.

### In Prometheus

By default, resource attributes go to the `target_info` series.
To get them as labels on every series instead, you need to promote them:

```yaml
otlp:
  promote_resource_attributes: [wombat.mode, wombat.worker.id]
```

With the Prometheus Operator, this is `spec.otlp.promoteResourceAttributes`.

### In Loki

By default, `service.name` becomes a stream label.
To do the same with `wombat.worker.id`, add it to `limits_config.otlp_config.resource_attributes`.

## Receivers

* **Prometheus**: start it with `--web.enable-otlp-receiver` (or `spec.enableOTLPReceiver: true` with the Prometheus Operator), metrics are received on `/api/v1/otlp/v1/metrics`
* **Loki 3**: OTLP is on by default, logs are received on `/otlp/v1/logs`

> 🚨 Both receivers trust their callers.
> If you expose them outside the cluster, put them behind an ingress with authentication and set the matching `headers` on the instances.

## Limits

* **outages**: the exporter only retries and buffers in memory, so you will lose what was produced if the endpoint stays unreachable for longer than its retries, or if the instance stops before its buffer is sent
* **metric names**: metrics go through Micrometer's OpenTelemetry bridge, then get translated by the receiver. Prometheus adds unit and `_total` suffixes for instance, so names can differ slightly from those of `/q/metrics`
