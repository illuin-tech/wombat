package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.security.PermissionAugmentor;
import tech.illuin.wombat.ui.AuthenticationEnabledTest;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNull;

@QuarkusTest
@TestProfile(AuthenticationEnabledTest.AuthenticationEnabledProfile.class)
class WorkspaceControllerTest
{
    private static final String WORKSPACE = "ws-controller";
    private static final String ENVIRONMENT = "ws-controller-env";

    @Inject WorkspaceRepository workspaces;
    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetProfileHistoryRepository profileHistory;
    @Inject AssetConfigurationHistoryRepository configurationHistory;

    @AfterEach
    void clean()
    {
        ContextControllerCleanup.clean(this.environments, this.assets, this.profileHistory, this.configurationHistory, List.of(ENVIRONMENT), List.of());
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void create_get_update_delete()
    {
        this.create(WORKSPACE)
            .then()
            .statusCode(201)
            .body("payload.id", is(WORKSPACE))
            .body("payload.name", is("Workspace controller"))
            .body("payload.icon", is("🦘"))
            .body("payload.environmentCount", is(0))
            .body("payload.simulationCount", is(0))
            .body("payload.createdAt", notNullValue());

        given().queryParam("q", "SPACE CONTROL")
            .when().get("/api/workspaces")
            .then()
            .statusCode(200)
            .body("payload.id", contains(WORKSPACE))
            .body("status.metadata.total", is(1));

        given().contentType(ContentType.JSON).body(Map.of("name", "Renamed", "description", "Described"))
            .when().put("/api/workspaces/" + WORKSPACE)
            .then()
            .statusCode(200)
            .body("payload.name", is("Renamed"))
            .body("payload.description", is("Described"))
            .body("payload.icon", nullValue());

        given().when().delete("/api/workspaces/" + WORKSPACE).then().statusCode(204);
        given().when().get("/api/workspaces/" + WORKSPACE).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void create_refusesATakenOrInvalidId()
    {
        this.create(WORKSPACE).then().statusCode(201);
        this.create(WORKSPACE).then().statusCode(409);
        this.create("Not a slug").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void update_takesOneEmojiOrTwoCapitalLettersOrDigits()
    {
        this.create(WORKSPACE).then().statusCode(201);
        for (String icon : List.of("W2", "🇫🇷", "🐻‍❄️", ""))
            this.updateIcon(icon).then().statusCode(200).body("payload.icon", is(icon));
        for (String icon : List.of("ab", "ABC", "A!", "🦘🦘", "🦘A", "Hello"))
            this.updateIcon(icon).then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void delete_refusesAWorkspaceHoldingEnvironments_andReleasesItsDeletedOnes()
    {
        this.create(WORKSPACE).then().statusCode(201);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", ENVIRONMENT, "name", "In a workspace"))
            .when().post("/api/environments")
            .then()
            .statusCode(201)
            .body("payload.workspaceId", is(WORKSPACE));
        given().when().get("/api/workspaces/" + WORKSPACE).then().statusCode(200).body("payload.environmentCount", is(1));

        given().when().delete("/api/workspaces/" + WORKSPACE).then().statusCode(409);

        given().queryParam("workspace", WORKSPACE).when().delete("/api/environments/" + ENVIRONMENT).then().statusCode(204);
        given().when().delete("/api/workspaces/" + WORKSPACE).then().statusCode(204);
        assertNull(QuarkusTransaction.requiringNew().call(() -> this.environments.findById(ENVIRONMENT).workspaceId));
    }

    @Test
    @TestSecurity(user = "boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void creatingInAnUnknownWorkspace_isNotFound()
    {
        given().queryParam("workspace", "no-such-workspace").contentType(ContentType.JSON).body(Map.of("id", ENVIRONMENT, "name", "Lost"))
            .when().post("/api/environments")
            .then()
            .statusCode(404);
    }

    @Test
    @TestSecurity(user = "reader", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    void usersRead_butCannotManage()
    {
        given().when().get("/api/workspaces").then().statusCode(200);
        this.create(WORKSPACE).then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("name", "Renamed"))
            .when().put("/api/workspaces/" + WORKSPACE)
            .then()
            .statusCode(403);
        given().when().delete("/api/workspaces/" + WORKSPACE).then().statusCode(403);
    }

    private io.restassured.response.Response create(String id)
    {
        return given().contentType(ContentType.JSON)
            .body(Map.of("id", id, "name", "Workspace controller", "icon", "🦘"))
            .when().post("/api/workspaces");
    }

    private io.restassured.response.Response updateIcon(String icon)
    {
        return given().contentType(ContentType.JSON)
            .body(Map.of("name", "Workspace controller", "icon", icon))
            .when().put("/api/workspaces/" + WORKSPACE);
    }
}
