# Modules and core deployments

There are two kinds of **modules**:
* those providing an asset type: how its assets are described, sampled and evaluated
* **family modules**, which serve every asset of a family (e.g. the Boavizta and Ecologits impact estimations)

For each part of an asset's evaluation, Wombat first asks the module of its asset type, then the family modules of its family, [in their order](#the-order-of-the-modules).

Wombat ships with core modules, and loads [custom ones](../README.md#custom-extensions) from the JARs of its extension folder.

The **core** is what monitors and evaluates assets: it is built from the enabled modules, and rebuilt on each **redeploy**.

You can manage modules from **Settings > Modules**, or through `api/modules`.

![screenshot.module.png](resources/wombat/screenshot.module.png)

Core module loading process:

```mermaid
sequenceDiagram
    actor Admin
    participant A as Instance A
    participant DB as Database
    participant B as Instance B
    Admin->>DB: toggle a module (modules)
    Note over A,B: asset pickers follow at once, the cores do not
    Admin->>A: Redeploy core
    A->>DB: record the enabled modules as version 8 (core_deployments)
    A->>A: build core 8, swap it in
    A->>DB: heartbeat: runs 8 (core_instances)
    A-->>Admin: core a3f9c21 deployed here
    loop every poll interval
        B->>DB: latest version?
        B->>B: build core 8, swap it in
        B->>DB: heartbeat: runs 8
    end
```

## The registry

Each instance detects its modules once, at startup: the core modules, and those of the JARs found in `wombat.module.extension.path`.
If you add or remove a JAR later, it will only be seen after a restart.

Every detected module is **registered** in the database, along with the asset type or the family it serves. It starts enabled, and its state is shared by every instance:

| State        | Meaning                                                                                                                  |
|--------------|--------------------------------------------------------------------------------------------------------------------------|
| **Enabled**  | Offered in the asset pickers, and held by the next core deployed.                                                       |
| **Disabled** | Hidden from the asset pickers, and left out of the next core deployed. Its assets are kept, and still accepted.         |
| **Missing**  | Registered, but no live instance detects it any more, e.g. its jar was removed. It keeps its state, but is unusable. |

Family modules define no asset, so they are never offered in the asset pickers and have no schema.
If you disable one, its family loses what it provided: e.g. without `kubernetes-metrics`, the sourced Kubernetes assets get no activity and are not evaluated.

When a module goes missing:
* if its JAR comes back, so does the module, in the state it was in
* you can also delete it, Wombat will then forget its state: if its JAR comes back, it is registered once again, and enabled

A detected module can't be deleted.

> 💡 If a module is detected by another instance but not by the one serving the page, it is not considered missing.
> That instance only lacks its classes, so it can't show its schema, nor validate its assets.

## The order of the modules

Registered modules have an order, it's the one you see in **Settings > Modules** and `GET /api/modules`.

It only matters for family modules: for each part of an asset's evaluation, they are tried in that order, and the first one to accept the asset serves it.
The module of the asset's type always comes first, wherever it stands.

Two family modules only compete for what they both provide (you can see that on each module's page):
* `kubernetes-metrics` resolves the activity of Kubernetes containers and `boavizta` their impacts, so their order changes nothing
* an extension that also estimates those impacts takes precedence over `boavizta` if you place it before, and leaves it the assets it doesn't accept

A module registered for the first time comes last. When there are several, they are registered in this order:
1. the modules shipped with Wombat
2. those of the extension JARs, by file name, then by their order in the JAR's `META-INF/services` file

Disabled and missing modules keep their place.

### Changing the order

Admins can move a module up or down from **Settings > Modules** (as long as the list is neither searched nor filtered), or set the whole order through `PUT /api/modules/order`.

Like toggles, a new order reaches the core on the next redeploy. Until then, the modules you moved show as not deployed.
Wombat flags as few of them as possible: those which, moved back, give the deployed order.

Above the list, you can see which family module serves first for each family and component (also available with `GET /api/modules/precedence`).
If a toggle or a move changes that, both the deployed precedence and the upcoming one are shown.
Asset-type modules are left out, and so are modules the instance doesn't detect, since it can't tell what they provide.

## What a toggle or a reorder changes, and when

| Where                                                              | When                                                                    |
|--------------------------------------------------------------------|-------------------------------------------------------------------------|
| The asset pickers of the environment pages                         | At once                                                                 |
| The metrics workers push to an aggregator                          | At once: those of a disabled module are skipped      |
| Assets declared by a worker, or created through the API            | Never: they are accepted whatever the module's state                    |
| Monitoring (sampling) and evaluation (Impact / Cost estimation) | After a core redeploy, on every instance                                |
| The order the family modules are tried in                          | After a core redeploy, on every instance                                |

Only a redeploy applies toggles and the order to the core, **even across restarts**: a restarted instance runs the latest deployment, not the registry.

The one exception is a module registered for the first time, e.g. one shipped by a new version of Wombat.
As it is enabled, it is added at the end of the deployment at startup, which records a new version for the other instances to converge on.

This also goes for the modules of a new extension JAR. If you'd rather have them wait for a redeploy, set `wombat.module.extension.auto-deploy` to `false`.
The modules shipped with Wombat always go live, so that an upgrade leaves no asset unserved.

You can check the changes waiting for a redeploy, and which core each instance runs, in **Settings > Modules**.

## Core deployments

### Redeploying

**Redeploy core** (`POST /api/modules/deployment`) will:
1. record the currently enabled modules, in their order, under the next version
2. build a new core on the instance which received the request, and swap it in

Calls that are already running finish on the previous core, which is closed a minute later.

Just like a restart, a redeploy resets the evaluation caches and starts sampling afresh. If a sampling run is in progress during the swap, it may overlap with the first run of the new core.

You can also redeploy without any change: it still rebuilds every core, resets the caches, and retries the instances that failed.

### Replicas

The database is the only channel between instances. Each of them:
* deploys the latest version at startup (the first one to start records version 1 from the registry)
* checks for a newer version every `wombat.module.deployment.poll-interval`, and deploys it
* writes a **heartbeat** at the same time: the version it runs, whether the latest one failed to build, and the modules it detects

This way, replicas converge on a redeploy within one poll interval.
Versions only go forward: an instance never deploys an older version than the one it runs.

After three missed heartbeats, an instance is considered gone: it isn't listed anymore, nor counted to tell whether a module is missing.

If instances detect different modules (because their extension folders differ), they are flagged on the Modules page.
A deployment requesting a module that an instance doesn't detect still goes through there, without that module, and the heartbeat reports it.

### Failures

If a core fails to build, the instance keeps running the previous one. The failure and its error are reported by the heartbeat, and shown on the Modules page.
The poll doesn't retry a version that failed: fix the cause, then redeploy.

> 🚨 If the build fails at startup, the instance won't start at all, since there is no previous core to keep running.

If two redeploys are requested at the same time on two instances, the version is only recorded once: the second one gets a `409`, and every instance converges on the first.

### Workers

A [worker](distributed.md#workers) has no page to manage modules from, and its database is in memory, so things are simpler:
* it enables every module it detects, in the order it detects them
* it deploys its core at startup, and neither polls nor writes a heartbeat

It only declares the assets it samples. If you want to skip the metrics of a module, disable it on the aggregator.

## Configuration

| Setting                                  | Environment variable                     | Default              | Description                                                                           |
|------------------------------------------|------------------------------------------|----------------------|---------------------------------------------------------------------------------------|
| `wombat.module.extension.path`           | `WOMBAT_MODULE_EXTENSION_PATH`           | `extensions`         | Folder whose JARs are loaded as modules, at startup                                   |
| `wombat.module.extension.auto-deploy`    | `WOMBAT_MODULE_EXTENSION_AUTO_DEPLOY`    | `true`               | Whether the modules of a new extension JAR go live at startup, or wait for a redeploy |
| `wombat.module.deployment.poll-interval` | `WOMBAT_MODULE_DEPLOYMENT_POLL_INTERVAL` | `30s`                | How often an instance deploys the latest core, and writes its heartbeat               |
| `wombat.module.deployment.instance-id`   | `WOMBAT_MODULE_DEPLOYMENT_INSTANCE_ID`   | `${HOSTNAME:wombat}` | Identifies an instance among the replicas                                             |

The instance id lets a restarted instance take its heartbeat back. In Kubernetes, it defaults to the pod name, which works out-of-the-box.
With plain Docker, `HOSTNAME` is the container id and changes when the container is recreated: set the instance id yourself if you want to keep it.

## Module settings

Some modules have settings of their own, which apply to the module as a whole rather than to an asset (e.g. the API called by an impact methodology).

They go under `wombat.module.settings`, by module full name. You will find the available properties in each module's documentation:

```yaml
wombat:
  module:
    settings:
      tech.illuin.wombat-module.boavizta:
        uri: "http://boaviztapi:5000/v1/"
        proxy-url: "http://proxy.example.com:3128"
```

If you don't set anything, the module applies its own defaults. Those of the modules shipped with Wombat are repeated in its `application.yaml`:

| Module                                | Settings                                                                                                 |
|---------------------------------------|----------------------------------------------------------------------------------------------------------|
| `tech.illuin.wombat-module.boavizta`  | `uri` (default `https://api.boavizta.org/v1/`), `proxy-url`, `default-location` (default `XXX`, the world average; e.g. `EEE` for Europe): [boavizta](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/boavizta.md)   |
| `tech.illuin.wombat-module.ecologits` | `uri` (default `https://api.ecologits.ai/`), `proxy-url`, `default-location` (default `XXX`, the world average; e.g. `EEE` for Europe): [ecologits](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/ecologits.md) |
| `tech.illuin.wombat-module.models-dev` | `uri` (default `https://models.dev/`), `proxy-url`: [models-dev](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/models-dev.md) |
| `tech.illuin.wombat-module.openmodels` | `uri` (default `https://api.openmodels.run/`), `proxy-url`: [openmodels](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/openmodels.md) |
| `tech.illuin.wombat-module.huggingface` | `uri` (default `https://huggingface.co/`), `proxy-url`, `authors` (default the main open-weight labs): [huggingface](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/huggingface.md) |

> 💡 Secrets (e.g. an API key) are never settings: the module takes the name of a secret, and gets its value through the [secret resolver](secret-management.md).

### Defaults for assets

For modules defining an asset type, settings are defaults for its assets, e.g. a proxy that every Prometheus asset goes through:
* when an asset is created or edited (from the pages, the API or the environments file), each setting it leaves out takes the module's, or its own default if the module has none
* a setting given by the asset is always kept, even if it's equal to the default
* the form of a new asset is pre-filled with them
* you can leave out what each asset has to set itself, e.g. its credentials

The asset then keeps what it was given: if you change the module's settings later, it only applies once the asset is written again.
For the assets of the environments file, that's at every startup.

### Validation

Settings are read and checked once, at startup. Wombat won't start if there is an unknown property, a value of the wrong type, a missing required property or a broken constraint, and the message will name each faulty key.

There are two exceptions:
* the settings of a module defining an asset type are only checked within each asset
* settings for a module that isn't detected (e.g. its JAR was removed) are only logged as a warning

> 🚨 `wombat.connector.boavizta.*` and `wombat.connector.ecologits.*` are not supported, use the keys above.
> In a configuration file or a `-D` option they fail the startup, but `WOMBAT_CONNECTOR_*` variables are silently ignored: the modules would then call the public APIs.

### Outside YAML

The module's name has to be quoted, and each quote becomes a `_` in environment variables:

```
-Dwombat.module.settings."tech.illuin.wombat-module.boavizta".uri=…
WOMBAT_MODULE_SETTINGS__TECH_ILLUIN_WOMBAT_MODULE_BOAVIZTA__URI=…
```

An environment variable can only override a key that is already set somewhere else, like the `uri` of `application.yaml`. On its own, Wombat can't tell its dots from its dashes.
So if the key isn't set yet, add it in YAML first, with a value (an empty one fails the startup).

For lists, use a YAML sequence or indexed keys (`regions[0]`).

### For module authors

Settings are a record returned by `WombatModule.settingsClass()`, described like an asset.
Note that a record held by another one is only validated if you mark it `@Valid`.

## API and permissions

| Route                           | Permission          | Does                                                                      |
|---------------------------------|---------------------|---------------------------------------------------------------------------|
| `GET /api/modules`, `GET /{id}` | `api.module.read`   | The modules in their order, their state, whether the core serving the request holds them |
| `GET /api/modules/{id}/schema`  | `api.module.read`   | The JSON schema of the module's assets                                    |
| `PUT /api/modules/{id}`         | `api.module.manage` | Enables or disables a module (`{"enabled": false}`); `409` if missing     |
| `DELETE /api/modules/{id}`      | `api.module.manage` | Deletes a missing module; `409` if detected                               |
| `PUT /api/modules/order`        | `api.module.manage` | Sets the order of the modules (`{"modules": [...]}`); `400` unless it lists each registered module once |
| `GET /api/modules/precedence`   | `api.module.read`   | Which family module serves first, per family and component, deployed and after the next redeploy |
| `GET /api/modules/deployment`   | `api.module.read`   | The latest deployment, the live instances, the changes not deployed       |
| `POST /api/modules/deployment`  | `api.module.manage` | Redeploys the core; `409` if another redeploy was requested at once       |

`api.module.manage` is held by admins, and can be granted to API keys.

The Modules pages require `ui.modules.read`, which every role has. Toggling, reordering, redeploying and deleting from there also requires `ui.modules.manage`, which only admins have (more details [in the access control section](access-control.md)).
