# Term reconciliation

Modules name models and providers in their own vocabularies: `hf:Qwen/Qwen3-32B`, `modelsdev:alibaba/qwen3-32b`,
`openrouter:qwen/qwen3-32b-04-28`. After each refresh of the catalog, Wombat reconciles them: it groups the terms that name
the same model, gives each group listed by two vocabularies or more a term of its own vocabulary, `wombat` (here
`wombat:qwen3-32b`), and links every term of the group to it. Modules then translate a term into their own vocabulary through
these links, e.g. to send EcoLogits the model OpenRouter reported, or to price it.

Rules cover model providers (`model-provider-id`) and models (`model-id`). Cloud providers and instance types keep the
Boavizta terms, the only vocabulary listing them.

## Links

Each term links to one wombat term at most, its *head*:
* `same`: it names the same thing, e.g. `hf:Qwen/Qwen3-32B` and `wombat:qwen3-32b`;
* `variant`: it names a variant of it, with its relation: a `snapshot` (a dated release), a `tier` (OpenRouter's `:free`
  or `:batch`), an `offering` (a provider serving the model at its own prices), a `quantized` or `packaging` copy of its
  weights, or a hosting `product` of a provider.

A snapshot or a copy listed by two vocabularies or more gets a wombat term of its own, `wombat:qwen3-32b-20250428`, itself a
variant of the model's: one level only.

## Rules

The rules run stage after stage: *sort* (what each term is: a model, a moving alias like `-latest`, a router, a
variant), *guard* (what keeps terms apart), *group* (which terms are one model), *anchor* (which groups get a wombat
term), *link* (how each term links to it), *check* (what looks off). Each format's pipeline is registered in
`ReconciliationPipelines`: its rules stage by stage, in the order they run, with their parameters. A rule is in the
stage its pipeline puts it in, and its id (`R2a`) only names it in link reasons and flags. Each rule is a class of
`engine.term.reconciliation.rule`, its settings defaulting in the class. A pipeline also attaches what only its rules
share, e.g. how model keys read (`ModelState`), next to the `RunContext` every pipeline has. The helpers the rules share are in `engine.term.reconciliation.tools`, what a run gives
(anchors, links, flags) in `result`, and what each run keeps for the report in `run`.

A few rules worth knowing:
* **Declared identity** (R1): a term naming another's id joins it, e.g. OpenRouter's `huggingface-id`, or models.dev's
  `provider-model-id`.
* **Normalised key** (R2): keys alike once lowercased, the author and a trailing date cut, `.` and `_` as `-`, name one
  model. Words in another order (`claude-4.5-sonnet`, `claude-sonnet-4-5`) join only when their release dates, prices,
  context length or parameter count agree (R2b).
* **Vetoes** (V1): terms of one snapshot whose metadata disagree never join: modalities, architecture, open weights,
  parameter counts more than 30 % apart. A model's snapshots may differ (Mistral Large 2 and 3): they join, flagged.
* **Tuned and base apart** (V2): a vocabulary listing a model with and without `instruct` says they are two models.

A wombat term is keyed by its group's most common key as written, lowercased, dots kept (`wombat:gpt-3.5-turbo`), and
written with its prefix like any other term; a key without one, e.g. in an asset or a filter, reads as a wombat term. Its metadata
is what its same terms agree on: a value within 5 % (or 7 days), a range for numbers that differ; other values that
differ, prices included, are left out.

## Runs

A run is a function of the terms ever listed, unlisted ones included: a source dropping a term does not move its group.
A term no listing held for three days counts as unlisted: it is no longer served nor resolved to, and its link stays.
The terms of a vocabulary no module declares any more, e.g. once its extension is removed, go stale the same way, as
assets and configurations may still name them.
A term once linked always has a head: when a run places it nowhere, e.g. once the rest of its group went to another
anchor, it keeps the link the rules last placed (`kept`), and that link keeps its wombat term listed. When a run no
longer produces a wombat term and no kept link names it, the key is retired to the one holding most of its terms, so
that assets naming it keep resolving. Replicas share a lock in the database: one runs, the others skip. Each run is logged in
`term_reconciliations`, with the links it added, moved and kept, the keys it retired, and its figures; the latest
run also keeps what each rule applied to and its flags, for the report. A rule leaving a term unlinked flags it, e.g. a
group too few vocabularies list, or a variant of a term no wombat term holds.

## Resolution

A module resolving a term into its vocabulary gets:
* `EXACT`: the term is in the vocabulary;
* `TRANSLATED`: the same term of the vocabulary, through the head;
* `APPROXIMATED`, with the relation crossed: the latest snapshot of the model, the model of a variant, or the model a
  variant anchor belongs to. One link only. An approximation the vetoes would refuse is not given: Mistral Large 2 is not
  estimated as Large 3;
* `GUESSED`: the term the vocabulary lists under the same key, when nothing links them;
* nothing otherwise.

A term no catalog lists, e.g. an Anthropic model id, is looked up by its key, a wombat key first. Each module decides
which relations serve it: EcoLogits takes the same weights (`snapshot`, `tier`, `offering`, `packaging`), OpenRouter's
cost takes a `snapshot` only.

## API

* `GET /api/terms` takes `sort` (`key`, `name`, `vocabulary` or `metadata.<key>`), `order` (`asc`, `desc`), `has` (a
  metadata key the terms give) and `linked` (`true` or `false`); each entry tells its `head`.
* `GET /api/terms/neighbours?format=&term=` serves the term, its head, and its neighbours: the term itself (`EXACT`),
  what names the same thing (`TRANSLATED`), and what is one link away (`APPROXIMATED`, with their `relation`), the
  approximations the vetoes would refuse left out; `vocabulary`, `kind` (`same` or `variant`) and `has` narrow them.
* `GET /api/terms/vocabularies` lists `wombat` once the reconciliation produced terms, with no module.

## Report

The Encyclopaedia's *Reconciliation* page explains the latest run: each rule by stage with its settings and what it
applied to, the flags by category, the terms the rules left unlinked among them, how each vocabulary's terms resolve
(same, snapshot, other variant, unlinked), and the runs. A wombat term's panel shows its anchor's graph. The
API serves it, read-only, under `api.term.read`:
* `GET /api/terms/reconciliation`: the latest run and the rules of each format; 404 before any run;
* `GET /api/terms/reconciliation/rules/{format}/{id}`: a page of what a rule applied to;
* `GET /api/terms/reconciliation/flags/categories?format=`, and `/flags?format=&category=` for a page of what the rules
  flagged in one;
* `GET /api/terms/reconciliation/coverage?format=`, and `/coverage/terms?format=&vocabulary=&category=` for the terms
  behind a figure;
* `GET /api/terms/reconciliation/graph?format=&term=`: the anchor a term belongs to, its variant anchors, their terms and
  links, with the flags about them;
* `GET /api/terms/reconciliation/history`: the runs, latest first, with their figures.
