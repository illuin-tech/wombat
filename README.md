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
* `api/impact` is the equivalent of the dashboard but in JSON form, it makes it possible to query active environments and get impact estimations for their services; assets that could not be evaluated are listed with their reason in the response's `status.metadata.failures`
* `api/simulation` is for getting estimates over entirely manufactured asset descriptions and service activity summary, and `api/simulation/sandbox` for the simulations kept by Wombat: see [simulations](doc/simulations.md)
* `api/modules` is for listing, ordering and managing registered `WombatModules` and their asset types: see [modules](doc/modules.md)
* `api/environments` is for getting information about active environments
* `api/workspaces` is for managing the workspaces that organize environments and simulations. `api/impact`, `api/environments`, `api/assets` and `api/simulation/sandbox` act in the workspace named by their `workspace` parameter, the default one when it is absent
* `api/metrics` is for pushing sampled metrics from worker instances to an aggregator, see [distributed setup](doc/distributed.md)
* `api/secrets` provides admin-only management of the optional encrypted database secret store; see [secret management](doc/secret-management.md)
* `api/terms` is for browsing the terms the modules know, e.g. models and providers, and how other vocabularies name them: see [term reconciliation](doc/term-reconciliation.md)

Wombat exposes an OpenAPI and Swagger at the following paths:

* `api/openapi`
* `api/swagger`

## How It Works

