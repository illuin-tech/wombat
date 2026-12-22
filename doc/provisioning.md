# Environments and provisioning

After launching Wombat, environments and their assets are created from the **Environments** page, or through `api/environments` and `api/assets`.
Monitoring starts as soon as an asset is saved.

Provisioning is an optional alternative: you declare environments in a YAML file, and Wombat keeps them in sync at every startup.
It suits deployments managed as code (Helm, Pulumi, Docker Compose), where the monitored perimeter is reviewed and versioned like the rest.

Both approaches can be used side by side.

## The environments file

By default, Wombat reads the file at `monitored/monitored-environments.yaml`, relative to the working directory (i.e. `/deployments/monitored/monitored-environments.yaml` in the Docker image).
You can point it somewhere else with `wombat.monitor.environments-file` (or `WOMBAT_MONITOR_ENVIRONMENTS_FILE`).

If there is no file there, nothing is provisioned and you will see this at startup:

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

There are two parts to an asset:
* its `profile` is what the asset is (e.g. a cluster's instance type and location, or the models an LLM serves)
* its `settings` are how to reach it (e.g. a cluster's namespaces and kubeconfig)

Each asset type is documented along with its module, in the [`wombat-core` documentation](https://github.com/illuin-tech/wombat-core#core-modules).
You can also start from the [`monitored-environments.yaml.dist`](../compose/demo-standalone/monitored-environments.yaml.dist) template, it covers the static types and has a live Kubernetes cluster in comments.

An environment can also name its `workspace` (a slug), otherwise it lands in the default one.
If that workspace doesn't exist yet, it is created and named after its id.

## What provisioning means

The file is the source of truth for what it declares, so at every startup:
* the environments and assets it declares are created or updated
* those it no longer declares are deleted, with their history recorded (as a result, removing the file deletes them all)
* environments move to another workspace if the file names a different one

Past metrics are kept after a deletion, and an asset comes back with its history if you declare it again.

Provisioned environments and assets are read-only from the pages and the API: they show a **Provisioned** lock, and trying to edit or delete one gets you a `409`.
On the other hand, the file never touches what was created from the pages or the API.

> 🚨 Wombat won't start if the file:
> * declares an id that is already used by something created from the pages or the API
> * declares an environment that a worker already declares in another workspace
> * declares an asset requiring a secret that no secret source provides (see [secret management](secret-management.md))

### Changing an asset over time

Impacts and costs are evaluated with the asset as it was declared at the time:
* its `profile` has a history, if you change it (e.g. after moving a cluster to other nodes) only the time after the change uses the new one
* its `settings` don't, they only tell how the asset is reached so the current ones apply to any period

When a change falls in the middle of a time bucket, the profile used is the one active at the bucket's middle.
Anything before the first recorded profile uses that first profile.

You can see the changes made to an asset with the **History** button on its card.

> 💡 Computed figures are cached for up to 10 minutes (`wombat.evaluator.cache.expire-after-write`), so a new profile can take that long to show.

### Inferred profiles

Some profiles can be inferred by Wombat with `type: inferred`, e.g. from the nodes of a Kubernetes cluster:
* the profile is inferred each time the asset is sampled (at its `period`), and recorded if it changed: replacing a cluster's nodes leaves its past figures as they were
* if you edit the asset's profile, inferred profiles start over: the next one covers the time since your edit
* if the profile can't be inferred (e.g. the cluster is unreachable), the asset is still sampled and that time is reported as not inferred, until a profile is recorded to cover it

In a distributed setup, workers send the profiles they infer along with their declaration (more details [in the distributed setup section](distributed.md#inferred-profiles)).

## Workers

A [worker](distributed.md#workers) has no page to create environments from, so its environments file tells it what to sample.
It can be completed with environments [managed through its API](distributed.md#environments-managed-through-the-api) if you enable it, e.g. for a sidecar.

The worker declares the file's environments to its aggregator, which provisions them the same way: as read-only, and in the workspaces they name.
If the aggregator's file or another worker already declares an environment in a different workspace, the worker gets a `409`.
