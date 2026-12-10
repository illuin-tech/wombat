# Distributed setup

A single Wombat can sample every environment it reaches. When environments live in networks it cannot reach (separate
clusters, private VPCs), run a **worker** next to each of them and have them push their metrics to one **aggregator**,
which serves the dashboard and the HTTP API for all of them.

```mermaid
flowchart LR
    subgraph ENV_A[Environment A]
        WORKER_A[Worker\nsources + push]
    end
    subgraph ENV_B[Environment B]
        WORKER_B[Worker\nsources + push]
    end
    AGGREGATOR[Aggregator\nPOST /api/workers/$worker/metrics]
    DB[(Metrics DB)]

    WORKER_A -->|every 5 minutes| AGGREGATOR
    WORKER_B -->|every 5 minutes| AGGREGATOR
    AGGREGATOR ==> DB
```

Every instance runs the same image, in one of three modes set by `wombat.mode` (`WOMBAT_MODE`):

| Mode                   | Samples its environments | Writes metrics to   | Accepts `POST /api/workers/{worker}/metrics` |
|------------------------|--------------------------|---------------------|-----------------------------|
| `standalone` (default) | ✓                        | its database        |                             |
| `aggregator`           |                          | its database        | ✓                           |
| `worker`               | ✓                        | the aggregator      |                             |

### Features

The mode also sets which functionalities an instance serves:

| Feature     | Serves                                                                         | `standalone` | `aggregator` | `worker` |
|-------------|--------------------------------------------------------------------------------|--------------|--------------|----------|
| `ui`        | the web UI and its dashboards, `GET /api/app`                                  | ✓            | ✓            |          |
| `api-read`  | `/api/impact`, `/api/simulation`, `/api/environments`, `/api/assets`, `/api/modules` | ✓            | ✓            |          |
| `api-write` | `POST /api/workers/{worker}/metrics`, `PUT /api/workers/{worker}/environments`, `POST /api/workers/{worker}/profiles` |              | ✓            |          |
| `admin`     | `/api/users`, `/api/keys`, `/api/secrets`                                      | ✓            | ✓            |          |

