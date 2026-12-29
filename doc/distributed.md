# Distributed setup

A single Wombat can sample every environment it can reach.

But when some of your environments live in networks it can't reach (separate clusters, private VPCs), you can run a **worker** next to each of them.
Workers push their metrics to one **aggregator**, which serves the dashboard and the HTTP API for everyone.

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

Every instance runs the same image, in one of three modes set by `wombat.mode` (or `WOMBAT_MODE`):

| Mode                   | Samples its environments | Writes metrics to   | Accepts `POST /api/workers/{worker}/metrics` |
|------------------------|--------------------------|---------------------|-----------------------------|
| `standalone` (default) | ✓                        | its database        |                             |
| `aggregator`           |                          | its database        | ✓                           |
| `worker`               | ✓                        | the aggregator      |                             |

### Features

The mode also determines what an instance serves:

| Feature     | Serves                                                                         | `standalone` | `aggregator` | `worker` |
|-------------|--------------------------------------------------------------------------------|--------------|--------------|----------|
| `ui`        | the web UI and its dashboards, `GET /api/app`                                  | ✓            | ✓            |          |
| `api-read`  | `/api/impact`, `/api/simulation`, `/api/environments`, `/api/assets`, `/api/modules` | ✓            | ✓            |          |
| `api-write` | `POST /api/workers/{worker}/metrics`, `PUT /api/workers/{worker}/environments` |              | ✓            |          |
| `admin`     | `/api/users`, `/api/keys`, `/api/secrets`                                      | ✓            | ✓            |          |

A few things to note:
* the endpoints of a disabled feature are not registered at all: they answer `404` and are left out of the OpenAPI document (`/api/openapi`)
* `api-write` only covers what workers push, so only an aggregator serves it. Endpoints for managing an instance (users, API keys, secrets) fall under `admin`, so a standalone instance can still be administered
* if a worker's environments are also [managed through its API](#environments-managed-through-the-api), it serves `/api/environments`, `/api/assets` and `/api/workspaces`, and nothing else
* `/q/*` is always served. By default a worker serves nothing else, so it needs no authentication

Features are resolved once at startup, you will find them in the logs.

## Aggregator

```sh
WOMBAT_MODE=aggregator
```

