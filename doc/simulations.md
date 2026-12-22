# Simulations

A **simulation** is a sandbox for estimating what a system would emit and cost.
It's a set of asset definitions, copied from real assets or written from scratch, that you can change freely.

Simulations are evaluated on demand and never monitored: nothing is sampled for them, and their results are not stored.

You can manage them from the **Simulations** page, or through `api/simulation/sandbox`.

![screenshot.simulation.png](resources/wombat/screenshot.simulation.png)

> 💡 Not to be confused with `POST /api/simulation`, which is stateless and directly evaluates the payload you give it.

## Simulations and their assets

A simulation has an id, a name, a description, notes and a [reference window](#evaluation). There are two ways to create one:
* **from an existing environment** of its workspace: the assets you pick are copied into it, and the environment is kept as its source
* **from scratch**: it starts empty

From there, you can add more assets, either by copying one from any environment of the same workspace, or by writing one from scratch (with any creatable type whose module is enabled).

Each asset has its own notes, and its id only has to be unique within its simulation.
This means you can have two copies of the same asset in a simulation, they will be evaluated separately.

Some assets are not offered in the pages:

| Asset                   | Why                                                                                                                         |
|-------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| Of an unknown type      | Its module is missing: there is nothing to evaluate it with.                                                                |
| Of a disabled module    | Offered once the module is enabled again. Through the API, such an asset is accepted, and evaluated as `module-disabled`.  |
| Of a `*-simulated` type | Their identity is fixed, and their activity comes with them. The API refuses them too (400): use `llm-static` or `kubernetes-static`, whose scenarios resolve activity over any window. |

By default, a copy takes the id, name and description of its source. Its id may need some adjusting:
* any character outside `[a-z0-9_-]` is replaced by `-` (e.g. a worker's `worker.chatbot` becomes `worker-chatbot`)
* if it's already taken in the simulation, `-2`, `-3`, etc. is appended

### Copies and their source

A copy is a snapshot, it does not follow its source. Its `source` property lets you know where it stands:
* the `assetId` and `environmentId` of the source, as they were when it was copied
* when it was last synced (`syncedAt`)
* a `status`, from comparing both definitions (identities aside)

| `source.status`  | Meaning                                                                                         |
|------------------|-------------------------------------------------------------------------------------------------|
| `in-sync`        | The copy and its source have the same definition.                                               |
| `diverged`       | Either was changed since the copy was created, or last synced. The comparison can't tell which. |
| `source-removed` | The source was deleted. The copy is kept as it is, and can no longer be synced.                 |

An asset written from scratch has no `source`. And as simulation assets don't belong to an environment, they are served without an `environmentId`.

From there, you can:
* **sync** a copy (`POST …/assets/{assetId}/sync`): its definition is replaced by its source's current one, and you lose the changes you made
* **duplicate** a simulation: all its assets are copied, with the links to their sources
* **delete** a simulation: its assets are deleted too, their sources are left as they are

## Evaluation

A simulation is evaluated once, over its **reference window** (a month by default), then the results are scaled to the period shown:

| Period | Length   | Window ends at                 |
|--------|----------|--------------------------------|
| Day    | 24 hours | the current hour               |
| Week   | 7 days   | midnight UTC                   |
| Month  | 30 days  | midnight UTC                   |
| Year   | 365 days | midnight UTC                   |

Scaling is linear, results are simply multiplied by `period / window` (the `factors` of the response).
For instance with a month as reference window, a day is 1/30 of it and a year 365/30.

### Choosing a window

The window has an influence on the results, depending on the asset.

If it is a copy of a monitored asset, it uses the activity recorded over the window:
* a short window follows the latest activity, but whatever happened in it (a peak, a quiet weekend, an outage) is scaled as if it lasted the whole period
* a longer window smooths those out, but is slower to reflect recent changes
* if the window has gaps in its recorded activity, they count as no activity, which lowers the results

If it is a modeled asset, its activity is computed from its scenarios, so the window only matters if a scenario varies over a longer cycle.

To help you spot gaps, each asset has a **coverage**: the share of the window's days (or hours, for a day) with activity.
The page shows it for measured types when it's under 100%, as it means data is missing. For a scenario, it could just be a quiet hour.

> 💡 Nothing is cached: each evaluation builds the asset's components from its stored definition, on the core deployed at that moment (see [modules](modules.md)).
> The impact and cost are computed once per asset over the whole window, whatever its length, and the coverage takes one more activity query.

### Identities

To find the metrics of its source, a copy's activity is read under the source's identity: `(source id, source environment, type)`.

Everything else (the impact, the cost, and the activity of an asset written from scratch) is computed under an identity of its own, which is internal to the app and never served.
Each asset is evaluated with its own components, so the changes you make to a copy never reach the dashboard, nor `api/impact`.

> 🚨 Metrics are looked up by asset id alone, so an asset written from scratch with a measured type (`llm-prometheus`, `kubernetes-api`, etc.) would read the metrics of a real asset with the same id.
> That's an odd case, as such an asset has no data source of its own. A fix in core will scope the lookups to the environment.

### Results

Each asset gets a status:

| Status            | Meaning                                                                                   |
|-------------------|-------------------------------------------------------------------------------------------|
| `ok`              | Evaluated: its results are in the totals.                                                 |
| `no-data`         | Its resolvers found no activity in the window.                                            |
| `module-disabled` | The deployed core has no module for its type, e.g. disabled since the asset was created.  |
| `error`           | The evaluation failed, e.g. a provider refused it: `message` tells why.                   |

You can run an evaluation with `POST /api/simulation/sandbox/{id}/evaluation`. It has two optional parameters:
* the scopes you want (`IMPACT`, `COST`, both by default)
* a `referenceWindow`, to override the simulation's

And here is what you get:

```
{
  window: { start, end, period },
  factors: { DAY: 0.033, WEEK: 0.233, MONTH: 1, YEAR: 12.17 },
  totals: { DAY: { impact, cost }, … },               // summed over the assets evaluated ok; cost: [{ value, currency }]
  assets: [{
    id, status, message, coverage,
    result: [AssetImpact | AssetCost],                // over the window, straight from the evaluator, told apart by `type`
    scaled: {                                         // the standardized part of `result`, scaled to each period
      DAY: { impact, cost, services: [{ serviceId, assetType, impact, cost }] }, …
    }
  }]
}
```

The server does all the scaling, so you never have to multiply anything: just read the period you need.

Only the standardized figures are scaled, i.e. the footprints and costs of the asset and of each service.
The details in `result` (requests, CPU load, etc.) cover the window, and leave out the asset's identity since you already have its `id`.

A cost is a list with one amount per currency (`{ value, currency }`, with an ISO 4217 code). Amounts are summed per currency, and never converted. It is:
* null if you didn't ask for the cost
* empty if nothing was priced, i.e. no module could price the asset (the page shows "Not computed")

## Permissions

| Permission              | Grants                                                                    | Held by          |
|-------------------------|---------------------------------------------------------------------------|------------------|
| `api.simulation.read`   | Reading and evaluating simulations                                        | Every role       |
| `api.simulation.write`  | Creating, changing, duplicating and deleting simulations and their assets | `admin`, and API keys granted it |
| `ui.simulations.read`   | The Simulations pages                                                     | Every role       |
| `ui.simulations.manage` | Creating simulations from the pages, and editing them                     | `admin`          |

Copying assets also requires `api.asset.read`, and you can only copy the assets you can see.

> 🚨 Writing is admin-only for the same reason as for regular assets: they are evaluated with the app's secrets, so someone able to change a copy's endpoint and secret reference could send a stored secret anywhere (see [access control](access-control.md)).

## API

All of these are under `api/simulation/sandbox`:

| Method   | Path                              | Does                                                      |
|----------|-----------------------------------|-----------------------------------------------------------|
| `GET`    | `/`                               | Lists the simulations, with their asset counts            |
| `POST`   | `/`                               | Creates one, copying `assetIds` of `sourceEnvironmentId`  |
| `GET`    | `/{id}`                           | Reads one, with its assets                                |
| `PUT`    | `/{id}`                           | Updates its name, description, notes and reference window |
| `DELETE` | `/{id}`                           | Deletes it, with its assets                               |
| `POST`   | `/{id}/duplicate`                 | Duplicates it under a new id and name                     |
| `POST`   | `/{id}/evaluation`                | Evaluates it                                              |
| `GET`    | `/{id}/assets`                    | Lists its assets, with how each copy stands               |
| `POST`   | `/{id}/assets`                    | Adds a copy of `sourceAssetId`, or an asset from scratch  |
| `GET`    | `/{id}/assets/{assetId}`          | Reads an asset, compared with its source as it is now     |
| `PUT`    | `/{id}/assets/{assetId}`          | Updates an asset's name, description, notes and properties |
| `DELETE` | `/{id}/assets/{assetId}`          | Removes an asset                                          |
| `POST`   | `/{id}/assets/{assetId}/sync`     | Syncs a copy with its source                              |

You will find the schemas in the OpenAPI document (`api/openapi`).
