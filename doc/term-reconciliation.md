# Term reconciliation

Modules can declare vocabularies: the terms they know for a given format, e.g. models or model providers. Each
vocabulary names things its own way, so one model often shows up under several terms:
* `hf:Qwen/Qwen3-32B` on Hugging Face
* `modelsdev:alibaba/qwen3-32b` on models.dev
* `openrouter:qwen/qwen3-32b-04-28` on OpenRouter

Wombat reconciles these vocabularies into one of its own, `wombat`, which acts as a bridge between them: each of the
terms above is linked to `wombat:qwen3-32b`. Through that bridge, a module can translate a term from any vocabulary into
its own, e.g. EcoLogits can evaluate a model that OpenRouter reported.

At the time of this writing, the reconciliation covers models (`model-id`) and model providers (`model-provider-id`).
The other formats, e.g. cloud providers and instance types, will be reconciled as well.

![screenshot.encyclopaedia.png](resources/wombat/screenshot.encyclopaedia.png)

## Links

Each term is linked to one wombat term at most, its *head*. A link is either:

* `same`: the term names the same thing as its head, e.g. `hf:Qwen/Qwen3-32B` and `wombat:qwen3-32b`
* `variant`: the term names a variant of its head, and the link tells which kind:
  * `snapshot`: a dated release, e.g. `openrouter:qwen/qwen3-32b-04-28`
  * `tier`: an OpenRouter tier, e.g. `:free` or `:batch`
  * `offering`: a provider serving the model at its own prices, e.g. `openmodels:groq/qwen3-32b`
  * `quantized` or `packaging`: a copy of the model's weights, e.g. `hf:Qwen/Qwen3-32B-FP8`
  * `product`: a hosting product of a provider

A variant listed by two vocabularies or more gets a wombat term of its own, linked as a variant of the model's, e.g.
`wombat:claude-sonnet-4-5-20250929` is a snapshot of `wombat:claude-sonnet-4-5`. This only goes one level deep.

## Resolution

When a module needs a term in its own vocabulary, it asks Wombat to resolve it. The answer says how the term was found:

* `EXACT`: the term already is in the module's vocabulary
* `TRANSLATED`: the vocabulary has a term that names the same thing, found through their shared head
* `APPROXIMATED`: the vocabulary only has a close relative, one link away, and the answer gives the relation it crossed.
  It can be the latest snapshot of a model, the model of a variant, or the model a variant's wombat term belongs to.
  Wombat never crosses more than one link, nor gives an approximation the [vetoes](#rules) would refuse: Mistral Large 2
  is not estimated as Mistral Large 3.
* `GUESSED`: nothing links the two terms, but the vocabulary lists a term under the same key
* nothing otherwise

A term no vocabulary lists, e.g. a model id reported by the Anthropic module, is resolved through its key. Wombat looks
for a wombat term with that key first, then for terms of other vocabularies with that key, as long as they share one
head.

Each module decides which approximations it accepts:

* EcoLogits accepts the relations that keep the same weights (`snapshot`, `tier`, `offering`, `packaging`), since the
  model's impact stays the same
* OpenRouter's cost only accepts a `snapshot`, since a tier or an offering comes with its own prices

## Rules

The reconciliation runs a pipeline of rules per format, in six stages:

1. *sort*: what each term is, e.g. a model, a moving alias like `-latest`, a router, or a variant
2. *guard*: what keeps terms apart
3. *group*: which terms name the same model
4. *anchor*: which groups get a wombat term
5. *link*: how each term links to it
6. *check*: what looks off and deserves a review

Each format's pipeline is declared in `ReconciliationPipelines`, with its rules stage by stage, in the order they run,
and their settings. Each rule is a class of `engine.term.reconciliation.rule`, and its id (e.g. `R2a`) is how link
reasons and flags refer to it.

A few rules worth knowing:

* **Declared identity** (R1): a term giving another term's id joins it, e.g. OpenRouter's `huggingface-id`, or
  models.dev's `provider-model-id`.
* **Normalised key** (R2): two keys name the same model when they match once lowercased, with the author and any
  trailing date cut, and `.` and `_` read as `-`. Keys with the same words in another order (`claude-4.5-sonnet`,
  `claude-sonnet-4-5`) only join when their release dates, prices, context length or parameter count agree (R2b).
* **Vetoes** (V1): two terms of the same snapshot never join when their metadata disagree on modalities, architecture
  or open weights, or when their parameter counts are more than 30 % apart. A model's snapshots may differ (e.g. Mistral
  Large 2 and 3): they still join, but they are flagged.
* **Tuned and base apart** (V2): a vocabulary listing a model both with and without `instruct` says they are two models.

A group listed by two vocabularies or more gets a wombat term. Its key is the group's most common key, lowercased with
its dots kept (`wombat:gpt-3.5-turbo`). Its metadata is what its `same` terms agree on: a single value when they are
within 5 % (or 7 days) of each other, a range when numbers differ more. Other values that differ, prices included, are
left out.

In an asset or a filter, a term written without a vocabulary prefix is read as a wombat term.

## Runs

A reconciliation run follows each refresh of the catalog, on one replica at a time. Assets and configurations refer to wombat terms, so
runs are meant to keep them stable:

* a run works on every term ever listed, so a source that stops listing a term does not break up its group
* a term, once linked, keeps a link: when a run no longer places it, it keeps the last one (`kept`)
* a wombat term that a run no longer produces is retired in favour of the one holding most of its terms, so that assets
  naming it keep resolving

## Report

The Encyclopaedia's *Reconciliation* page explains the latest run:

* each rule, by stage, with its settings and the terms it applied to
* the flags, by category: what looks off, and why each unlinked term was left out
* how each vocabulary's terms resolve: same, snapshot, other variant, or unlinked
* the history of the runs

A wombat term's panel also shows the graph of its links.

## API

The terms, all under `api/terms`:

| Method | Path                  | Does                                                                                                                                                                                                          |
|--------|-----------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `GET`  | `/`                   | Lists the terms, each with its `head`. Takes `sort` (`key`, `name`, `vocabulary` or `metadata.<key>`), `order` (`asc`, `desc`), `has` (a metadata key the terms must give) and `linked` (`true` or `false`) |
| `GET`  | `/neighbours`         | Reads the `term` of `format`, its head, and what [resolution](#resolution) can reach from it: its `same` terms, then the terms one link away, with their `relation`. `vocabulary`, `kind` (`same` or `variant`) and `has` narrow them down |
| `GET`  | `/vocabularies`       | Lists the vocabularies, `wombat` among them with no module once a run has produced wombat terms                                                                                                              |

The report, read-only under `api.term.read`, all under `api/terms/reconciliation`:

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