A worker whose environments are also [managed through its API](#environments-managed-through-the-api) serves
`/api/environments` and `/api/assets`, and nothing else.

`api-write` only covers what workers push, so only an aggregator serves it. The endpoints managing an instance (users,
API keys, secrets) write too, but fall under `admin`, so that a standalone instance can still be administered.

The endpoints of a disabled feature are not registered: they answer `404` and are left out of the OpenAPI document
(`/api/openapi`). `/q/*` is never gated: a worker serves nothing else, so it needs no authentication. The features are
resolved once at startup and logged.

## Aggregator

```sh
WOMBAT_MODE=aggregator
```

An aggregator stores and serves what its workers send: the environments they declare, on
`PUT /api/workers/{worker}/environments`, the metrics they sample, on `POST /api/workers/{worker}/metrics`, and the profiles they
infer, on `POST /api/workers/{worker}/profiles` (see [inferred profiles](#inferred-profiles)). It samples nothing
itself, not even the assets of its own environments file: to also sample environments next to the aggregator, run a
worker there.

The endpoints require the `api.environment.write` and `api.metric.write` permissions: create an API key
holding both for the workers, from the **API keys** page or `POST /api/keys`.

A worker already aggregated its metrics over its own 5-minute sampling window, so the aggregator saves them to its
database as soon as it receives them, as they are, at the start of the worker's window (`window.start`, on the worker's
clock). They are then compacted like any other row (see [compaction](compaction.md)), including those of a window the
aggregator already compacted.

The asset types must be ones the aggregator has an active module for: the metrics of an asset whose type has none are
skipped and reported back to the worker in the response status, while the other metrics of the request are saved. A
malformed request (e.g. an unknown metric family, a missing asset, a missing or reversed window) is still rejected with
`400`, and nothing from it is saved.

A module turned off on the aggregator, from **Settings > Modules**, applies to the next push: no core redeploy is needed
for the metrics of its assets to be skipped. See [modules](modules.md).

### Declared environments

Each provisioned asset belongs to the declaration it comes from: the aggregator's own `wombat.monitor.environments-file`, if
it has one (see [provisioning](provisioning.md)), or one worker. The aggregator also holds the environments and assets
created from its pages or its API, which no declaration touches.
The aggregator identifies the assets of a worker as `workerId.assetId` (e.g. `east.cluster`): two workers declaring the
same asset id declare two assets, listed apart on the dashboard, whose metrics stay apart. The metrics a worker pushes
go to its own assets the same way.
Declarations can share an environment: the aggregator's file typically holds the assets without a source, such as
Anthropic, whose activity is queried from its usage API by the instance evaluating it, next to the clusters a worker
declares in the same environment.

* A worker's declaration replaces its previous one: the assets it no longer declares are deleted, the others created or
  updated, with their history recorded like those of the file.
* Declaring an asset whose `workerId.assetId` the aggregator's file already declares is rejected with `409`, and nothing
  from that declaration is applied. The aggregator's file takes over such assets at its next startup instead.
* A worker only declares assets it samples: each must have an asset type the aggregator has a module for, and be
  monitorable. Anything else (an unknown type, an asset without a source such as Anthropic) is rejected with `400`, and
  nothing from that declaration is applied. Assets without a source belong in the aggregator's file.
* An asset whose module the aggregator disabled is still declared: its metrics are skipped when pushed, see above.
* The aggregator does not check the secrets of declared assets: those of a sampled asset (e.g. a Prometheus password)
  are used by its source, on the worker, and the aggregator does not need to know them.
* An environment is disabled once no declaration holds it, nor any of its assets.

### Inferred profiles

A cluster whose profile is left to infer has it inferred from its nodes, which only the worker sampling it reaches. So
the worker infers it, every `wombat.evaluator.inferred-profiles.recording-interval` (10 minutes by default), and sends
it to the aggregator, which records it under the worker's asset when it changed, from when the worker inferred it (see
[provisioning](provisioning.md)). The aggregator never infers the profiles of its workers' assets, only reads back what
they sent; it infers those of its own file's assets itself.

* A worker sends every profile it infers at each run, changed or not: one that failed to be sent (aggregator unreachable)
  is sent again with the next run, but a change that came and went in between is not recorded.
* A profile is recorded under the asset's declared profile: one of an asset the aggregator holds no declaration of yet
  (e.g. sent before the first declaration) is skipped and reported in the response status, then sent again with the
  next run.
* The endpoint requires `api.environment.write`, like the declarations.
* Until the first profile of an asset is recorded, the aggregator cannot evaluate it: it would infer the profile itself,
  without access to the cluster.
* The aggregator reads the profiles back with its own module: those of the shipped server modules are recorded in a
  neutral form both read whatever their versions, while a custom module recording its own format needs a version on the
  aggregator that reads what its workers' version writes.

## Workers

A worker samples its environments as usual, declares them to the aggregator, and writes the metrics of each closed
window to the aggregator instead of its database:

```sh
WOMBAT_MODE=worker
WOMBAT_WORKER_ID=east                 # owner of its declarations: unique among the workers, lowercase letters, digits, '_', '-'
WOMBAT_WORKER_AGGREGATOR_URL=https://wombat-aggregator.example.com
WOMBAT_WORKER_AGGREGATOR_API_KEY=<key holding api.metric.write and api.environment.write on the aggregator>
WOMBAT_WORKER_AGGREGATOR_TIMEOUT=30s  # optional, connect and read timeout of each request
WOMBAT_WORKER_AGGREGATOR_PROXY_URL=http://proxy.example.com:3128  # optional, HTTP proxy to reach the aggregator through
```

The aggregator cannot tell two workers sharing an id apart: each declaration replaces the other's assets, and their metrics are mixed. Give every worker its own id.

A worker serves no page nor API, so its `wombat.monitor.environments-file` is what it samples, along with the
environments [managed through its API](#environments-managed-through-the-api) if enabled.
It declares them all within a minute of its startup, then again every minute: declaring unchanged environments changes nothing, and an aggregator started after its workers, or restored from a backup, catches up within a minute.
A declaration that fails is logged, and the next one tries again. Removing an asset from the worker's file removes it from the aggregator at the worker's next startup.

No metric is written to the worker's database, so a worker always runs on an in-memory SQLite database, whatever its `persistence.backend.mode` setting.

A worker enables every module it detects and currently cannot turn them off: it will only declare to the aggregator the assets it samples. The worker deploys its own core at startup, and does not take part in the [core deployments](modules.md#replicas) of the aggregator.

Each window is sent in at most one request per metric family. A push that fails (aggregator unreachable, rejected key) is retried a few times on network errors, then logged and dropped: the worker does not buffer windows it could not send.

### Environments managed through the API

When some environments of a worker are only known at runtime, e.g. one per namespace of its cluster, a process next to
it (a sidecar listing the namespaces) can manage them through the worker's `/api/environments` and `/api/assets`, on
top of those of the environments file:

```sh
WOMBAT_WORKER_ENVIRONMENTS_API=true   # default: false
```

* These are the same endpoints as on a standalone instance or an aggregator: e.g. `POST /api/environments`
  (`{"id": "payments", "name": "payments"}`), then `POST /api/assets`:
  ```json
  {"id": "payments-cluster", "environmentId": "payments", "name": "payments", "type": "tech.illuin.wombat-module.kubernetes-api",
   "properties": {"auth": {"type": "kubeconfig", "key": "kubeconfig"}, "namespaces": ["payments"],
                  "profile": {"provider": "aws", "instanceType": "c5.xlarge", "location": "FRA", "lifespan": 43800}}}
  ```
  The worker samples a created asset from its next heartbeat, an updated or deleted one once its change is applied
  (within a minute), and declares its environments to the aggregator within a minute.
* The file's environments and assets are provisioned, so read-only through the API (`409`), but a file's environment
  can hold assets created through the API. The assets created through the API are those with `provisioned: false` in
  `GET /api/assets`.
* Only create assets the worker samples (a monitorable type, with its secrets in a secret source of the worker): the
  aggregator rejects a declaration holding an asset that is not monitorable, so the worker's declarations fail until it
  is deleted.
* The worker's database is in memory: after a restart, it only holds the file's environments until the managing process
  creates its own again, and a declaration made meanwhile deletes them on the aggregator. The next declaration
  restores them with their history and metrics, provided their ids are stable (e.g. derived from the namespace), so
  have the managing process create them as soon as the worker is ready.
* The endpoints require `api.environment.*` and `api.asset.*` permissions when authentication is on. API keys live in
  the worker's in-memory database, which a worker cannot administer: run the worker without authentication, and
  restrict who reaches its port (e.g. with a NetworkPolicy) when the process runs in the same pod.

## Replicas

Instances sharing one database share their modules' state, and converge on the same [core deployment](modules.md#replicas) within a poll interval of a redeploy.

Sampling orchestration is not shared between instances, though: so each `standalone` or `worker` instance samples every asset it is  given.

> ⚠️ In the near future Wombat will gain an orchestration layer for accommodating multi-tenant standalone/aggregator instances ; for now this is only partially supported. If this is something you need please reach out to us.

## Monitoring the nodes

Each instance serves its own metrics on `/q/metrics`. Workers usually run on other clusters, so it's easier for each node to push its metrics and logs to one backend next to the aggregator over OpenTelemetry. Every node tags them with its `wombat.mode` and `wombat.worker.id`: see [Telemetry](telemetry.md).

## Running it locally

[`compose/demo-distributed/compose.yaml`](../compose/demo-distributed/compose.yaml) runs a ready-made setup: an aggregator on port `8080` and two workers, `east` on `8081` and `west` on `8082`, next to the Boavizta and Ecologits APIs.
Each instance reads its `monitored-environments.yaml` from its own directory of `compose/demo-distributed`:

| Instance      | Samples        | Declares                      |
|---------------|----------------|-------------------------------|
| `aggregator`  | nothing        | `east-anthropic` in `east`    |
| `worker-east` | `east-cluster` | `east.east-cluster` in `east` |
| `worker-west` | `west-cluster` | `west.west-cluster` in `west` |

The Anthropic asset has no source, so the aggregator declares it itself, and needs its admin key. Workers only need
what their sources use.

1. Create the environments of each instance from its template, then edit the clusters (`namespaces`, `profile`) and the
   Anthropic asset to match yours. A cluster's `profile` may be left to infer: its worker infers it and sends it to the
   aggregator, see [inferred profiles](#inferred-profiles).
   ```sh
   for node in aggregator worker-east worker-west; do
     cp compose/demo-distributed/$node/monitored-environments.yaml.dist compose/demo-distributed/$node/monitored-environments.yaml
   done
   ```
2. Give each worker the kubeconfig of its cluster, as the secret its asset names in `auth.key`:
   `compose/demo-distributed/worker-east/secrets/kubeconfig-east` and
   `compose/demo-distributed/worker-west/secrets/kubeconfig-west`. Each worker reads its `secrets` directory as a
   secret source (`WOMBAT_SECRET_DIRECTORY_PATH` in `compose.yaml`). The aggregator never reads them.
3. Start the setup, from the latest `illuin/wombat` image of Docker Hub:
   ```sh
   ANTHROPIC_ADMIN_KEY=<admin key> docker compose -f compose/demo-distributed/compose.yaml up
   ```
   The aggregator does not start without the admin key, since its environments file declares the Anthropic asset.
   Its database lands in `compose/demo-distributed/aggregator/data`.
4. Open the aggregator's dashboard at http://localhost:8080. The clusters are listed as soon as their worker started,
   and show activity once a window went all the way through, about 10 to 15 minutes after the start:
   * each worker samples every 10 seconds, and pushes each 5-minute window after it closes (Micrometer publishes at a
     random point of the following window);
   * the aggregator saves what it received right away, at the start of the worker's window;
   * its compaction, set to 5-minute windows in `compose.yaml`, folds the rows a minute later.

   Meanwhile, `http://localhost:8081/q/metrics` (or `8082`) shows what a worker sampled in its window in progress,
   under `wombat_k8s_*`.

The aggregator runs without authentication here, so the workers' API key is a placeholder. To try it with
authentication, enable the `oidc` profile on the aggregator (see [access control](access-control.md)), create a key
holding `api.metric.write` and `api.environment.write` on its **API keys** page, and start the setup with it as
`WOMBAT_WORKER_API_KEY`.

### Running the aggregator in dev mode

For development purposes, you can use this sample distributed configuration to your advantage by running the aggregator as a dev instance, and launching workers as configured in the docker compose demo:

```sh
./mvnw quarkus:dev -Dwombat.mode=aggregator -Dwombat.monitor.environments-file=compose/demo-distributed/aggregator/monitored-environments.yaml ;

WOMBAT_AGGREGATOR_URL=http://host.docker.internal:8080 docker compose -f compose/demo-distributed/compose.yaml up --no-deps worker-east worker-west ;
```
