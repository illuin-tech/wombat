package tech.illuin.wombat.engine.term.report;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciliation;
import tech.illuin.wombat.security.PermissionAugmentor;
import tech.illuin.wombat.ui.AuthenticationEnabledTest;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;

@QuarkusTest
@TestProfile(AuthenticationEnabledTest.AuthenticationEnabledProfile.class)
class TermReconciliationControllerTest
{
    @Inject
    TermRepository terms;

    @Inject
    TermReconciliation reconciliation;

    @Inject
    EntityManager entityManager;

    @AfterEach
    void emptyTheTerms()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            for (String table : List.of("terms", "term_links", "term_vocabularies", "term_reconciliations", "term_reconciliation_rules", "term_reconciliation_targets", "term_reconciliation_flags"))
                this.entityManager.createNativeQuery("DELETE FROM " + table).executeUpdate();
            this.entityManager.createNativeQuery("UPDATE term_reconciliation_lock SET owner = NULL, locked_until = NULL").executeUpdate();
        });
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void latest_servesThePipelineOfEachFormat_withWhatEachRuleAppliedTo_andTheFigures()
    {
        given().when().get("/api/terms/reconciliation").then().statusCode(404);
        this.listAndReconcile();

        given().when().get("/api/terms/reconciliation")
            .then()
            .statusCode(200)
            .body("payload.run.finishedAt", notNullValue())
            .body("payload.run.added", equalTo(2))
            .body("payload.run.kpis.find { it.format == 'model-id' }.anchors", equalTo(1))
            .body("payload.run.kpis.find { it.format == 'model-id' }.unlinked", equalTo(1))
            .body("payload.pipelines.format", hasItems("model-id", "model-provider-id"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages.stage", contains("SORT", "GUARD", "GROUP", "ANCHOR", "LINK", "CHECK"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages.find { it.stage == 'ANCHOR' }.rules.id", contains("A1"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages.find { it.stage == 'LINK' }.rules.id", hasItem("A2"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages[0].label", equalTo("Sort"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages[0].rules[0].id", equalTo("S1"))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages.rules.flatten().find { it.id == 'L4' }.applied", equalTo(2))
            .body("payload.pipelines.find { it.format == 'model-id' }.stages.rules.flatten().find { it.id == 'V2' }.settings.words", hasItems("instruct", "it"));
    }

    /* a second repo of Qwen3 32B on Hugging Face: one anchor holding two same terms of a vocabulary, flagged (C1) */
    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void flags_servesTheirCategories_andAPageOfOne()
    {
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags").then().statusCode(404);
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags/categories").then().statusCode(404);
        Instant now = Instant.now();
        this.terms.saveListing(Vocabulary.of("hf"), "hf", List.of(TermEntry.of(ModelId.of("hf:Qwen/Qwen3-32B")), TermEntry.of(ModelId.of("hf:unsloth/Qwen3-32B"))), now, Duration.ofDays(3));
        this.terms.saveListing(Vocabulary.of("modelsdev"), "modelsdev", List.of(TermEntry.of(ModelId.of("modelsdev:alibaba/qwen3-32b"))), now, Duration.ofDays(3));
        this.reconciliation.run();

        given().queryParam("format", "model-id").queryParam("limit", 1).when().get("/api/terms/reconciliation/flags")
            .then()
            .statusCode(200)
            .body("payload.total", equalTo(1))
            .body("payload.flags[0].rule", equalTo("C1"))
            .body("payload.flags[0].terms", hasItems("hf:Qwen/Qwen3-32B", "hf:unsloth/Qwen3-32B"));
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags/categories")
            .then()
            .statusCode(200)
            .body("payload.category", contains("Several same in one vocabulary"))
            .body("payload[0].severity", equalTo("INFO"))
            .body("payload[0].count", equalTo(1));
        given().queryParam("format", "model-id").queryParam("category", "Veto").when().get("/api/terms/reconciliation/flags")
            .then()
            .statusCode(200)
            .body("payload.total", equalTo(0));
        given().queryParam("format", "model-id").queryParam("limit", 0).when().get("/api/terms/reconciliation/flags").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void rule_servesAPageOfWhatItAppliedTo()
    {
        this.listAndReconcile();

        given().queryParam("limit", 1).when().get("/api/terms/reconciliation/rules/model-id/L4")
            .then()
            .statusCode(200)
            .body("payload.rule.name", notNullValue())
            .body("payload.total", equalTo(2))
            .body("payload.targets.size()", equalTo(1));
        given().when().get("/api/terms/reconciliation/rules/model-id/Z9").then().statusCode(404);
        given().when().get("/api/terms/reconciliation/rules/not-a-format/L4").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void coverage_countsHowEachVocabularysTermsResolve_andListsThem()
    {
        this.listAndReconcile();

        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/coverage")
            .then()
            .statusCode(200)
            .body("payload.vocabulary", equalTo(List.of("hf", "modelsdev")))
            .body("payload[0].terms", equalTo(2))
            .body("payload[0].same", equalTo(1))
            .body("payload[0].unlinked", equalTo(1));
        given().queryParam("format", "model-id").queryParam("vocabulary", "hf").queryParam("category", "same")
            .when().get("/api/terms/reconciliation/coverage/terms")
            .then()
            .statusCode(200)
            .body("payload.total", equalTo(1))
            .body("payload.terms[0].term", equalTo("hf:Qwen/Qwen3-32B"))
            .body("payload.terms[0].head", equalTo("wombat:qwen3-32b"));
        given().queryParam("format", "model-id").queryParam("vocabulary", "hf").queryParam("category", "nearly")
            .when().get("/api/terms/reconciliation/coverage/terms").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void flags_sayWhichRuleLeftATermUnlinked()
    {
        this.listAndReconcile();

        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags/categories")
            .then()
            .statusCode(200)
            .body("payload.find { it.category == 'Too few vocabularies' }.count", equalTo(1));
        given().queryParam("format", "model-id").queryParam("category", "Too few vocabularies")
            .when().get("/api/terms/reconciliation/flags")
            .then()
            .statusCode(200)
            .body("payload.total", equalTo(1))
            .body("payload.flags[0].rule", equalTo("A1"))
            .body("payload.flags[0].terms", contains("hf:Qwen/Qwen3-8B"));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void graph_servesTheAnchorOfATerm_withItsTermsAndLinks()
    {
        this.listAndReconcile();

        given().queryParam("format", "model-id").queryParam("term", "hf:Qwen/Qwen3-32B").when().get("/api/terms/reconciliation/graph")
            .then()
            .statusCode(200)
            .body("payload.root", equalTo("wombat:qwen3-32b"))
            .body("payload.nodes.term", hasItems("wombat:qwen3-32b", "hf:Qwen/Qwen3-32B", "modelsdev:alibaba/qwen3-32b"))
            .body("payload.nodes.find { it.term == 'wombat:qwen3-32b' }.anchor", equalTo(true))
            .body("payload.edges.size()", equalTo(2))
            .body("payload.edges.kind", hasItem("same"))
            .body("payload.edges[0].placedBy.rule", hasItem("L4"));
        given().queryParam("format", "model-id").queryParam("term", "hf:Qwen/Qwen3-8B").when().get("/api/terms/reconciliation/graph").then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void history_servesTheRuns_latestFirst()
    {
        this.listAndReconcile();
        this.reconciliation.run();

        given().queryParam("limit", 1).when().get("/api/terms/reconciliation/history")
            .then()
            .statusCode(200)
            .body("payload.total", equalTo(2))
            .body("payload.runs.size()", equalTo(1))
            .body("payload.runs[0].added", equalTo(0))
            .body("payload.runs[0].kpis.find { it.format == 'model-id' }.terms", equalTo(3));
    }

    @Test
    @TestSecurity(user = "someone", roles = "unrelated", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "someone@example.com"))
    void everyEndpoint_requiresTermReadPermission()
    {
        given().when().get("/api/terms/reconciliation").then().statusCode(403);
        given().when().get("/api/terms/reconciliation/rules/model-id/L4").then().statusCode(403);
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags").then().statusCode(403);
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/coverage").then().statusCode(403);
        given().queryParam("format", "model-id").queryParam("vocabulary", "hf").queryParam("category", "same").when().get("/api/terms/reconciliation/coverage/terms").then().statusCode(403);
        given().queryParam("format", "model-id").when().get("/api/terms/reconciliation/flags/categories").then().statusCode(403);
        given().queryParam("format", "model-id").queryParam("term", "qwen3-32b").when().get("/api/terms/reconciliation/graph").then().statusCode(403);
        given().when().get("/api/terms/reconciliation/history").then().statusCode(403);
    }

    /* Qwen3 32B listed by two vocabularies, so an anchor; Qwen3 8B by one, so unlinked */
    private void listAndReconcile()
    {
        Instant now = Instant.now();
        this.terms.saveListing(Vocabulary.of("hf"), "hf", List.of(TermEntry.of(ModelId.of("hf:Qwen/Qwen3-32B")), TermEntry.of(ModelId.of("hf:Qwen/Qwen3-8B"))), now, Duration.ofDays(3));
        this.terms.saveListing(Vocabulary.of("modelsdev"), "modelsdev", List.of(TermEntry.of(ModelId.of("modelsdev:alibaba/qwen3-32b"))), now, Duration.ofDays(3));
        this.reconciliation.run();
    }
}
