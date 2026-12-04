package tech.illuin.wombat.engine.term;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.security.PermissionAugmentor;
import tech.illuin.wombat.ui.AuthenticationEnabledTest;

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
    @TestSecurity(user = "someone", roles = "unrelated", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "someone@example.com"))
    void everyEndpoint_requiresTermReadPermission()
    {
        given().queryParam("format", "model-id").when().get("/api/terms").then().statusCode(403);
        given().queryParam("format", "model-id").queryParam("term", "ecologits:gpt-4o").when().get("/api/terms/entry").then().statusCode(403);
        given().when().get("/api/terms/vocabularies").then().statusCode(403);
        given().when().get("/api/terms/glossary").then().statusCode(403);
    }
}