Wombat works by doing a few things:
1. **Configuration**: the user declares the environments and assets that define the scope of the activity to be measured, from the dashboard, the API or an optional provisioning file: either through actual data-source connectors (e.g. querying a K8S cluster's metrics API) or through declarative hypothesis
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

* source activity data: either for other OSS projects (for which we'll work on expanding in the [core modules](https://github.com/illuin-tech/wombat-core#core-modules) or your own custom-made platform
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

Here is a list of the current integrations shipped as core modules. Asset-type modules each define a kind of asset, family modules serve every asset of their family:

| Module                                                  | Family        | Description                                                                                                                                   |
|---------------------------------------------------------|---------------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| `tech.illuin.wombat-module.kubernetes-api`              | K8S Container | Connects to Kubernetes cluster APIs to poll CPU and memory resource metrics.                                                                  |
| `tech.illuin.wombat-module.kubernetes-static`           | K8S Container | Models static Kubernetes container workloads using node counts and superposed temporal scenarios.                                             |
| `tech.illuin.wombat-module.kepler`                      | K8S Container | Polls the CPU usage and electric power Kepler measures per container, from Prometheus.                                                        |
| `tech.illuin.wombat-module.scaphandre`                  | K8S Container | Polls the CPU usage and electric power Scaphandre attributes per container, from Prometheus.                                                  |
| `tech.illuin.wombat-module.llm-openrouter`              | LLM Service   | Queries OpenRouter for per-model token usage and reported cost over the evaluated time range.                                                 |
| `tech.illuin.wombat-module.llm-prometheus`              | LLM Service   | Queries Prometheus via PromQL for LLM inference telemetry.                                                                                    |
| `tech.illuin.wombat-module.llm-static`                  | LLM Service   | Models static LLM workloads from a yearly request volume per model, shaped by temporal scenarios.                                             |
| `tech.illuin.wombat-module.llm-anthropic`               | LLM Service   | Queries the Anthropic Admin usage report for per-model token usage over the evaluated time range.                                             |
| `tech.illuin.wombat-module.llm-vertexai`                | LLM Service   | Queries the VertexAI metrics API for per-model token usage over the evaluated time range.                                                     |
| `tech.illuin.wombat-module.boavizta` (family)           | K8S Container | Estimates multi-criteria environmental impacts (GHG emissions, primary energy, abiotic depletion) for server workloads using the Boavizta API |
| `tech.illuin.wombat-module.ecologits` (family)          | LLM Service   | Estimates multi-criteria environmental footprints for AI/LLM inferences using EcoLogits                                                       |
| `tech.illuin.wombat-module.kubernetes-metrics` (family) | K8S Container | Aggregates the container and node activity metrics sourced into the metric store (SQLite, Postgres, Micrometer..)                             |
| `tech.illuin.wombat-module.llm-metrics` (family)        | LLM Service   | Aggregates the LLM service activity metrics sourced into the metric store (SQLite, Postgres, Micrometer..)                                    |

More information on each of these modules can be found [in the `wombat-core` documentation](https://github.com/illuin-tech/wombat-core#core-modules).

## Documentation

* [Environments and provisioning](doc/provisioning.md): creating environments from the dashboard or the API, and optionally provisioning them from a YAML file
* [Access control (OpenID Connect)](doc/access-control.md): how to configure access control on the app through user credentials and API keys
* [Secret management](doc/secret-management.md): how to provide necessary credentials to Wombat connectors
* [Metric compaction](doc/compaction.md): how sourced metrics are folded before being served, and the effects of tuning the compaction window
* [Term reconciliation](doc/term-reconciliation.md): how Wombat links the vocabularies of the modules through one of its own, and how modules use it to translate terms
* [Distributed setup](doc/distributed.md): the standalone, aggregator and worker modes, for workers sampling remote environments and pushing their metrics to an aggregator
* [Telemetry](doc/telemetry.md): Wombat's own metrics and logs, scraped on `/q/metrics` or pushed over OpenTelemetry (OTLP), e.g. from every node of a distributed setup to one backend
* [Modules and core deployments](doc/modules.md): enabling modules from Settings > Modules, redeploying the core, and how replicas converge on it
* [Simulations](doc/simulations.md): what-if copies of real assets or definitions from scratch, how they are evaluated over a reference window and scaled to a period, and their permissions

## How to run

Wombat works out of the box: it needs no configuration file to start. Run its image, open the dashboard, and create
your first environment and its assets from the **Environments** page:

```bash
docker run -p 8080:8080 illuin/wombat:latest
```

This keeps its SQLite database in the container and uses the public Boavizta and Ecologits APIs, which suits a first
look. For anything longer lived, the sample docker compose file for a basic local setup [here](compose/demo-standalone/compose.yaml) runs:

* a Wombat app with an SQLite storage backend
* local Boavizta & Ecologits APIs

Create its `application.yaml` from [`application.yaml.dist`](compose/demo-standalone/application.yaml.dist), which can
be used as is: it points the connectors to the local Boavizta and Ecologits APIs, and enables the SQLite backend. Then
run `docker compose -f compose/demo-standalone/compose.yaml up`.

Optionally, environments can also be provisioned from a YAML file, kept in sync at every startup: see
[environments and provisioning](doc/provisioning.md). To try it, create `monitored-environments.yaml` from
[`monitored-environments.yaml.dist`](compose/demo-standalone/monitored-environments.yaml.dist), whose comments tell what
to adapt, and uncomment its volume in `compose.yaml`. A live `kubernetes-api` asset also needs a kubeconfig, which it names
by its secret key: see the template's comments and [secret management](doc/secret-management.md). Its `profile` can be
left out, the cluster's hardware then being inferred from its nodes, quotas or containers: see the
[module's documentation](https://github.com/illuin-tech/wombat-core/blob/master/doc/module/kubernetes-api.md#inferred)
for the permissions this needs.

For a distributed setup (an aggregator and two workers), see [running it locally](doc/distributed.md#running-it-locally).

### Running in dev mode

If you want to run it in dev mode:

```bash
./mvnw quarkus:dev
```

This will require you to have a functional Java 25+ JDK installed on your machine.

The UI is a Vue 3 + TypeScript SPA in [`src/main/webui`](src/main/webui), integrated with [Quarkus Quinoa](https://docs.quarkiverse.io/quarkus-quinoa/dev/): dev mode starts the Vite dev server with hot reload behind the Quarkus port, and `./mvnw package` type-checks, runs tests (Vitest) and bundles it into the application.

Quinoa installs Node.js `22.22.2`, so no local Node is required. Pages load their data from the REST API.

When running in dev-mode, you'll have access to the Quarkus dev-ui at `/q/dev-ui/`.

### Custom Extensions

Wombat allows user to provide custom modules built with `wombat-core` (see [repository](https://github.com/illuin-tech/wombat-core)) to extend its functionality.

Custom modules are loaded **_at startup_** from every JAR found in `wombat.module.extension.path`
(defaults to `extensions`, relative to the working directory). Override it with `-Dwombat.module.extension.path=...` or `WOMBAT_MODULE_EXTENSION_PATH=...`.
A JAR added later is only loaded after a restart. Once loaded, a module is enabled; it is turned off, and the core
redeployed, from **Settings > Modules**: see [modules](doc/modules.md). A module seen for the first time goes live at
that startup, unless `wombat.module.extension.auto-deploy` is `false` (`WOMBAT_MODULE_EXTENSION_AUTO_DEPLOY=false`): it
then waits for a redeploy. The modules of the JARs come after those Wombat ships, in the order of the JAR file names: a
family module of an extension is only tried after those of Wombat, until moved up from Settings > Modules, see
[the order of the modules](doc/modules.md#the-order-of-the-modules). A module taking settings is given them under
`wombat.module.settings`, by its full name: see [module settings](doc/modules.md#module-settings).

When starting up the app with a custom extension, you should see logs like these:

```
2026-10-01 16:42:56,837 INFO  [tech.illuin.wombat.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Loading extensions from /path/to/extensions (1 jar(s))
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.k8s.KubernetesSimulatorModule under tech.illuin.wombat-simulator.kubernetes
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.llm.LLMSimulatorModule under tech.illuin.wombat-simulator.llm
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.module.WombatModuleConfig] (Quarkus Main Thread) Wiring 6 wombat module(s): [KubernetesSimulatedModule, LLMSimulatedModule, LLMStaticModule, KubernetesAPIModule, KubernetesSimulatorModule, LLMSimulatorModule]
```

## How to build

Building the project requires a Java 25+ JDK. You can use the Maven wrapper (`./mvnw`) to compile, test, and package the application:

Compile it:

```bash
./mvnw compile
```

Run all tests:

```bash
./mvnw test
```

Package it (as a .jar in `target/`):

```bash
./mvnw package
```

To package it without running tests, append `-DskipTests`:

```bash
./mvnw package -DskipTests
```

## License

This project is licensed under the GNU Affero General Public License v3.0 (AGPL-3.0) ; see the [LICENSE](LICENSE) file for details.

Copyright (c) 2026 Illuin Technology.
