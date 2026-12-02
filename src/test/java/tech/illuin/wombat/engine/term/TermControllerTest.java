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

/** Tests list no terms from the modules' APIs: what is served is what the catalog holds, possibly nothing. */
@QuarkusTest
@TestProfile(AuthenticationEnabledTest.AuthenticationEnabledProfile.class)
class TermControllerTest
{
    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void search_servesTheTermsOfAFormat()
    {
        given().queryParam("format", "cloud-instance-id").queryParam("q", "m5")
            .when().get("/api/terms")
            .then()
            .statusCode(200)
            .body("payload.vocabulary", everyItem(equalTo("boavizta")));
    }

    @Test
    @TestSecurity(user = "user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "user@example.com"))
    void search_rejectsAFormatThatIsNotATermsOne_andALimitOutOfBounds()
    {
        given().queryParam("format", "secret-key").when().get("/api/terms").then().statusCode(400);
        given().when().get("/api/terms").then().statusCode(400);
        given().queryParam("format", "model-id").queryParam("limit", 0).when().get("/api/terms").then().statusCode(400);
        given().queryParam("format", "model-id").queryParam("limit", 201).when().get("/api/terms").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "someone", roles = "unrelated", augmentors = PermissionAugmentor.class)
    @OidcSecurity(claims = @Claim(key = "email", value = "someone@example.com"))
    void search_requiresModuleReadPermission()
    {
        given().queryParam("format", "model-id").when().get("/api/terms").then().statusCode(403);
    }
}
