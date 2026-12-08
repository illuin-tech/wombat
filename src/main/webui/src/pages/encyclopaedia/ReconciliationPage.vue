<script setup lang="ts">
import { isWombat } from '@/domain/term'
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import type { CoverageCategory, ReconciliationRule } from '@/domain/termReconciliation'
import { errorText } from '@/services/api/client'
import {
  fetchCoverage,
  fetchCoveredTerms,
  fetchFlags,
  fetchReconciliation,
  fetchReconciliationHistory,
  fetchRuleTerms,
  fetchUnlinkedReasons,
  fetchUnlinkedTerms,
} from '@/services/api/termReconciliation'
import { asUserDate } from '@/services/format/formatters'
import { useAsync } from '@/services/tools/useAsync'
import DataTable from '@/components/DataTable.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import PageHead from '@/layout/PageHead.vue'
import ListPager from '@/pages/encyclopaedia/components/ListPager.vue'
import RuleReasons from '@/pages/encyclopaedia/components/RuleReasons.vue'
import { termLocation, termType } from '@/pages/encyclopaedia/model/encyclopaedia'
import {
  COVERAGE_CATEGORIES,
  coverageSegments,
  durationText,
  settingsText,
  shareText,
  unlinkedReasonText,
} from '@/pages/encyclopaedia/model/reconciliation'

const reconciliation = useAsync(fetchReconciliation)
const coverage = useAsync(fetchCoverage)
const covered = useAsync(fetchCoveredTerms)
const ruleTerms = useAsync(fetchRuleTerms)
const reasons = useAsync(fetchUnlinkedReasons)
const unlinked = useAsync(fetchUnlinkedTerms)
const history = useAsync(fetchReconciliationHistory)
const flags = useAsync(fetchFlags)
/* every list of the report, a page at a time */
const PAGE = 15
const flagsOffset = ref(0)
const unlinkedOffset = ref(0)
const ruleOffset = ref(0)
const coveredOffset = ref(0)

const format = ref('model-id')
const openedRule = ref<string | null>(null)
const openedCoverage = ref<{ vocabulary: string; category: CoverageCategory } | null>(null)
const openedReason = ref<string | null>(null)

const run = computed(() => reconciliation.data.value?.run ?? null)
const formats = computed(() => (reconciliation.data.value?.pipelines ?? []).map(pipeline => pipeline.format))
const pipeline = computed(() => reconciliation.data.value?.pipelines.find(found => found.format === format.value) ?? null)
const kpis = computed(() => run.value?.kpis.find(found => found.format === format.value) ?? null)
const rules = computed(() => (pipeline.value?.stages ?? []).flatMap(stage => stage.rules))
const noRun = computed(() => reconciliation.error.value !== null && !reconciliation.loading.value)

watch(format, (value) => {
  openedRule.value = null
  openedCoverage.value = null
  openedReason.value = null
  void coverage.run(value)
  void reasons.run(value)
  flagsOffset.value = 0
})

watch([format, flagsOffset], ([value, offset]) => void flags.run(value, offset, PAGE), { immediate: true })

const TIP_WIDTH = 460
const hovered = shallowRef<{ rule: ReconciliationRule; left: number; top: number } | null>(null)

/* a rule's tooltip under its chip, kept within the window */
function showRule(rule: ReconciliationRule, event: Event): void {
  const rect = (event.currentTarget as Element).getBoundingClientRect()
  hovered.value = { rule, left: Math.max(8, Math.min(rect.left, window.innerWidth - TIP_WIDTH - 8)), top: rect.bottom + 6 }
}

function toggleRule(rule: ReconciliationRule): void {
  openedRule.value = openedRule.value === rule.id ? null : rule.id
  ruleOffset.value = 0
  if (openedRule.value) void ruleTerms.run(format.value, rule.id, 0, PAGE)
}

