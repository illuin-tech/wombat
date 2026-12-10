package tech.illuin.wombat.engine.term;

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
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;

/** Tests list no terms from the modules' APIs: what is served is what the catalog holds, possibly nothing. */
@QuarkusTest
@TestProfile(AuthenticationEnabledTest.AuthenticationEnabledProfile.class)
class TermControllerTest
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
    void search_servesAPageOfTheTermsOfAFormat()
    {
        given().queryParam("format", "cloud-instance-id").queryParam("vocabulary", "boavizta").queryParam("q", "m5").queryParam("limit", 5)
            .when().get("/api/terms")
            .then()
            .statusCode(200)
            .body("payload.total", notNullValue())
            .body("payload.entries.size()", lessThanOrEqualTo(5))
            .body("payload.entries.vocabulary", everyItem(equalTo("boavizta")))
            .body("payload.entries.format", everyItem(equalTo("cloud-instance-id")));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void search_servesEveryFormat_whenGivenNone()
    {
        given().queryParam("q", "claude").when().get("/api/terms").then().statusCode(200).body("payload.total", notNullValue());
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void search_rejectsAFormatThatIsNotATermsOne_aBadVocabulary_andAPageOutOfBounds()
    {
        given().queryParam("format", "secret-key").when().get("/api/terms").then().statusCode(400);
        given().queryParam("vocabulary", "Not a vocabulary").when().get("/api/terms").then().statusCode(400);
        given().queryParam("offset", -1).when().get("/api/terms").then().statusCode(400);
        given().queryParam("limit", 0).when().get("/api/terms").then().statusCode(400);
        given().queryParam("limit", 201).when().get("/api/terms").then().statusCode(400);
        given().queryParam("sort", "listed-at").when().get("/api/terms").then().statusCode(400);
        given().queryParam("sort", "metadata.Input Price").when().get("/api/terms").then().statusCode(400);
        given().queryParam("sort", "metadata.input-price'--").when().get("/api/terms").then().statusCode(400);
        given().queryParam("order", "up").when().get("/api/terms").then().statusCode(400);
        given().queryParam("has", "input-price'--").when().get("/api/terms").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void search_sortsByAMetadataKey_eitherWay_keepingTheTermsGivingAKey()
    {
        given().queryParam("format", "model-id").queryParam("sort", "metadata.input-price").queryParam("order", "desc").queryParam("has", "input-price")
            .when().get("/api/terms")
            .then()
            .statusCode(200)
            .body("payload.total", notNullValue());
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void entry_isNotFound_whenNoModuleListsTheTerm_andRejectsAMissingFormatOrTerm()
    {
        given().queryParam("format", "model-id").queryParam("term", "nowhere:no-such-model").when().get("/api/terms/entry").then().statusCode(404);
        given().queryParam("term", "ecologits:gpt-4o").when().get("/api/terms/entry").then().statusCode(400);
        given().queryParam("format", "secret-key").queryParam("term", "ecologits:gpt-4o").when().get("/api/terms/entry").then().statusCode(400);
        given().queryParam("format", "model-id").when().get("/api/terms/entry").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void vocabularies_serveTheVocabularyOfEachModuleDeclaringOne()
    {
        given().when().get("/api/terms/vocabularies")
            .then()
            .statusCode(200)
            .body("payload.vocabulary", hasItems("ecologits", "boavizta", "anthropic"))
            .body("payload.find { it.vocabulary == 'boavizta' }.module", equalTo("tech.illuin.wombat-module.boavizta"));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void glossary_servesTheKeysItDefines_byFormat_withTheirDescriptionsAndChoices()
    {
        given().when().get("/api/terms/glossary")
            .then()
            .statusCode(200)
            .body("payload.format", everyItem(equalTo("model-id")))
            .body("payload.key", hasItems("input-price", "output-price", "context-length"))
            .body("payload.find { it.key == 'input-price' }.description", notNullValue())
            .body("payload.find { it.key == 'architecture' }.choices.key", hasItems("dense", "moe"));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void neighbours_serveTheTerm_itsHead_andWhatNamesTheSameThing_filtered()
    {
        this.listAndReconcile();

        given().queryParam("format", "model-id").queryParam("term", "modelsdev:alibaba/qwen3-32b")
            .when().get("/api/terms/neighbours")
            .then()
            .statusCode(200)
            .body("payload.head", equalTo("wombat:qwen3-32b"))
            .body("payload.term.head", equalTo("wombat:qwen3-32b"))
            .body("payload.neighbours[0].match", equalTo("EXACT"))
            .body("payload.neighbours.entry.term", hasItems("modelsdev:alibaba/qwen3-32b", "wombat:qwen3-32b", "hf:Qwen/Qwen3-32B"));
        given().queryParam("format", "model-id").queryParam("term", "modelsdev:alibaba/qwen3-32b").queryParam("vocabulary", "hf")
            .when().get("/api/terms/neighbours")
            .then()
            .statusCode(200)
            .body("payload.neighbours.entry.term", equalTo(List.of("hf:Qwen/Qwen3-32B")))
            .body("payload.neighbours[0].match", equalTo("TRANSLATED"));
        given().queryParam("format", "model-id").queryParam("term", "modelsdev:alibaba/qwen3-32b").queryParam("kind", "variant")
            .when().get("/api/terms/neighbours")
            .then()
            .statusCode(200)
            .body("payload.neighbours.size()", equalTo(0));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void neighbours_areNotFound_forATermNothingMatches_andRejectAnUnknownKind()
    {
        given().queryParam("format", "model-id").queryParam("term", "nowhere:no-such-model").when().get("/api/terms/neighbours").then().statusCode(404);
        given().queryParam("format", "model-id").queryParam("term", "hf:Qwen/Qwen3-32B").queryParam("kind", "cousin").when().get("/api/terms/neighbours").then().statusCode(400);
        given().queryParam("format", "model-id").when().get("/api/terms/neighbours").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void entryAndSearch_tellEachTermsHead_andSearchKeepsTheLinkedOrUnlinkedOnes()
    {
        this.listAndReconcile();

        given().queryParam("format", "model-id").queryParam("term", "hf:Qwen/Qwen3-32B").when().get("/api/terms/entry").then().statusCode(200).body("payload.head", equalTo("wombat:qwen3-32b"));
        given().queryParam("format", "model-id").queryParam("vocabulary", "hf").queryParam("linked", true)
            .when().get("/api/terms")
            .then()
            .statusCode(200)
            .body("payload.entries.term", equalTo(List.of("hf:Qwen/Qwen3-32B")))
            .body("payload.entries[0].head", equalTo("wombat:qwen3-32b"));
        given().queryParam("format", "model-id").queryParam("vocabulary", "hf").queryParam("linked", false)
            .when().get("/api/terms")
            .then()
            .statusCode(200)
            .body("payload.entries.term", equalTo(List.of("hf:Qwen/Qwen3-8B")));
        given().when().get("/api/terms/vocabularies").then().statusCode(200).body("payload.find { it.vocabulary == 'wombat' }.total", equalTo(1));
    }

    @Test
    @TestSecurity(user = "someone", roles = "unrelated", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "someone@example.com"))
    void everyEndpoint_requiresTermReadPermission()
    {
        given().queryParam("format", "model-id").when().get("/api/terms").then().statusCode(403);
        given().queryParam("format", "model-id").queryParam("term", "ecologits:gpt-4o").when().get("/api/terms/entry").then().statusCode(403);
        given().when().get("/api/terms/vocabularies").then().statusCode(403);
        given().when().get("/api/terms/glossary").then().statusCode(403);
        given().queryParam("format", "model-id").queryParam("term", "hf:Qwen/Qwen3-32B").when().get("/api/terms/neighbours").then().statusCode(403);
    }

    /* Qwen3 32B listed by two vocabularies, so an anchor; Qwen3 8B by one */
    private void listAndReconcile()
    {
        Instant now = Instant.now();
        this.terms.saveListing(Vocabulary.of("hf"), "hf", List.of(TermEntry.of(ModelId.of("hf:Qwen/Qwen3-32B")), TermEntry.of(ModelId.of("hf:Qwen/Qwen3-8B"))), now, Duration.ofDays(3));
        this.terms.saveListing(Vocabulary.of("modelsdev"), "modelsdev", List.of(TermEntry.of(ModelId.of("modelsdev:alibaba/qwen3-32b"))), now, Duration.ofDays(3));
        this.reconciliation.run();
    }
}
