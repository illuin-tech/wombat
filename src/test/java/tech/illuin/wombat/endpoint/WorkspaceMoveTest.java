package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Role;
import tech.illuin.wombat.security.WorkspaceRole;
import tech.illuin.wombat.security.user.RoleGrantService;
import tech.illuin.wombat.security.user.UserService;
import tech.illuin.wombat.security.user.WorkspaceGrantEntity;
import tech.illuin.wombat.security.user.WorkspaceGrantRepository;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Moving environments and simulations between workspaces, one by one or all at once, and merging workspaces.
 */
@QuarkusTest
class WorkspaceMoveTest
{
    private static final String FROM = "move-from";
    private static final String TO = "move-to";
    private static final String ENVIRONMENT = "move-env";
    private static final String PROVISIONED = "move-provisioned";
    private static final String SIMULATION = "move-sim";

    @Inject WorkspaceRepository workspaces;
    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetConfigHistoryRepository history;
    @Inject SimulationRepository simulations;
    @Inject SimulationAssetRepository simulationAssets;
    @Inject WorkspaceGrantRepository grants;
    @Inject UserService users;
    @Inject RoleGrantService roleGrants;

    @BeforeEach
    void setUp()
    {
        this.clean();
        for (String workspace : List.of(FROM, TO))
            given().contentType(ContentType.JSON).body(Map.of("id", workspace, "name", workspace)).when().post("/api/workspaces").then().statusCode(201);
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("id", ENVIRONMENT, "name", "Moved"))
            .when().post("/api/environments")
            .then()
            .statusCode(201);
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("id", SIMULATION, "name", "Moved"))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(201);
    }

    @AfterEach
    void clean()
    {
        SimulationSandboxControllerTest.clean(this.simulations, this.simulationAssets, List.of(SIMULATION));
        ContextControllerCleanup.clean(this.environments, this.assets, this.history, List.of(ENVIRONMENT, PROVISIONED), List.of());
        QuarkusTransaction.requiringNew().run(() -> {
            this.grants.deleteByWorkspace(FROM);
            this.grants.deleteByWorkspace(TO);
        });
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(FROM, TO));
    }

    @Test
    void anEnvironment_movesWithItsId()
    {
        this.moveEnvironments(FROM, TO, ENVIRONMENT).then().statusCode(200).body("payload.environments", contains(ENVIRONMENT));

        given().queryParam("workspace", FROM).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(404);
        given().queryParam("workspace", TO).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200).body("payload.workspaceId", is(TO));

        this.moveEnvironments(TO, null, ENVIRONMENT).then().statusCode(200);
        given().when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200).body("payload.workspaceId", is((String) null));
    }

    @Test
    void anEnvironmentMove_isAllOrNothing()
    {
        this.moveEnvironments(FROM, TO, ENVIRONMENT, "missing").then().statusCode(404);
        this.moveEnvironments(FROM, FROM, ENVIRONMENT).then().statusCode(400);
        this.moveEnvironments(FROM, "no-such-ws", ENVIRONMENT).then().statusCode(404);
        this.moveEnvironments(null, TO, "test").then().statusCode(409);

        given().queryParam("workspace", FROM).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);
        given().when().get("/api/environments/test").then().statusCode(200);
    }

    @Test
    void aSimulation_movesWithItsId()
    {
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("to", TO, "ids", List.of(SIMULATION)))
            .when().post("/api/simulation/sandbox/move")
            .then()
            .statusCode(200)
            .body("payload.simulations", contains(SIMULATION));

        given().queryParam("workspace", TO).when().get("/api/simulation/sandbox/" + SIMULATION).then().statusCode(200).body("payload.workspaceId", is(TO));
    }

    @Test
    void everything_movesToAnotherWorkspace_whichKeepsTheEmptiedOne()
    {
        given().contentType(ContentType.JSON).body(Map.of("to", TO)).when().post("/api/workspaces/" + FROM + "/move")
            .then()
            .statusCode(200)
            .body("payload.environments", contains(ENVIRONMENT))
            .body("payload.simulations", contains(SIMULATION));

        given().when().get("/api/workspaces/" + FROM).then().statusCode(200).body("payload.environmentCount", is(0)).body("payload.simulationCount", is(0));
        given().when().get("/api/workspaces/" + TO).then().statusCode(200).body("payload.environmentCount", is(1)).body("payload.simulationCount", is(1));
    }

    @Test
    void everything_staysWhenAProvisionedEnvironmentCannotMove()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            EnvironmentEntity provisioned = new EnvironmentEntity();
            provisioned.id = PROVISIONED;
            provisioned.name = PROVISIONED;
            provisioned.provisioned = true;
            provisioned.workspaceId = FROM;
            this.environments.persist(provisioned);
        });

        given().contentType(ContentType.JSON).body(Map.of("to", TO)).when().post("/api/workspaces/" + FROM + "/move").then().statusCode(409);
        given().contentType(ContentType.JSON).body(Map.of("to", TO)).when().post("/api/workspaces/" + FROM + "/merge").then().statusCode(409);
        given().when().get("/api/workspaces/" + FROM).then().statusCode(200).body("payload.environmentCount", is(2));
    }

    @Test
    void aMerge_carriesTheMembers_keepingTheHigherRole_thenDeletesTheWorkspace()
    {
        String onlyInFrom = this.member(FROM, WorkspaceRole.USER);
        String inBoth = this.member(FROM, WorkspaceRole.ADMIN);
        this.grant(TO, inBoth, WorkspaceRole.USER);

        given().contentType(ContentType.JSON).body(Map.of("to", TO)).when().post("/api/workspaces/" + FROM + "/merge")
            .then()
            .statusCode(200)
            .body("payload.environments", contains(ENVIRONMENT));

        given().when().get("/api/workspaces/" + FROM).then().statusCode(404);
        Map<String, String> roles = QuarkusTransaction.requiringNew().call(() -> {
            Map<String, String> byUser = new HashMap<>();
            for (WorkspaceGrantEntity grant : this.grants.findByWorkspace(TO))
                byUser.put(grant.userId, grant.role);
            return byUser;
        });
        assertEquals(Map.of(onlyInFrom, "user", inBoth, "admin"), roles);
        assertTrue(QuarkusTransaction.requiringNew().call(() -> this.grants.findByWorkspace(FROM).isEmpty()));
    }

    @Test
    void aMergeIntoTheDefaultWorkspace_dropsTheMembers()
    {
        this.member(FROM, WorkspaceRole.ADMIN);
        Map<String, Object> body = new HashMap<>();
        body.put("to", null);

        given().contentType(ContentType.JSON).body(body).when().post("/api/workspaces/" + FROM + "/merge").then().statusCode(200);

        given().when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);
        assertTrue(QuarkusTransaction.requiringNew().call(() -> this.grants.findByWorkspace(FROM).isEmpty()));
        given().when().get("/api/workspaces").then().statusCode(200).body("payload.findAll { it.id == '" + FROM + "' }", empty());
    }

    private io.restassured.response.Response moveEnvironments(String from, String to, String... ids)
    {
        Map<String, Object> body = new HashMap<>();
        body.put("to", to);
        body.put("ids", List.of(ids));
        return (from == null ? given() : given().queryParam("workspace", from)).contentType(ContentType.JSON).body(body).when().post("/api/environments/move");
    }

    private String member(String workspace, WorkspaceRole role)
    {
        String userId = this.users.record(new Caller("", UUID.randomUUID().toString(), "member", null, EnumSet.noneOf(Role.class), Set.of())).id;
        this.grant(workspace, userId, role);
        return userId;
    }

    private void grant(String workspace, String userId, WorkspaceRole role)
    {
        this.roleGrants.grantWorkspace(new Caller("https://idp", UUID.randomUUID().toString(), "admin", null, EnumSet.of(Role.ADMIN), Role.ADMIN.permissions()), workspace, userId, role.value());
    }
}