An aggregator stores and serves what its workers send:
* the environments they declare, on `PUT /api/workers/{worker}/environments` (with the [profiles they infer](#inferred-profiles))
* the metrics they sample, on `POST /api/workers/{worker}/metrics`

These endpoints require the `api.environment.write` and `api.metric.write` permissions, so you'll need to create an API key with both for your workers, from the **API keys** page or `POST /api/keys`.

> 💡 An aggregator samples nothing itself, not even the assets of its own environments file.
> If you want to sample environments next to it, run a worker there.

### Received metrics

Workers aggregate their metrics over a 5-minute sampling window before sending them.
The aggregator saves them as they are, as soon as it gets them, at the start of the worker's window (`window.start`, on the worker's clock).
From there, they are [compacted](compaction.md) like any other row, even if the aggregator had already compacted that window.

Not everything is accepted though:
* if the aggregator has no active module for an asset's type, its metrics are skipped and reported in the response status, while the rest of the request is saved
* if the request is malformed (e.g. an unknown metric family, a missing asset, a missing or reversed window), it is rejected with a `400` and nothing is saved

When you turn off a module from **Settings > Modules**, the metrics of its assets are skipped from the next push on, without a core redeploy (more details [in the modules section](modules.md)).

### Declared environments

An aggregator's environments and assets can come from:
* its own environments file (`wombat.monitor.environments-file`), if it has one (see [provisioning](provisioning.md))
* its workers, each of them making its own declaration
* its pages or its API, which no declaration will touch

Each provisioned asset belongs to the declaration it comes from.
For workers, the aggregator identifies assets as `workerId.assetId` (e.g. `east.cluster`), so two workers can declare the same asset id: they will be listed apart on the dashboard, and their metrics stay apart.

Declarations can share an environment.
Typically, the aggregator's file holds the assets without a source, next to the clusters declared by a worker in the same environment. Anthropic is one of them: its activity is queried from its usage API by the instance evaluating it.

When a worker sends a declaration:
* it replaces the previous one: assets it no longer declares are deleted, the others are created or updated, with their history recorded like those of the file
* assets of a disabled module are still declared, only their metrics are skipped
* secrets are not checked: those of a sampled asset (e.g. a Prometheus password) are used on the worker, the aggregator doesn't need to know them
* an environment is disabled once no declaration holds it, nor any of its assets

A declaration can also be rejected, in which case nothing from it is applied:
* with a `409` if the aggregator's file already declares one of its `workerId.assetId`
* with a `400` if one of its assets has a type the aggregator has no module for, or can't be monitored (e.g. Anthropic). Assets without a source belong in the aggregator's file

> 💡 If you add an asset that a worker already declares to the aggregator's file, the file takes over at the aggregator's next startup.

### Inferred profiles

Some clusters have their profile inferred from their nodes, which only the worker sampling them can reach.
So the worker infers the profile each time it samples the cluster, and sends the last one with each declaration. The aggregator then records it if it changed (see [provisioning](provisioning.md#inferred-profiles)).

In practice:
* workers declare their environments every minute, so a change in the cluster reaches the aggregator within the cluster's `period` plus a minute
* the aggregator never infers a profile itself: until it gets the first one, the asset's periods are reported as not inferred. That first profile will cover them
* a profile is sent as its module writes it, along with its origin and warnings, and is read by the same module on the aggregator
* profiles are skipped if the module can't read them, or if the declaration doesn't hold their asset

## Workers

A worker samples its environments as usual, but it declares them to the aggregator and sends its metrics there instead of its database:

```sh
WOMBAT_MODE=worker
WOMBAT_WORKER_ID=east                 # owner of its declarations: unique among the workers, lowercase letters, digits, '_', '-'
WOMBAT_WORKER_AGGREGATOR_URL=https://wombat-aggregator.example.com
WOMBAT_WORKER_AGGREGATOR_API_KEY=<key holding api.metric.write and api.environment.write on the aggregator>
WOMBAT_WORKER_AGGREGATOR_TIMEOUT=30s  # optional, connect and read timeout of each request
WOMBAT_WORKER_AGGREGATOR_PROXY_URL=http://proxy.example.com:3128  # optional, HTTP proxy to reach the aggregator through
```

> 🚨 Give every worker its own id, the aggregator can't tell apart two workers sharing one: each declaration would replace the other's assets, and their metrics would be mixed.

What a worker samples comes from its `wombat.monitor.environments-file`, along with the environments [managed through its API](#environments-managed-through-the-api) if you enabled it.

It declares them within a minute of its startup, then again every minute:
* declaring unchanged environments changes nothing
* an aggregator started after its workers, or restored from a backup, catches up within a minute
* if a declaration fails, it is logged and the next one tries again
* if you remove an asset from the worker's file, it is removed from the aggregator at the worker's next startup

Metrics are sent once per window, in at most one request per metric family.
If a push fails (aggregator unreachable, rejected key), it is retried a few times on network errors, then logged and dropped: the worker does not buffer the windows it couldn't send.

Some things also work differently on a worker:
* nothing is written to its database, so it always runs on an in-memory SQLite, whatever its `persistence.backend.mode`
* it enables every module it detects, and there is currently no way to turn them off
* it deploys its own core at startup, and doesn't take part in the aggregator's [core deployments](modules.md#replicas)

### Environments managed through the API

Sometimes, the environments of a worker are only known at runtime, e.g. one per namespace of its cluster.
In that case, a process next to the worker (like a sidecar listing the namespaces) can manage them through the worker's `/api/environments` and `/api/assets`, on top of those of the environments file:

```sh
WOMBAT_WORKER_ENVIRONMENTS_API=true   # default: false
```

These are the same endpoints as on a standalone instance or an aggregator. First, create the environment with `POST /api/environments`:

```json
{"id": "payments", "name": "payments"}
```

Then, its assets with `POST /api/assets`:

```json
{"id": "payments-cluster", "environmentId": "payments", "name": "payments", "type": "tech.illuin.wombat-module.kubernetes-api",
 "properties": {"settings": {"auth": {"type": "kubeconfig", "key": "kubeconfig"}, "namespaces": ["payments"]},
                "profile": {"provider": "aws", "instanceType": "c5.xlarge", "location": "FRA", "lifespan": 43800}}}
```

The worker samples a new asset from its next heartbeat, takes updates and deletions into account within a minute, and declares everything to the aggregator within a minute.

To put them in a workspace, e.g. one per customer, create it with `POST /api/workspaces` (`{"id": "team-a", "name": "acme", "description": "..."}`), then pass `?workspace=team-a` to the environments and assets endpoints, as on any instance.
Move an environment to another workspace with `POST /api/workspaces/move?workspace=<from>` (`{"to": "<workspace>", "environments": ["payments"]}`, `"to": null` for the default workspace), and list the workspaces with `GET /api/workspaces`.

The worker declares each environment in its workspace, along with the name and description of the workspaces it uses. The aggregator creates a missing workspace and moves the environment there. A workspace still named after its id takes the name the worker gives, and one without a description takes its description. A name or description set on the aggregator (e.g. by an admin) is kept: the worker's only fill the blanks.

A few things to note:
* what comes from the file is read-only through the API (`409`), but you can create assets in one of the file's environments
* assets created through the API have `provisioned: false` in `GET /api/assets`
* only create assets the worker can sample (a monitorable type, with its secrets in one of the worker's secret sources). If an asset can't be monitored, the aggregator rejects the worker's declarations until you delete it

> 🚨 The worker's database is in memory, so after a restart it only knows the file's environments, and a declaration made at that point deletes the others on the aggregator.
> They come back with their history and metrics on the next declaration, provided their ids are stable (e.g. derived from the namespace), so have your process create them again as soon as the worker is ready.

When authentication is on, these endpoints require the `api.environment.*` and `api.asset.*` permissions.
But API keys live in the database, and a worker has no way to administer them: run it without authentication, and restrict who can reach its port instead (e.g. with a NetworkPolicy, when your process runs in the same pod).

## Upgrading

Run the same version of Wombat on the aggregator and its workers, and upgrade them together.
A worker declares its assets in the layout of its own version, if the aggregator's version has another one the declaration is rejected with a `400`.

You can start with either side. In the meantime:
* the aggregator keeps the environments, assets and inferred profiles it last recorded, and still saves the metrics it receives
* the worker logs `Failed to declare environments to the aggregator` every minute

Once their versions match, the worker's next declaration goes through within a minute.

## Replicas

Instances sharing one database share their modules' state, and converge on the same [core deployment](modules.md#replicas) within a poll interval of a redeploy.

Sampling orchestration is not shared between instances, though: each `standalone` or `worker` instance samples every asset it is given.

> ⚠️ In the near future Wombat will gain an orchestration layer for accommodating multi-tenant standalone/aggregator instances ; for now this is only partially supported. If this is something you need please reach out to us.

## Monitoring the nodes

Each instance serves its own metrics on `/q/metrics`.

As workers usually run on other clusters, it's easier to have each node push its metrics and logs to a single backend next to the aggregator, over OpenTelemetry.
Every node tags them with its `wombat.mode` and `wombat.worker.id` (more details [in the telemetry section](telemetry.md)).

### Workers seen by the aggregator

Every minute, along its declaration, a worker tells the aggregator what it runs and how it is configured, on `PUT api/workers/{worker}` (with `api.environment.write`, which its key already holds). An aggregator older than the worker does not serve it: the worker samples and pushes all the same.

The aggregator lists its workers in **Settings > Workers** (with `ui.workers.read`) and on `GET api/workers` (with `api.worker.read`). Both permissions are held by admins only, as the list tells the environments and assets of every workspace; the second can be granted to an API key.

| Field                | What it tells                                                                                                                                        |
|----------------------|------------------------------------------------------------------------------------------------------------------------------------------------------|
| `health`             | `HEALTHY`, `FAILING` (its last declaration was rejected or none got through for 3 minutes though it calls, or one of its assets is stalled), `LATE` (no call for 3 minutes, though it declares every minute) or `SILENT` (no call for 15 minutes) |
| `lastContactAt`      | its last call, accepted or not                                                                                                                       |
| `info`               | what it last told of itself: its Wombat version, with whether the aggregator runs another one, its instance (`wombat.module.deployment.instance-id`, the host name by default), when it started, its `wombat.monitor.heartbeat`, `wombat.monitor.environments-file` and `wombat.worker.environments.api`, the modules it detects, with whether each is active on the aggregator too, and its `sampling` (below). `null` for a worker older than its aggregator |
| `declaration`        | its last accepted declaration: when, its environments (with their workspace), and its assets, by family                                              |
| `declarationError`   | why its last declaration was rejected (e.g. an asset id conflict, a non-monitorable asset), or that none got through for 3 minutes though it calls (e.g. the aggregator cannot read it), until one is accepted again                              |
| `lastPushAt`         | its last push of metrics to get through                                                                                                              |
| `pushes`             | the windows it pushed over the last 6 hours, oldest first: when, and how many series (each metric of an asset, e.g. the CPU of a container) were saved and lost |
| `pushedAssets`       | the same by asset: how many series were saved and lost over the last 6 hours, when for the last time, and why they were lost                         |
| `healthHistory`      | its changes of `health` over the last 6 hours, oldest first, the first one possibly older: the aggregator checks every minute, to catch a worker turning late or silent |

The page charts the last 6 hours of each worker: its health as a band, and its pushes as bars, as high as their series, colored by whether some were lost; larger in its details, where hovering tells each push and change of health. It flags a worker running another version than the aggregator, and the modules active on a worker but not on the aggregator: their metrics are skipped when pushed. A worker only pushes when it sampled something, so an old push alone does not mean a worker is down: its declarations tell whether it is alive.

A worker pushes a window in one call per service family (Kubernetes, then LLM), which the aggregator sums. A series is lost when:
* it is skipped, e.g. as its module isn't active on the aggregator
* the aggregator fails to save it, as the worker doesn't push a window again

The page tells two classes of issues. The errors make a worker `FAILING`: its declarations don't get through, or an asset is stalled. The warnings don't, even when a worker loses everything it pushes: a module not active on the aggregator, or metrics lost at the last push of an asset.

A source that fails, e.g. as its cluster can't be reached or its credentials expired, is only logged by the worker, which then has nothing to push. So the worker also tells, for each asset it samples, how often it samples it and when it last got its metrics (`info.sampling`, `null` from a worker older than its aggregator). The aggregator marks an asset `stalled` when the worker told no new sample of it for three of its intervals, and 2 minutes at least, and the worker `FAILING`. It times this with its own clock, from when the worker first told the asset: a worker whose clock is off is not failing, nor is one given a new asset. The worker's logs tell why: `Monitoring failed for asset …`.

Each worker also gets two gauges on the aggregator's `/q/metrics`, tagged with its `worker` id, to alert on: `wombat_worker_declaration_age_seconds` and `wombat_worker_push_age_seconds` (`NaN` before the first one). A worker silent for 7 days is forgotten, with its gauges: until then, one renamed or removed is still listed, and keeps an alert on them firing.

> This is kept in the aggregator's memory: after a restart, a worker shows up again at its next report or declaration, within a minute, and its push stats at its next push. With several aggregator replicas, each only knows the calls it served.

## Running it locally

You can find a ready-made setup in [`compose/demo-distributed/compose.yaml`](../compose/demo-distributed/compose.yaml). It will let you run:
* an aggregator on port `8080`
* two workers, `east` on `8081` and `west` on `8082`
* local Boavizta & Ecologits APIs

Each instance reads its `monitored-environments.yaml` from its own directory of `compose/demo-distributed`:

| Instance      | Samples        | Declares                      |
|---------------|----------------|-------------------------------|
| `aggregator`  | nothing        | `east-anthropic` in `east`    |
| `worker-east` | `east-cluster` | `east.east-cluster` in `east` |
| `worker-west` | `west-cluster` | `west.west-cluster` in `west` |

The Anthropic asset has no source, so the aggregator declares it itself and needs its admin key. Workers only need what their sources use.

**1. Create the environments** of each instance from their templates:

```sh
for node in aggregator worker-east worker-west; do
  cp compose/demo-distributed/$node/monitored-environments.yaml.dist compose/demo-distributed/$node/monitored-environments.yaml
done
```

Then, edit the clusters (`namespaces`, `profile`) and the Anthropic asset to match yours.
You can also set a cluster's profile to `type: inferred`, its worker will infer it and send it to the aggregator (see [inferred profiles](#inferred-profiles)).

**2. Give each worker the kubeconfig** of its cluster, as the secret named by its asset in `auth.key`:
* `compose/demo-distributed/worker-east/secrets/kubeconfig-east`
* `compose/demo-distributed/worker-west/secrets/kubeconfig-west`

Each worker uses its `secrets` directory as a secret source (`WOMBAT_SECRET_DIRECTORY_PATH` in `compose.yaml`), the aggregator never reads them.

**3. Start everything up**, using the latest `illuin/wombat` image from Docker Hub:

```sh
ANTHROPIC_ADMIN_KEY=<admin key> docker compose -f compose/demo-distributed/compose.yaml up
```

The aggregator won't start without the admin key, since its environments file declares the Anthropic asset.
Its database lands in `compose/demo-distributed/aggregator/data`.

**4. Open the dashboard** of the aggregator at http://localhost:8080.

The clusters are listed as soon as their worker has started, but you'll have to wait 10 to 15 minutes to see some activity, the time for a window to go all the way through:
* each worker samples every 10 seconds, and pushes each 5-minute window after it closes (Micrometer publishes at a random point of the following window)
* the aggregator saves what it received right away, at the start of the worker's window
* its compaction (set to 5-minute windows in `compose.yaml`) folds the rows a minute later

In the meantime, you can check what a worker sampled in its current window at `http://localhost:8081/q/metrics` (or `8082`), under `wombat_k8s_*`.

### Running it with authentication

The aggregator runs without authentication here, so the workers' API key is just a placeholder. To try it with authentication:
1. enable the `oidc` profile on the aggregator (see [access control](access-control.md))
2. create a key with `api.metric.write` and `api.environment.write` on its **API keys** page
3. start the setup with that key as `WOMBAT_WORKER_API_KEY`

### Running the aggregator in dev mode

For development purposes, you can use this sample distributed configuration to your advantage by running the aggregator as a dev instance, and launching workers as configured in the docker compose demo:

```sh
./mvnw quarkus:dev -Dwombat.mode=aggregator -Dwombat.monitor.environments-file=compose/demo-distributed/aggregator/monitored-environments.yaml ;

WOMBAT_AGGREGATOR_URL=http://host.docker.internal:8080 docker compose -f compose/demo-distributed/compose.yaml up --no-deps worker-east worker-west ;
```
