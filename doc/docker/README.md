# Wombat Carbon Tracker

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
* a Java app deployable as [a docker container](https://hub.docker.com/r/illuin/wombat) directly, or on K8S through a [pulumi resource or helm chart](https://github.com/illuin-tech/wombat-k8s)
  * the app exposes a [dashboard](https://github.com/illuin-tech/wombat#dashboard) and [HTTP endpoints](https://github.com/illuin-tech/wombat#http-api)
* a Java SDK, [wombat-core](https://github.com/illuin-tech/wombat-core), for creating custom modules or directly integrating its core features into other systems

More complete documentation can be found [over at GitHub](https://github.com/illuin-tech/wombat).

## How to run

Wombat works out-of-the-box, without any configuration file:

```sh
docker run -p 8080:8080 illuin/wombat:latest
```

From there, open the dashboard at http://localhost:8080 and create your first environment and its assets from the **Environments** page.

This is fine for a first look, but the SQLite database lives in the container, and estimations go through the public Boavizta and Ecologits APIs.

### Running with docker compose

For anything longer lived, here is a sample `compose.yaml` for a basic local setup. It will let you run:
* a Wombat app with an SQLite storage backend, written to `./data`
* local Boavizta & Ecologits APIs

```yaml
services:
  wombat:
    container_name: wombat
    image: illuin/wombat:latest
    ports:
      - "8080:8080"
    volumes:
      - ./application.yaml:/deployments/config/application.yaml:ro
      - ./data:/var/data:rw

  boavizta:
    container_name: boavizta
    image: ghcr.io/boavizta/boaviztapi:2.6.0

  ecologits:
    container_name: ecologits
    image: ghcr.io/mlco2/ecologits-api:0.0.3
```

Next to it, you will need this `application.yaml`, which has Wombat use the local APIs and the mounted SQLite file:

```yaml
persistence:
  backend:
    sqlite:
      jdbc-url: "jdbc:sqlite:/var/data/local.db"

wombat:
  module:
    settings:
      tech.illuin.wombat-module.boavizta:
        uri: "http://boavizta:5000/v1/"
      tech.illuin.wombat-module.ecologits:
        uri: "http://ecologits:8000/"
```

### Provisioning environments (optional)

Environments can also be provisioned from a YAML file, which is kept in sync at every startup (more details [in the provisioning section](https://github.com/illuin-tech/wombat/blob/master/doc/provisioning.md)).

You can either mount it at `/deployments/monitored/monitored-environments.yaml`, or set `WOMBAT_MONITOR_ENVIRONMENTS_FILE` to its path:

```yaml
    volumes:
      - ./monitored-environments.yaml:/deployments/monitored/monitored-environments.yaml:ro
      - ./secrets:/secrets:ro # optional: secrets referenced by assets, such as the kubeconfig of a live kubernetes-api asset
```

The file itself can look something like this:

```yaml
environments:
  demo:
    id: demo
    assets:
      # This type models static Kubernetes container workloads using superposed temporal scenarios.
      # It runs immediately out-of-the-box without requiring live cluster credentials.
      - type: tech.illuin.wombat-module.kubernetes-static
        id: demo-cluster
        environment-id: demo
        profile:
          provider: aws
          instance-type: c5.xlarge
          location: FRA
          lifespan: 5y
          node-count: 1
          zone-id: Europe/Paris
          scenarios:
            - type: constant
              load: 0.10
            - type: user_activity
              baseline-load: 0.10
              peak-load: 0.75
              opening-time: "08:00:00"
              closing-time: "18:00:00"
              applicability:
                days-of-week: [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY]
            - type: batch_activity
              baseline-load: 0.0
              peak-load: 0.90
              trigger-time: "02:00:00"
              duration: PT2H
      # This type models static LLM workloads using superposed temporal scenarios across multiple models.
      # It runs immediately out-of-the-box without requiring external API credentials.
      - type: tech.illuin.wombat-module.llm-static
        id: demo-llm
        environment-id: demo
        profile:
          zone-id: Europe/Paris
          models:
            # Interactive chat assistant model with diurnal user traffic (bell curve on weekdays, over a light baseline)
            - provider: mistralai
              model: mistral-large-latest
              location: FRA
              request-per-year: 1000000
              output-token-per-request: 400
              scenarios:
                - type: constant
                  level: 0.01  # nights and weekends, at a hundredth of the weekday peak
                - type: user_activity
                  opening-time: "08:00:00"
                  closing-time: "18:00:00"
                  curve: bell
                  jitter: 0.05
                  applicability:
                    days-of-week: [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY]
            # Scheduled document/PDF batch extraction model running nocturnal processing jobs
            - provider: openai
              model: gpt-5.5-pro
              location: SWE
              request-per-year: 100000
              output-token-per-request: 2000
              scenarios:
                - type: batch_activity
                  trigger-time: "02:00:00"
                  duration: PT2H
                  smoothing: linear_ramp
      # Alternatively, monitor live clusters via the Kubernetes Metrics API (requires a kubeconfig in a secret source, see compose.yaml):
      # - type: tech.illuin.wombat-module.kubernetes-api
      #   id: prod-cluster
      #   environment-id: demo
      #   settings:
      #     namespaces: # the namespaces you deployed your applications to, all of them when omitted
      #       - my-project-namespace
      #     auth:
      #       type: kubeconfig
      #       key: my-kube # the secret holding your kubeconfig, e.g. the file secrets/my-kube mounted in compose.yaml
      #   # `type: inferred` infers the hardware from the cluster, provided the kubeconfig can read its nodes, or else the
      #   # namespace's quotas or pods
      #   profile:
      #     provider: aws
      #     instance-type: c5.xlarge
      #     location: FRA
      #     lifespan: 5y
```

The static assets run out-of-the-box. To monitor a live cluster with a `kubernetes-api` asset, you will also need to provide its kubeconfig as a secret:
1. save it as `secrets/my-kube`, the file name being the one used in the asset's `settings.auth.key`
2. mount the directory with the `./secrets:/secrets:ro` volume above
3. tell Wombat to read its secrets from there, in your `application.yaml`:

```yaml
wombat:
  secret:
    directory:
      path: /secrets
```

> 🚨 The kubeconfig is read in memory, so it has to inline its certificates and keys (`certificate-authority-data`, `client-certificate-data`, `client-key-data`) rather than point at files.

There are other ways to provide secrets (more details [in the secret management section](https://github.com/illuin-tech/wombat/blob/master/doc/secret-management.md)).

### Custom Extensions

Wombat allows users to provide custom modules built with `wombat-core` (see [repository](https://github.com/illuin-tech/wombat-core)) to extend its functionality.

Custom modules are loaded **_at startup_** from every JAR found in `/deployments/extensions`, so you only need to mount yours there:

```yaml
    volumes:
      - ./extensions:/deployments/extensions:ro
```

You can use another directory with `WOMBAT_MODULE_EXTENSION_PATH`.

When starting up the app with a custom extension, you should see logs like these:

```
2026-10-01 16:42:56,837 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Loading extensions from /path/to/extensions (1 jar(s))
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.k8s.KubernetesSimulatorModule under tech.illuin.wombat-simulator.kubernetes
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.extension.DynamicExtensionLoader] (Quarkus Main Thread) Discovered extension module tech.illuin.wombat.module.simulator.llm.LLMSimulatorModule under tech.illuin.wombat-simulator.llm
2026-10-01 16:42:56,839 INFO  [tech.illuin.wombat.engine.module.WombatModuleConfig] (Quarkus Main Thread) Wiring 21 wombat module(s): [KubernetesAPIModule, KubernetesStaticModule, KeplerModule, ..., KubernetesSimulatorModule, LLMSimulatorModule]
```

You will find more about them [in the GitHub README](https://github.com/illuin-tech/wombat#custom-extensions).
