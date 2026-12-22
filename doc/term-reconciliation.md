# Term reconciliation

Modules can declare vocabularies: the terms they know for a given format, e.g. models or model providers.

The thing is, each vocabulary has its own way of naming things, so a single model often shows up under several terms:
* `hf:Qwen/Qwen3-32B` on Hugging Face
* `modelsdev:alibaba/qwen3-32b` on models.dev
* `openrouter:qwen/qwen3-32b-04-28` on OpenRouter

To make sense of this, Wombat reconciles them into a vocabulary of its own, `wombat`, which acts as a bridge between the others.
Here, each of the terms above is linked to `wombat:qwen3-32b`.

From there, a module can translate a term from any vocabulary into its own, e.g. EcoLogits can evaluate a model reported by OpenRouter.

At the time of this writing, the reconciliation covers models (`model-id`) and model providers (`model-provider-id`).
Other formats (e.g. cloud providers and instance types) will come later.

![screenshot.encyclopaedia.png](resources/wombat/screenshot.encyclopaedia.png)

## Links

Each term is linked to at most one wombat term, its *head*. There are two kinds of links:
* `same`: the term names the same thing as its head, e.g. `hf:Qwen/Qwen3-32B` and `wombat:qwen3-32b`
* `variant`: the term names a variant of its head, which can be:
  * `snapshot`: a dated release, e.g. `openrouter:qwen/qwen3-32b-04-28`
  * `tier`: an OpenRouter tier, e.g. `:free` or `:batch`
  * `offering`: a provider serving the model at its own prices, e.g. `openmodels:groq/qwen3-32b`
  * `quantized` or `packaging`: a copy of the model's weights, e.g. `hf:Qwen/Qwen3-32B-FP8`
  * `product`: a hosting product of a provider

If a variant is listed by two vocabularies or more, it gets its own wombat term, which is linked to the model's.
For instance, `wombat:claude-sonnet-4-5-20250929` is a snapshot of `wombat:claude-sonnet-4-5`. This only goes one level deep.

## Resolution

When a module needs a term in its own vocabulary, it asks Wombat to resolve it, and the answer tells how the term was found:
* `EXACT`: the term is already in the module's vocabulary
* `TRANSLATED`: the vocabulary has a term for the same thing, found through their shared head
* `APPROXIMATED`: the vocabulary only has a close relative, one link away (the answer gives the relation it went through)
* `GUESSED`: nothing links the two terms, but the vocabulary lists a term under the same key
* nothing otherwise

