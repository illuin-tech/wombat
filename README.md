# Wombat Carbon Tracker <img src="doc/resources/wombat/medium-mask.png" align="top" height="40"/>

[![Build](https://github.com/illuin-tech/wombat/actions/workflows/maven-build.yml/badge.svg?branch=master)](https://github.com/illuin-tech/wombat/actions/workflows/maven-build.yml)
[![Docker Image Version](https://img.shields.io/docker/v/illuin/wombat?label=docker)](https://hub.docker.com/r/illuin/wombat)
[![codecov](https://codecov.io/gh/illuin-tech/wombat/graph/badge.svg?token=T141JE2VMY)](https://codecov.io/gh/illuin-tech/wombat)
![GitHub](https://img.shields.io/github/license/illuin-tech/wombat)

Wombat is a multi-criteria environmental impact tracker for digital and AI services.

Its goal is to streamline the use of astounding work being done by others on environmental footprint calculators, methodology and referential data (namely works from [Boavizta](https://boavizta.org/en), [Ecologits](https://ecologits.ai), [SustainableAIGroup](https://reports.sustainableaigroup.com/CLEER-Tech-Report/)..) and use it where it has the biggest impact:
* at the **_software design stage_**, so as to inform key solution sizing decisions
* after launch, at the **_operations stage_**, so as to inform decision makers on the evolution of their solution's impact

To do that, we focused on a few key ideas:
* a tool that is adaptable regarding **_data sources_**, to make it easier to aggregate quality data, but also offer fallback strategies when that data isn't readily available
* a tool that is **_easy to deploy_**, so as to be able to justify setting it up alongside a lone AI stack, just like it can aggregate data from dozens of different projects in a more centralized fashion
* a tool that **_doesn't reinvent the wheel_**, there are many people working on other challenging parts of the estimation process, so we built a modular system with integrations for calculation engines like Boavizta, Ecologits (and hopefully soon CLEER), we also expect to encounter situations where methodology has to be tweaked in one way or another: we built wombat with that in mind
* a tool that tries to **_contextualize ecological impact_** with financial and business metrics: these combined metrics can help paint a complete picture of how much your AI stack costs; _most often_ a large LLM that is costly to use also has a large environmental footprint

In short, Wombat is:
* a Java app (this repository) deployable as [a docker container](https://hub.docker.com/r/illuin/wombat) directly, or on K8S through a [pulumi resource or helm chart](https://github.com/illuin-tech/wombat-k8s)
  * the app exposes a [dashboard](#dashboard) and [HTTP endpoints](#http-api)
* a Java SDK, [wombat-core](https://github.com/illuin-tech/wombat-core), for creating custom modules or directly integrating its core features into other systems

## Dashboard

The Wombat dashboard is accessible at the root path and after running for some time should look something like this:

![](doc/resources/wombat/screenshot.png)

## HTTP API

Wombat exposes HTTP endpoints, it aims at the same feature coverage in both UI and API so as to enable integration with other tools.

API hubs include:
* `api/impact` is the equivalent of the dashboard but in JSON form, it makes it possible to query active environments and get impact estimations for their services (assets that couldn't be evaluated are listed with the reason in `status.metadata.failures`)
* `api/simulation` is for getting estimates over entirely manufactured asset descriptions and service activity summary
  * `api/simulation/sandbox` is for managing the [simulations](doc/simulations.md) kept by Wombat
* `api/environments` and `api/assets` are for managing environments and their assets
* `api/workspaces` is for managing the workspaces in which environments and simulations are organized
* `api/modules` is for listing, ordering and managing registered [`WombatModules`](doc/modules.md) and their asset types
* `api/terms` is for browsing the terms known by the modules (e.g. models and providers), and [how other vocabularies name them](doc/term-reconciliation.md)
* `api/secrets` is for managing [secrets](doc/secret-management.md), it is admin-only and requires a writable secret store (encrypted database or Vault)
* `api/workers` is for worker instances to push their environments and sampled metrics to an aggregator, see [distributed setup](doc/distributed.md)

> 💡 `api/impact`, `api/environments`, `api/assets` and `api/simulation/sandbox` accept a `workspace` parameter, the default workspace is used when it is absent.

Wombat exposes an OpenAPI and Swagger at the following paths:

* `api/openapi`
* `api/swagger`

## How It Works

Wombat works by doing a few things:
1. **Configuration**: the user declares the environments and assets that define the scope of the activity to be measured, either through actual data-source connectors (e.g. querying a K8S cluster's metrics API) or through declarative hypothesis ; this can be done from the dashboard, the API or an optional [provisioning file](doc/provisioning.md)
2. **Activity sourcing**: for each of these configurations, if needed, wombat will orchestrate the activation of sources and compile activity metrics into a database
3. **Activity resolving**: when an estimation is requested, it will gather observed and modeled activity metrics for a given time period
4. **Evaluation**: activity data is then submitted to a modular evaluation engine, which will return a standardized multi-criteria impact estimate

_The big picture:_

```mermaid
flowchart LR
    subgraph INFRA[Infra & Services]
        direction LR
        K8S[K8S\nNamespace & Pods]
        LLM_SAAS[LLM SaaS]
        LLM_GW[LLM Gateway]
    end

    AGGREGATE[Aggregate\nActivity Data]

    subgraph EVALUATION[Evaluations]
        direction TB
        ENV_EVAL[Environmental Impact\nEvaluation]
        FIN_EVAL[Financial Cost\nEvaluation]
    end

    DASHBOARD{{Dashboard}}
    API{{HTTP API}}

    %% Flows
    K8S --> AGGREGATE
    LLM_SAAS --> AGGREGATE
    LLM_GW --> AGGREGATE

    AGGREGATE ==> ENV_EVAL
    AGGREGATE ==>|optional| FIN_EVAL

    EVALUATION ==> DASHBOARD
    EVALUATION ==> API

    %% Styling Definitions
    classDef samplingStyle fill:#e3f2fd88,stroke:#64b5f6,stroke-width:2px,color:#000
    classDef activityStyle fill:#ffe0b288,stroke:#ff9800,stroke-width:2px,color:#000
    classDef greenopsStyle fill:#e8f5e988,stroke:#81c784,stroke-width:2px,color:#000
    classDef finopsStyle fill:#fff9c488,stroke:#fdd835,stroke-width:2px,color:#000

    %% Apply Classes
    class INFRA samplingStyle
    class AGGREGATE activityStyle
    class ENV_EVAL greenopsStyle
    class FIN_EVAL finopsStyle
```

Each compartment of the engine is modular so as to be extensible. So you can add new ways to:

* source activity data: either from other OSS projects (we'll work on expanding those in the [core modules](https://github.com/illuin-tech/wombat-core#core-modules)) or your own custom-made platform
* estimate activity: this can be done for simulation purposes but also if you need to source data without persisting it into wombat (e.g. this can be a custom DB or API call)
* estimate environmental (or cost) impact: we'll try to have all the main OSS calculators in the core modules, but you can also have your own custom one

_In more details:_

```mermaid
flowchart LR
    subgraph CONFIG[Wombat Configuration]
        direction LR
        DECLARATION[Asset\nDeclaration]
    end

    subgraph SAMPLING[Async Activity Data Sampling]
        direction LR
        subgraph SOURCE[Wombat Sources]
            direction LR
            SOURCE_ORCHESTRATOR[Source\nOrchestration]

            SOURCE_K8S_API[K8S API]
            SOURCE_K8S_KEPLER[Kepler]
            SOURCE_K8S_SCAPHANDRE[Scaphandre]
            SOURCE_LLM_OPENROUTER[OpenRouter]
            SOURCE_LLM_LITELLM[WIP: LiteLLM]
            SOURCE_OTHERS[Others..]

            SOURCE_ORCHESTRATOR-->SOURCE_K8S_API
            SOURCE_ORCHESTRATOR-->SOURCE_K8S_KEPLER
            SOURCE_ORCHESTRATOR-->SOURCE_K8S_SCAPHANDRE
            SOURCE_ORCHESTRATOR-->SOURCE_LLM_OPENROUTER
            SOURCE_ORCHESTRATOR-->SOURCE_LLM_LITELLM
            SOURCE_ORCHESTRATOR-->SOURCE_OTHERS
        end
        DB_ACTIVITY[(Metrics DB)]

        SOURCE==>DB_ACTIVITY
    end

    CALL{{Dashboard or API call}}

    subgraph ESTIMATION[Activity Evaluation]
        direction LR

        subgraph ACTIVITY[Wombat Activity Resolvers]
            direction LR
            SAMPLED[Query Metrics DB]
            QUERIED[Query 3rd-party metrics APIs]
            MODELED[On-the-fly\nModeling & Fallback]
        end

        subgraph IMPACT_FINOPS[Wombat Cost Resolvers]
            direction LR
            FINOPS[Cost Resolving]
            FINOPS --> F_OPENROUTER[OpenRouter]
            FINOPS --> F_OPENCOST[WIP: OpenCost]
            FINOPS --> F_OTHERS[Others..]
        end

        subgraph IMPACT_GREENOPS[Wombat Impact Resolvers]
            direction LR
            GREENOPS[Impact Resolving]
            GREENOPS --> G_BOAVIZTA[Boavizta\nServer]
            GREENOPS --> G_ECOLOGITS[EcoLogits\nLLM]
            GREENOPS --> G_CLEER[WIP: CLEER\nLLM]
            GREENOPS --> G_OTHER[Others..]
        end

        ACTIVITY ==>|GreenOps| IMPACT_GREENOPS
        ACTIVITY ==>|FinOps| IMPACT_FINOPS
    end

    GREENOPS_RESULT{{Multi-criteria Estimate\nkgCO2eq / MJ / kgSbeq}}
    FINOPS_RESULT{{Cost Estimate\n€ / $ / ¥}}

    %% Cross-Process Data Flows
    CONFIG ==>|Initial Setup| SAMPLING
    SAMPLING -.-> CALL
    CALL ==> ACTIVITY
    IMPACT_GREENOPS ==> GREENOPS_RESULT
    IMPACT_FINOPS ==> FINOPS_RESULT

    classDef configStyle fill:#cfd8dc88,stroke:#78909c,stroke-width:2px,color:#000
    classDef samplingStyle fill:#e3f2fd88,stroke:#64b5f6,stroke-width:2px,color:#000
    classDef triggerStyle fill:#ef5350ee,stroke:#c62828,stroke-width:2px,color:#fff
    classDef activityStyle fill:#ffe0b288,stroke:#ff9800,stroke-width:2px,color:#000
    classDef greenopsStyle fill:#e8f5e988,stroke:#81c784,stroke-width:2px,color:#000
    classDef finopsStyle fill:#fff9c488,stroke:#fdd835,stroke-width:2px,color:#000

    class CONFIG configStyle
    class SOURCE samplingStyle
    class CALL triggerStyle
    class ACTIVITY activityStyle
    class IMPACT_GREENOPS greenopsStyle
    class IMPACT_FINOPS finopsStyle
    class GREENOPS_RESULT greenopsStyle
    class FINOPS_RESULT finopsStyle
```

Here is a list of the current integrations shipped as core modules, they come in two flavours:
* asset-type modules, each defining a kind of asset
* family modules, for what is shared by a whole family of assets (impact estimation, metrics, model catalogs, etc.)

| Module                                                   | Family        | Description                                                                                                                                   |
|----------------------------------------------------------|---------------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| `tech.illuin.wombat-module.kubernetes-api`               | K8S Container | Connects to Kubernetes cluster APIs to poll CPU and memory resource metrics.                                                                  |
| `tech.illuin.wombat-module.kubernetes-static`            | K8S Container | Models static Kubernetes container workloads using node counts and superposed temporal scenarios.                                             |
| `tech.illuin.wombat-module.kepler`                       | K8S Container | Polls the CPU usage and electric power Kepler measures per container, from Prometheus.                                                        |
| `tech.illuin.wombat-module.scaphandre`                   | K8S Container | Polls the CPU usage and electric power Scaphandre attributes per container, from Prometheus.                                                  |
| `tech.illuin.wombat-module.llm-openrouter`               | LLM Service   | Queries OpenRouter for per-model token usage and reported cost over the evaluated time range.                                                 |
| `tech.illuin.wombat-module.llm-prometheus`               | LLM Service   | Queries Prometheus via PromQL for LLM inference telemetry.                                                                                    |
| `tech.illuin.wombat-module.llm-static`                   | LLM Service   | Models static LLM workloads from a yearly request volume per model, shaped by temporal scenarios.                                             |
| `tech.illuin.wombat-module.llm-anthropic`                | LLM Service   | Queries the Anthropic Admin usage report for per-model token usage over the evaluated time range.                                             |
| `tech.illuin.wombat-module.llm-vertexai`                 | LLM Service   | Queries the VertexAI metrics API for per-model token usage over the evaluated time range.                                                     |
| `tech.illuin.wombat-module.boavizta` (family)            | K8S Container | Estimates multi-criteria environmental impacts (GHG emissions, primary energy, abiotic depletion) for server workloads using the Boavizta API |
| `tech.illuin.wombat-module.ecologits` (family)           | LLM Service   | Estimates multi-criteria environmental footprints for AI/LLM inferences using EcoLogits                                                       |
| `tech.illuin.wombat-module.kubernetes-metrics` (family)  | K8S Container | Aggregates the container and node activity metrics sourced into the metric store (SQLite, Postgres, Micrometer..)                             |
| `tech.illuin.wombat-module.llm-metrics` (family)         | LLM Service   | Aggregates the LLM service activity metrics sourced into the metric store (SQLite, Postgres, Micrometer..)                                    |
| `tech.illuin.wombat-module.llm-openrouter-cost` (family) | LLM Service   | Prices LLM services from their reported spend, or from their tokens and the OpenRouter catalog                                                |
| `tech.illuin.wombat-module.models-dev` (family)          | LLM Service   | Lists the labs and models of the models.dev catalog, for users to pick from                                                                   |
| `tech.illuin.wombat-module.huggingface` (family)         | LLM Service   | Lists the open-weight models of the main labs on the Hugging Face Hub, for users to pick from                                                 |
| `tech.illuin.wombat-module.openmodels` (family)          | LLM Service   | Lists the models and inference providers of the OpenModels registry, along with their prices                                                  |

More information on each of these modules can be found [in the `wombat-core` documentation](https://github.com/illuin-tech/wombat-core#core-modules).

## Documentation

* [Environments and provisioning](doc/provisioning.md): creating environments from the dashboard or the API, or provisioning them from a YAML file
* [Access control (OpenID Connect)](doc/access-control.md): how to configure access control on the app through user credentials and API keys
* [Secret management](doc/secret-management.md): how to provide necessary credentials to Wombat connectors
* [Metric compaction](doc/compaction.md): how sourced metrics are folded before being served, and the effects of tuning the compaction window
* [Term reconciliation](doc/term-reconciliation.md): how Wombat links the vocabularies of its modules (e.g. model names) through one of its own, and how modules use it to translate terms
* [Distributed setup](doc/distributed.md): the standalone, aggregator and worker modes, for having workers sample remote environments and push their metrics to an aggregator
* [Telemetry](doc/telemetry.md): how to collect Wombat's own metrics and logs, through `/q/metrics` or OpenTelemetry (e.g. from every node of a distributed setup to one backend)
* [Modules and core deployments](doc/modules.md): how to enable modules and redeploy the core, and how replicas converge on it
* [Simulations](doc/simulations.md): how to create what-if copies of real assets (or start from scratch), how they are evaluated over a reference window and scaled to a period, and their permissions

## How to run

Wombat works out-of-the-box, without any configuration file:

```bash
docker run -p 8080:8080 illuin/wombat:latest
```

From there, open the dashboard at http://localhost:8080 and create your first environment and its assets from the **Environments** page.

This is fine for a first look, but the SQLite database lives in the container, and estimations go through the public Boavizta and Ecologits APIs.

### Running with docker compose

For anything longer lived, you can find a sample docker compose file for a basic local setup [here](compose/demo-standalone/compose.yaml).

It will let you run:
* a Wombat app with an SQLite storage backend
* local Boavizta & Ecologits APIs

First, create your `application.yaml` from the [`application.yaml.dist`](compose/demo-standalone/application.yaml.dist) template.
It can be used as is, it simply has the connectors use the local Boavizta and Ecologits APIs, and enables the SQLite backend.

```bash
cp compose/demo-standalone/application.yaml.dist compose/demo-standalone/application.yaml
```

Then, start everything up:

```bash
docker compose -f compose/demo-standalone/compose.yaml up
```

For a distributed setup (an aggregator and two workers), see [running it locally](doc/distributed.md#running-it-locally).

### Provisioning environments

Environments can also be provisioned from a YAML file, which is kept in sync at every startup (more details [in the provisioning section](doc/provisioning.md)).

To try it out with the docker compose setup:
1. create a `monitored-environments.yaml` from the [`monitored-environments.yaml.dist`](compose/demo-standalone/monitored-environments.yaml.dist) template, you will find comments on the parts requiring your input
2. uncomment its volume in `compose.yaml`

Monitoring a live cluster with a `kubernetes-api` asset requires a bit more setup:
* it needs a kubeconfig, referenced by its secret key (see the template's comments and [secret management](doc/secret-management.md))
* its `profile` describes the cluster's hardware, you can set it to `type: inferred` and Wombat will work it out from the cluster's nodes, quotas or containers (see the [module's documentation](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/kubernetes-api.md#inferred) for the permissions this needs)

### Running in dev mode

If you want to run it in dev mode:

```bash
./mvnw quarkus:dev
```

This will require you to have a functional Java 25+ JDK installed on your machine.

The UI is a Vue 3 + TypeScript SPA in [`src/main/webui`](src/main/webui), its pages load their data from the REST API.

It is integrated with [Quarkus Quinoa](https://docs.quarkiverse.io/quarkus-quinoa/dev/), which will:
* install Node.js `22.22.2`, so you don't need a local one
* start the Vite dev server with hot reload behind the Quarkus port (in dev mode)
* type-check, run tests (Vitest) and bundle the UI into the application (on `./mvnw package`)

When running in dev-mode, you'll have access to the Quarkus dev-ui at `/q/dev-ui/`.

### Custom Extensions

Wombat allows users to provide custom modules built with `wombat-core` (see [repository](https://github.com/illuin-tech/wombat-core)) to extend its functionality.

Custom modules are loaded **_at startup_** from every JAR found in the `extensions` directory (relative to the working directory).
You can use another one with `-Dwombat.module.extension.path=...` or `WOMBAT_MODULE_EXTENSION_PATH=...`.

A few things to note:
* a JAR added later is only loaded after a restart
* a new module is enabled and goes live as soon as it is loaded, if you'd rather have it wait for a redeploy, set `wombat.module.extension.auto-deploy` to `false` (or `WOMBAT_MODULE_EXTENSION_AUTO_DEPLOY=false`)
* modules can be turned off, and the core redeployed, from **Settings > Modules** (more details [in the modules section](doc/modules.md))
* custom modules come after those shipped with Wombat, in the order of the JAR file names, so a custom family module is only tried after Wombat's own until you [move it up](doc/modules.md#the-order-of-the-modules)
* if a module takes settings, they go under `wombat.module.settings`, by module full name (more details [in the module settings section](doc/modules.md#module-settings))

When starting up the app with a custom extension, you should see logs like these:

```
2026-10-01 16:42:56,837 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Loading extensions from /path/to/extensions (1 jar(s))
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.k8s.KubernetesSimulatorModule under tech.illuin.wombat-simulator.kubernetes
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.llm.LLMSimulatorModule under tech.illuin.wombat-simulator.llm
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.WombatModuleConfig] (Quarkus Main Thread) Wiring 21 wombat module(s): [KubernetesAPIModule, KubernetesStaticModule, KeplerModule, ..., KubernetesSimulatorModule, LLMSimulatorModule]
```

## How to build

Building the project requires a Java 25+ JDK. You can use the Maven wrapper (`./mvnw`) to compile, test, and package the application:

```bash
./mvnw compile              # compile it
./mvnw test                 # run all tests
./mvnw package              # package it (as a .jar in target/)
./mvnw package -DskipTests  # package it without running tests
```

## License

This project is licensed under the GNU Affero General Public License v3.0 (AGPL-3.0) ; see the [LICENSE](LICENSE) file for details.

Copyright (c) 2026 Illuin Technology.
