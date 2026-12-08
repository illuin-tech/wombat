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
    void reconcile_tracesEveryRule_inOrder_andListsWhatStaysUnlinked() throws IOException
    {
        FormatResult result = TermReconciler.standard().reconcile(TermFormat.MODEL_ID, fixture(TermFormat.MODEL_ID));

        assertEquals(ReconciliationPipelines.standard().of(TermFormat.MODEL_ID).orElseThrow().rules().stream().map(rule -> rule.info().id()).toList(), result.traces().stream().map(trace -> trace.info().id()).toList());
        assertTrue(result.traces().stream().filter(trace -> trace.info().id().equals("R2b")).findFirst().orElseThrow().targets().containsKey("ecologits:gpt-35-turbo"));
        assertTrue(result.unlinked().get("single-vocabulary group").stream().anyMatch(unlinked -> unlinked.term().equals("hf:google/gemma-4-31B")));
        assertTrue(result.flags().stream().anyMatch(flag -> flag.rule().equals("V2") && flag.terms().equals(List.of("hf:google/gemma-4-31B", "hf:google/gemma-4-31B-it"))));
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
