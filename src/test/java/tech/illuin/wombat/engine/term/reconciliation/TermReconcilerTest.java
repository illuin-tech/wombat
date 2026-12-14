package tech.illuin.wombat.engine.term.reconciliation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.FormatResult;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The pipelines against the review tool ({@code .junie/tools/term-review/rules.mjs}), which produced the expected links
 * from the same fixture: a slice of the dev catalog (2026-12-06) holding the families that exercise every rule, e.g.
 * Claude Sonnet 4.5 and its snapshot, Ministral 3B, Mistral Large's three releases and its alias, GPT-3.5 written two
 * ways, Llama 3.1 8B and its Instruct, Qwen3 32B's offerings and quantizations.
 */
class TermReconcilerTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void reconcile_linksModelsAsTheReviewToolDoes() throws IOException
    {
        assertEquals(expected("model-id"), links(TermReconciler.standard().reconcile(TermFormat.MODEL_ID, fixture(TermFormat.MODEL_ID))));
    }

    @Test
    void reconcile_linksProvidersAsTheReviewToolDoes() throws IOException
    {
        assertEquals(expected("model-provider-id"), links(TermReconciler.standard().reconcile(TermFormat.MODEL_PROVIDER_ID, fixture(TermFormat.MODEL_PROVIDER_ID))));
    }

    @Test
    void reconcile_givesTheSameAnchors_whateverTheOrderOfTheTerms() throws IOException
    {
        List<TermEntry> entries = new ArrayList<>(fixture(TermFormat.MODEL_ID));
        Collections.reverse(entries);

        assertEquals(expected("model-id"), links(TermReconciler.standard().reconcile(TermFormat.MODEL_ID, entries)));
    }

    @Test
    void reconcile_tracesEveryRule_inOrder_andFlagsWhatStaysUnlinked() throws IOException
    {
        FormatResult result = TermReconciler.standard().reconcile(TermFormat.MODEL_ID, fixture(TermFormat.MODEL_ID));

        assertEquals(ReconciliationPipelines.standard().of(TermFormat.MODEL_ID).orElseThrow().rules().stream().map(rule -> rule.info().id()).toList(), result.traces().stream().map(trace -> trace.info().id()).toList());
        assertTrue(result.traces().stream().filter(trace -> trace.info().id().equals("R2b")).findFirst().orElseThrow().targets().containsKey("ecologits:gpt-35-turbo"));
        assertTrue(result.flags().stream().anyMatch(flag -> flag.rule().equals("A1") && flag.category().equals(RunContext.TOO_FEW_VOCABULARIES) && flag.terms().contains("hf:google/gemma-4-31B")));
        assertTrue(result.flags().stream().anyMatch(flag -> flag.rule().equals("V2") && flag.terms().equals(List.of("hf:google/gemma-4-31B", "hf:google/gemma-4-31B-it"))));
    }

    /* nothing gathers the terms no rule placed: the rule leaving one out says so */
    @Test
    void reconcile_flagsEveryTermItLeavesUnlinked() throws IOException
    {
        Set<String> leftOut = Set.of("Router or moving entry", RunContext.UNLINKED_VARIANT, RunContext.TOO_FEW_VOCABULARIES);
        for (TermFormat format : List.of(TermFormat.MODEL_ID, TermFormat.MODEL_PROVIDER_ID))
        {
            List<TermEntry> entries = fixture(format);
            FormatResult result = TermReconciler.standard().reconcile(format, entries);
            Set<String> linked = result.anchors().stream().flatMap(Anchor::allLinks).map(Link::term).collect(Collectors.toSet());
            Set<String> flagged = result.flags().stream()
                .filter(flag -> leftOut.contains(flag.category()) || flag.note().endsWith("left unlinked"))
                .flatMap(flag -> flag.terms().stream())
                .collect(Collectors.toSet());

            assertEquals(List.of(), entries.stream().map(entry -> entry.term().value()).filter(term -> !linked.contains(term) && !flagged.contains(term)).toList());
            assertEquals(List.of(), flagged.stream().filter(linked::contains).toList());
        }
    }

    @Test
    void reconcile_keysWithTheirAuthor_twoGroupsAVetoKeptApart()
    {
        FormatResult result = TermReconciler.standard().reconcile(TermFormat.MODEL_ID, split("foo"));

        assertEquals(List.of("lab/foo", "mistral/foo"), result.anchors().stream().map(anchor -> anchor.key).toList());
        assertTrue(result.flags().stream().anyMatch(flag -> flag.rule().equals("A2")));
    }

    @Test
    void reconcile_keysWithTheirAuthor_twoSnapshotsAVetoKeptApart()
    {
        FormatResult result = TermReconciler.standard().reconcile(TermFormat.MODEL_ID, split("foo-2512"));

        assertEquals(List.of("lab/foo-2512", "mistral/foo-2512"), result.anchors().stream().map(anchor -> anchor.key).toList());
    }

    @Test
    void reconcile_leavesTheFormatsNoPipelineCovers()
    {
        FormatResult result = TermReconciler.standard().reconcile(TermFormat.CLOUD_INSTANCE_ID, List.of());

        assertTrue(result.anchors().isEmpty());
    }

    /* each link as the review tool writes it: term, anchor (and variant anchor), kind, relation, rule */
    private static List<String> links(FormatResult result)
    {
        List<String> lines = new ArrayList<>();
        for (Anchor anchor : result.anchors())
        {
            for (Link link : anchor.members)
                lines.add(line(link, anchor.key, null));
            for (Anchor child : anchor.children)
                for (Link link : child.members)
                    lines.add(line(link, anchor.key + " > " + child.key, child.relation));
        }
        Collections.sort(lines);
        return lines;
    }

    private static String line(Link link, String anchor, VariantRelation relation)
    {
        String kind = link.same() ? "same" : "variant";
        String shown = link.relation() != null ? link.relation().key() : relation == null ? "" : relation.key();
        return String.join("\t", link.term(), anchor, kind, shown, link.rule());
    }

    /* one model name, open in two vocabularies and closed in two others: the open-weights veto keeps two groups apart */
    private static List<TermEntry> split(String name)
    {
        return List.of(
            model("ecologits:" + name, true),
            model("hf:lab/" + name, true),
            model("modelsdev:mistral/" + name, false),
            model("openmodels:" + name, false)
        );
    }

    private static TermEntry model(String term, boolean openWeights)
    {
        return new TermEntry(TermFormat.MODEL_ID.read(term), null, Map.of("open-weights", MetadataValue.flag(openWeights)));
    }

    private static List<TermEntry> fixture(TermFormat format) throws IOException
    {
        try (InputStream stream = TermReconcilerTest.class.getResourceAsStream("/term-reconciliation/catalog.json"))
        {
            List<TermEntry> entries = new ArrayList<>();
            for (JsonNode entry : MAPPER.readTree(stream).get(format.format()))
            {
                Map<String, MetadataValue> metadata = MAPPER.convertValue(entry.get("metadata"), new TypeReference<>() {});
                entries.add(new TermEntry(format.read(entry.get("term").asText()), entry.get("name").isNull() ? null : entry.get("name").asText(), metadata));
            }
            return entries;
        }
    }

    /* the review tool checks its rules against the same files, and writes them: node cli.mjs golden [--write] */
    private static List<String> expected(String format) throws IOException
    {
        try (InputStream stream = TermReconcilerTest.class.getResourceAsStream("/term-reconciliation/expected-" + format + ".tsv"))
        {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().sorted().toList();
        }
    }
}
