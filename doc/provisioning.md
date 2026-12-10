# Environments and provisioning

After launching Wombat, Environments and their assets are created from the **Environments** page, or through `api/environments` and `api/assets`.
Monitoring starts as soon as an asset is saved.

Provisioning is an optional alternative: environments declared in a YAML file, kept in sync at every startup.
It suits deployments managed as code (Helm, Pulumi, Docker Compose), where the monitored perimeter is reviewed and versioned like the rest.
Both approaches can be used side by side.

## The environments file

Wombat reads the file at `wombat.monitor.environments-file` (`WOMBAT_MONITOR_ENVIRONMENTS_FILE`), which defaults to `monitored/monitored-environments.yaml` relative to the working directory,
i.e. `/deployments/monitored/monitored-environments.yaml` in the Docker image.
When there is no file there, Wombat provisions nothing and logs it at startup:

```
INFO  [tech.illuin.wombat.engine.monitor.MonitorConfig] No monitored environments file at 'monitored/monitored-environments.yaml', no environment is provisioned
```

The file maps environment ids to their assets:

```yaml
environments:
  demo:
    id: demo
    assets:
      - type: tech.illuin.wombat-module.llm-static
        id: demo-llm
        environment-id: demo
        profile:
          zone-id: Europe/Paris
          models:
            - provider: mistralai
              model: mistral-large-latest
              location: FRA
              request-per-year: 1000000
              output-token-per-request: 400
              scenarios:
                - type: constant
```

An environment may name its `workspace`, a slug, to land in that workspace rather than the default one. A workspace
that does not exist yet is created, named after its id.

Each asset type is documented with its module, in the[`wombat-core` documentation](https://github.com/illuin-tech/wombat-core#core-modules).
The [`monitored-environments.yaml.dist`](../compose/demo-standalone/monitored-environments.yaml.dist) template covers the static types, and comments a live Kubernetes cluster.

## What provisioning means

* The file is the source of truth for what it declares. At every startup, the environments and assets it declares are created or updated, and those it no longer declares are deleted, with their history recorded.
  Removing the file deletes them all at the next startup. Their past metrics are kept, and they come back with their history once declared again.
* Impacts and costs are evaluated with the asset as it was declared at the time, read from its history. An asset is stored in three parts: its profile and its configuration each keep their own history, the rest only its current value. The configuration is what its modules read when resolving its activity, e.g. the scope a Vertex AI asset is queried over (`resource-name`) or the namespaces a cluster's profile is inferred from. Other settings (URLs, proxies, secret keys, names) keep no history and always apply as they are now. If you change an asset's profile or configuration (e.g. after moving a cluster to other nodes), only the time after the change uses the new one. A bucket the change falls into uses the one active at its middle. Before an asset's first recorded change, its oldest recorded profile and configuration apply. A profile left to infer (e.g. from a Kubernetes cluster's nodes) is recorded every 10 minutes (`wombat.evaluator.inferred-profiles.recording-interval`, `off` to record none), as the module that infers it writes it, under the declared profile it was inferred from: each period is evaluated with the profile inferred then, so replacing a cluster's nodes leaves its past figures as they were. The modules keep what they infer for up to an hour, so a change in the cluster can take that long to be recorded. Changing the asset's profile or configuration closes the inferred profile, and the next one is recorded from the new definition. While nothing is recorded under a declared profile yet, and when one of its recorded profiles can no longer be read (e.g. its module was removed), the profile is inferred as the cluster is now; once one is recorded, the time before it takes the first one recorded. Figures already computed are cached for up to 10 minutes (`wombat.evaluator.cache.expire-after-write`), so a new recording can take that long to show. A worker infers the profiles of the clusters it samples and sends them to its aggregator, which records them (see [distributed setup](distributed.md#inferred-profiles)). The **History** button of an asset's card shows its profiles, with the ones inferred from each, and its configurations over time.
* Provisioned environments and assets are read-only from the pages and the API: they show a **Provisioned** lock, and editing or deleting one is a `409`. Change the file instead.
* The file never touches what was created from the pages or the API. Declaring an id one of them already holds fails the startup.
* The file sets the workspace of the environments it declares: they move when it names another one. An environment also
  declared by a worker must be in the same workspace in both, or the startup fails.
* Wombat does not start when a provisioned asset needs a secret that no secret source provides. See [secret management](secret-management.md).

## Workers

A [worker](distributed.md#workers) serves no page nor API: its environments file tells it what to sample, along with
the environments [managed through its API](distributed.md#environments-managed-through-the-api) if enabled, e.g. by a sidecar.
It declares the file's environments to its aggregator, which provisions them the same way, as read-only, in the
workspaces they name. A worker declaring an environment in another workspace than the aggregator's file or another
worker gets a `409`.