An approximation can be the latest snapshot of a model, the model of a variant, or the model a variant's wombat term belongs to.
Wombat never goes further than one link, nor does it give an approximation the [vetoes](#rules) would refuse: Mistral Large 2 won't be estimated as Mistral Large 3.

It's up to each module to decide which approximations it accepts:
* EcoLogits accepts the relations that keep the same weights (`snapshot`, `tier`, `offering`, `packaging`), since the model's impact stays the same
* OpenRouter's cost only accepts a `snapshot`, since tiers and offerings come with their own prices

### Terms without a vocabulary

Some terms aren't listed by any vocabulary, e.g. a model id reported by the Anthropic module. They are resolved through their key:
1. Wombat looks for a wombat term with that key
2. then, for terms of other vocabularies with that key, as long as they share a single head

> 💡 In an asset or a filter, a term written without a vocabulary prefix is read as a wombat term.

## Rules

For each format, the reconciliation runs a pipeline of rules in six stages:
1. *sort*: what each term is, e.g. a model, a moving alias like `-latest`, a router, or a variant
2. *guard*: what keeps terms apart
3. *group*: which terms name the same model
4. *anchor*: which groups get a wombat term
5. *link*: how each term links to it
6. *check*: what looks off and deserves a review

The pipelines are declared in `ReconciliationPipelines`, with their rules in the order they run, and their settings.
Each rule is a class of `engine.term.reconciliation.rule`, and has an id (e.g. `R2a`) that you will find in link reasons and flags.

Here are a few rules worth knowing:

| Rule                          | What it does                                                                                                                                                           |
|-------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Declared identity** (R1)    | A term giving another term's id joins it, e.g. OpenRouter's `huggingface-id`, or models.dev's `provider-model-id`                                                      |
| **Normalised key** (R2)       | Two keys name the same model if they match once lowercased, without the author and any trailing date, and with `.` and `_` read as `-`                                 |
| **Same words** (R2b)          | Keys with the same words in another order (`claude-4.5-sonnet`, `claude-sonnet-4-5`) only join if their release dates, prices, context length or parameter count agree |
| **Vetoes** (V1)               | Two terms of the same snapshot never join if they disagree on modalities, architecture or open weights, or if their parameter counts are more than 30 % apart          |
| **Tuned and base apart** (V2) | A vocabulary listing a model both with and without `instruct` says they are two models                                                                                 |

Note that vetoes are only about a same snapshot: snapshots of a model can differ (e.g. Mistral Large 2 and 3), in which case they still join but are flagged.

### Wombat terms

A group listed by two vocabularies or more gets a wombat term:
* its key is the group's most common key, in lowercase and with its dots kept (`wombat:gpt-3.5-turbo`)
* its metadata is what its `same` terms agree on

For numbers and dates, agreeing means being within 5 % (or 7 days) of each other. Beyond that, numbers become a range.
Any other value that differs is left out, prices included.

## Runs

A reconciliation run follows each refresh of the catalog, on one replica at a time.

As assets and configurations refer to wombat terms, runs try to keep them stable:
* a run works on every term ever listed, so a group won't break up because a source stopped listing one of its terms
* once linked, a term keeps a link: if a run can't place it, it keeps its last one (`kept`)
* a wombat term that isn't produced anymore is retired in favour of the one holding most of its terms, so assets naming it keep resolving

## Report

The *Reconciliation* page of the Encyclopaedia explains the latest run:
* each rule, by stage, with its settings and the terms it applied to
* the flags, by category: what looks off, and why each unlinked term was left out
* how each vocabulary's terms resolve: same, snapshot, other variant, or unlinked
* the history of the runs

You can also open a wombat term's panel to see the graph of its links.

## API

Everything here is read-only, and requires `api.term.read`.

Terms are available under `api/terms`:

| Method | Path            | Does                                                                                                                                                            |
|--------|-----------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `GET`  | `/`             | Lists the terms, each with its `head`                                                                                                                           |
| `GET`  | `/entry`        | Reads the `term` of `format`, with its head                                                                                                                     |
| `GET`  | `/neighbours`   | Reads the `term` of `format`, its head, and what [resolution](#resolution) can reach from it: its `same` terms, then those one link away, with their `relation` |
| `GET`  | `/vocabularies` | Lists the vocabularies (`wombat` is one of them once a run has produced wombat terms, with no module)                                                           |
| `GET`  | `/glossary`     | Lists the metadata keys that terms can give, and what they mean                                                                                                 |

Some of them take filters:
* the list takes `sort` (`key`, `name`, `vocabulary` or `metadata.<key>`), `order` (`asc`, `desc`), `has` (a metadata key the terms must give) and `linked` (`true` or `false`)
* the neighbours take `vocabulary`, `kind` (`same` or `variant`) and `has`

The report is available under `api/terms/reconciliation`:

| Method | Path                       | Does                                                                                                       |
|--------|----------------------------|------------------------------------------------------------------------------------------------------------|
| `GET`  | `/`                        | Reads the latest run and the rules of each format, or `404` before any run                                 |
| `GET`  | `/rules/{format}/{id}`     | Lists a page of the terms a rule applied to                                                                |
| `GET`  | `/flags/categories`        | Lists the flag categories of `format`                                                                      |
| `GET`  | `/flags`                   | Lists a page of the flags of `format` in `category`                                                        |
| `GET`  | `/coverage`                | Reads how each vocabulary's terms of `format` resolve                                                      |
| `GET`  | `/coverage/terms`          | Lists the terms behind a figure, by `format`, `vocabulary` and `category`                                  |
| `GET`  | `/graph`                   | Reads the wombat term the `term` of `format` belongs to, its variants' wombat terms, their terms and links, and the flags about them |
| `GET`  | `/history`                 | Lists the runs, latest first, with their figures                                                           |