function openCoverage(vocabulary: string, category: CoverageCategory): void {
  openedCoverage.value = { vocabulary, category }
  coveredOffset.value = 0
  void covered.run(format.value, vocabulary, category, 0, PAGE)
}

function pageCovered(offset: number): void {
  coveredOffset.value = offset
  if (openedCoverage.value) void covered.run(format.value, openedCoverage.value.vocabulary, openedCoverage.value.category, offset, PAGE)
}

function pageRule(offset: number): void {
  ruleOffset.value = offset
  if (openedRule.value) void ruleTerms.run(format.value, openedRule.value, offset, PAGE)
}

function pageUnlinked(offset: number): void {
  unlinkedOffset.value = offset
  if (openedReason.value) void unlinked.run(format.value, openedReason.value, offset, PAGE)
}

function openReason(reason: string): void {
  openedReason.value = openedReason.value === reason ? null : reason
  unlinkedOffset.value = 0
  if (openedReason.value) void unlinked.run(format.value, reason, 0, PAGE)
}

function categoryLabel(category: CoverageCategory): string {
  return COVERAGE_CATEGORIES.find(found => found.category === category)?.label ?? category
}

/* a target is a term, or the key of an anchor the rule placed */
function targetLocation(target: string) {
  return termLocation(format.value, target.includes(':') ? target : `wombat:${target}`)
}

onMounted(() => {
  void reconciliation.run()
  void coverage.run(format.value)
  void reasons.run(format.value)
  void history.run(0, 20)
})
</script>

<template>
  <div class="main reconciliation-page">
    <nav class="encyclopaedia-breadcrumb" aria-label="Breadcrumb">
      <RouterLink :to="{ name: 'encyclopaedia' }">Encyclopaedia</RouterLink>
      <span aria-hidden="true">›</span>
      <span>Reconciliation</span>
    </nav>
    <div class="list-head">
      <PageHead
        title="Reconciliation"
        description="How Wombat matches the terms of each vocabulary to wombat terms: the rules it applies, how much of each vocabulary matches, and what does not. It shows the latest run, which follows each refresh of the vocabularies."
      />
      <label v-if="formats.length > 1" class="reconciliation-format">
        <span class="filter-label">Type</span>
        <select v-model="format" class="search-input" id="reconciliationFormat">
          <option v-for="option in formats" :key="option" :value="option">{{ termType(option)?.label ?? option }}</option>
        </select>
      </label>
    </div>

    <p v-if="noRun" class="page-desc">{{ errorText(reconciliation.error.value) }}</p>
    <SkeletonBlock v-else-if="!run" width="60%" height="14px" />
    <template v-else>
      <div class="reconciliation-figures">
        <div class="reconciliation-figure"><span class="filter-label">Last run</span><span>{{ asUserDate(run.startedAt) }}</span><span class="page-desc">took {{ durationText(run.durationMs) }}</span></div>
        <div class="reconciliation-figure"><span class="filter-label">Links</span><span>{{ run.added.toLocaleString('en-US') }} added</span><span class="page-desc">{{ run.moved }} moved, {{ run.dropped }} dropped, {{ run.retired }} key(s) retired</span></div>
        <template v-if="kpis">
          <div class="reconciliation-figure"><span class="filter-label">Terms read</span><span>{{ kpis.terms.toLocaleString('en-US') }}</span></div>
          <div class="reconciliation-figure"><span class="filter-label">Wombat terms</span><span>{{ kpis.anchors.toLocaleString('en-US') }}</span><span class="page-desc">and {{ kpis.variantAnchors.toLocaleString('en-US') }} variant ones</span></div>
          <div class="reconciliation-figure"><span class="filter-label">Unlinked</span><span>{{ kpis.unlinked.toLocaleString('en-US') }}</span></div>
          <div class="reconciliation-figure"><span class="filter-label">Flags</span><span>{{ kpis.flags.toLocaleString('en-US') }}</span></div>
        </template>
      </div>
      <div v-if="run.error" class="form-error" role="alert">The latest run failed: {{ run.error }}</div>
    </template>

    <DataTable title="Coverage">
      <div v-if="coverage.error.value" class="form-error" role="alert">{{ errorText(coverage.error.value) }}</div>
      <table class="record-table">
        <thead>
          <tr><th>Vocabulary</th><th>Terms</th><th>How they resolve</th><th v-for="category in COVERAGE_CATEGORIES" :key="category.category" :title="category.description"><span :class="['coverage-key', `coverage-${category.category}`]" aria-hidden="true" />{{ category.label }}</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in coverage.data.value ?? []" :key="row.vocabulary">
            <td><span class="vocabulary-tag" :class="{ 'wombat-mark': isWombat(row.vocabulary) }">{{ row.vocabulary }}</span></td>
            <td>{{ row.terms.toLocaleString('en-US') }}</td>
            <td>
              <span class="coverage-bar" role="img" :aria-label="coverageSegments(row).map(segment => `${segment.label} ${shareText(segment.share)}`).join(', ')">
                <span
                  v-for="segment in coverageSegments(row)"
                  :key="segment.category"
                  :class="['coverage-segment', `coverage-${segment.category}`]"
                  :style="{ width: `${segment.share * 100}%` }"
                  :title="`${segment.label}: ${segment.count.toLocaleString('en-US')} (${shareText(segment.share)})`"
                />
              </span>
            </td>
            <td v-for="category in COVERAGE_CATEGORIES" :key="category.category">
              <button v-if="row[category.category] > 0" :class="['btn-link-inline', `coverage-text-${category.category}`]" type="button" @click="openCoverage(row.vocabulary, category.category)">
                {{ row[category.category].toLocaleString('en-US') }}
              </button>
              <span v-else class="page-desc">0</span>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="openedCoverage" class="reconciliation-list">
        <div class="reconciliation-list-head">
          <span><span class="vocabulary-tag" :class="{ 'wombat-mark': isWombat(openedCoverage.vocabulary) }">{{ openedCoverage.vocabulary }}</span> {{ categoryLabel(openedCoverage.category) }}: {{ (covered.data.value?.total ?? 0).toLocaleString('en-US') }} term(s)</span>
          <button class="btn-reset" type="button" @click="openedCoverage = null">Close</button>
        </div>
        <div v-if="covered.error.value" class="form-error" role="alert">{{ errorText(covered.error.value) }}</div>
        <table class="record-table">
          <thead><tr><th>Term</th><th>Name</th><th>Wombat term</th><th>Placed by</th></tr></thead>
          <tbody>
            <tr v-for="row in covered.data.value?.terms ?? []" :key="row.term">
              <td><RouterLink :to="termLocation(format, row.term)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(row.term) }">{{ row.term }}</code></RouterLink></td>
              <td>{{ row.name }}</td>
              <td>
                <RouterLink v-if="row.head" :to="termLocation(format, row.head)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(row.head) }">{{ row.head }}</code></RouterLink>
                <span v-if="row.relation" class="vocabulary-tag">{{ row.relation }}</span>
              </td>
              <td><RuleReasons :placed-by="row.placedBy" /></td>
            </tr>
          </tbody>
        </table>
        <ListPager :offset="coveredOffset" :shown="covered.data.value?.terms.length ?? 0" :total="covered.data.value?.total ?? 0" :size="PAGE" @page="pageCovered" />
      </div>
    </DataTable>

    <DataTable v-if="pipeline" title="Pipeline">
      <p class="page-desc reconciliation-intro">The rules run from left to right. Hover a rule to see what it does, click it to see the terms it applied to.</p>
      <div class="pipeline-flow">
        <template v-for="(group, index) in pipeline.stages" :key="group.stage">
          <span v-if="index > 0" class="pipeline-arrow" aria-hidden="true">→</span>
          <section class="pipeline-stage" :aria-label="group.label">
            <div class="pipeline-stage-head" :title="group.description">{{ group.label }}</div>
            <button
              v-for="rule in group.rules"
              :key="rule.id"
              type="button"
              :class="['pipeline-rule', { selected: openedRule === rule.id, idle: rule.applied === 0 }]"
              :aria-pressed="openedRule === rule.id"
              :aria-describedby="hovered?.rule.id === rule.id ? 'pipeline-tip' : undefined"
              @mouseenter="showRule(rule, $event)"
              @mouseleave="hovered = null"
              @focus="showRule(rule, $event)"
              @blur="hovered = null"
              @click="toggleRule(rule)"
            >
              <code class="tech-name">{{ rule.id }}</code>
              <span class="pipeline-rule-name">{{ rule.name }}</span>
              <span class="vocabulary-count-value">{{ rule.applied.toLocaleString('en-US') }}</span>
            </button>
          </section>
        </template>
      </div>
      <div v-if="openedRule" class="reconciliation-list">
        <div class="reconciliation-list-head">
          <span><code class="tech-name">{{ openedRule }}</code> {{ rules.find(rule => rule.id === openedRule)?.name }}: {{ (ruleTerms.data.value?.total ?? 0).toLocaleString('en-US') }} applied</span>
          <button class="btn-reset" type="button" @click="openedRule = null">Close</button>
        </div>
        <div v-if="ruleTerms.error.value" class="form-error" role="alert">{{ errorText(ruleTerms.error.value) }}</div>
        <SkeletonBlock v-else-if="ruleTerms.loading.value && !ruleTerms.data.value" width="40%" height="14px" />
        <p v-else-if="(ruleTerms.data.value?.total ?? 0) === 0" class="page-desc reconciliation-intro">It applied to nothing in the latest run.</p>
        <ul v-else class="reconciliation-targets">
          <li v-for="target in ruleTerms.data.value?.targets ?? []" :key="target.target">
            <RouterLink :to="targetLocation(target.target)"><code class="tech-name" :class="{ 'wombat-mark': !target.target.includes(':') || isWombat(target.target) }">{{ target.target }}</code></RouterLink>
            <span v-if="target.why" class="page-desc">{{ target.why }}</span>
          </li>
        </ul>
        <ListPager :offset="ruleOffset" :shown="ruleTerms.data.value?.targets.length ?? 0" :total="ruleTerms.data.value?.total ?? 0" :size="PAGE" @page="pageRule" />
      </div>
      <div v-if="hovered" id="pipeline-tip" class="floating-tip" role="tooltip" :style="{ left: `${hovered.left}px`, top: `${hovered.top}px`, width: `${TIP_WIDTH}px` }">
        <span><code class="tech-name">{{ hovered.rule.id }}</code> <strong>{{ hovered.rule.name }}</strong></span>
        <span>{{ hovered.rule.description }}</span>
        <span v-if="settingsText(hovered.rule.settings)" class="page-desc">Settings: <code>{{ settingsText(hovered.rule.settings) }}</code></span>
        <span class="page-desc">Applied {{ hovered.rule.applied.toLocaleString('en-US') }} time(s) in the latest run.</span>
      </div>
    </DataTable>

    <DataTable v-if="(flags.data.value?.total ?? 0) > 0" title="Flags">
      <table class="record-table">
        <thead><tr><th>Rule</th><th>What</th><th>About</th></tr></thead>
        <tbody>
          <tr v-for="(flag, index) in flags.data.value?.flags ?? []" :key="flagsOffset + index">
            <td><code class="tech-name">{{ flag.rule }}</code></td>
            <td><span :class="flag.severity === 'WARN' ? 'form-error' : ''">{{ flag.category }}</span><div class="page-desc">{{ flag.note }}</div></td>
            <td>
              <RouterLink v-for="anchor in flag.anchors" :key="anchor" class="reconciliation-chip" :to="termLocation(format, `wombat:${anchor}`)"><code class="tech-name">wombat:{{ anchor }}</code></RouterLink>
              <RouterLink v-for="term in flag.terms" :key="term" class="reconciliation-chip" :to="termLocation(format, term)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(term) }">{{ term }}</code></RouterLink>
            </td>
          </tr>
        </tbody>
      </table>
      <ListPager :offset="flagsOffset" :shown="flags.data.value?.flags.length ?? 0" :total="flags.data.value?.total ?? 0" :size="PAGE" @page="offset => flagsOffset = offset" />
    </DataTable>

    <DataTable v-if="(reasons.data.value ?? []).length > 0" title="Unlinked terms">
      <p class="page-desc reconciliation-intro">Terms that do not match a wombat term, grouped by reason. Pick a reason to see its terms.</p>
      <div class="reconciliation-reasons">
        <button
          v-for="row in reasons.data.value ?? []"
          :key="row.reason"
          :class="['reconciliation-reason', { selected: openedReason === row.reason }]"
          type="button"
          :aria-pressed="openedReason === row.reason"
          @click="openReason(row.reason)"
        >
          <span>{{ unlinkedReasonText(row.reason) }}</span>
          <span class="vocabulary-count-value">{{ row.count.toLocaleString('en-US') }}</span>
        </button>
      </div>
      <div v-if="openedReason" class="reconciliation-list">
        <div v-if="unlinked.error.value" class="form-error" role="alert">{{ errorText(unlinked.error.value) }}</div>
        <table class="record-table">
          <thead><tr><th>Term</th><th>Similar terms</th><th>Rule</th></tr></thead>
          <tbody>
            <tr v-for="row in unlinked.data.value?.terms ?? []" :key="row.term">
              <td><RouterLink :to="termLocation(format, row.term)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(row.term) }">{{ row.term }}</code></RouterLink></td>
              <td>
                <RouterLink v-for="other in row.group" :key="other" class="reconciliation-chip" :to="termLocation(format, other)"><code class="tech-name" :class="{ 'wombat-mark': isWombat(other) }">{{ other }}</code></RouterLink>
                <em v-if="row.group.length === 0" class="page-desc">None</em>
              </td>
              <td><RuleReasons v-if="row.rule" :placed-by="[{ rule: row.rule, why: row.why ?? '' }]" /><em v-else class="page-desc">None</em></td>
            </tr>
          </tbody>
        </table>
        <ListPager :offset="unlinkedOffset" :shown="unlinked.data.value?.terms.length ?? 0" :total="unlinked.data.value?.total ?? 0" :size="PAGE" @page="pageUnlinked" />
      </div>
    </DataTable>

    <DataTable v-if="(history.data.value?.runs ?? []).length > 0" title="Runs">
      <table class="record-table">
        <thead><tr><th>Started</th><th>Took</th><th>Links</th><th>Wombat terms</th><th>Unlinked</th><th>Flags</th></tr></thead>
        <tbody>
          <tr v-for="row in history.data.value?.runs ?? []" :key="row.startedAt">
            <td>{{ asUserDate(row.startedAt) }}</td>
            <td>{{ durationText(row.durationMs) }}</td>
            <td>
              <span v-if="row.error" class="form-error">Failed: {{ row.error }}</span>
              <span v-else>+{{ row.added }} · {{ row.moved }} moved · −{{ row.dropped }} · {{ row.retired }} retired</span>
            </td>
            <td>{{ row.kpis.find(found => found.format === format)?.anchors.toLocaleString('en-US') ?? '' }}</td>
            <td>{{ row.kpis.find(found => found.format === format)?.unlinked.toLocaleString('en-US') ?? '' }}</td>
            <td>{{ row.kpis.find(found => found.format === format)?.flags.toLocaleString('en-US') ?? '' }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="(history.data.value?.total ?? 0) > 20" class="table-empty">The latest 20 of {{ history.data.value?.total.toLocaleString('en-US') }} runs.</div>
    </DataTable>
  </div>
</template>
