package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.WorkspaceService;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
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
    /* Copies from ENVIRONMENT, and from OTHER when a test adds it */
    private static final String LINKED = "move-linked-sim";
    private static final String OTHER = "move-other-env";
    private static final String OTHER_ASSET = "move-other-llm";

    @Inject WorkspaceRepository workspaces;
    @Inject EnvironmentRepository environments;
    @Inject AssetRepository assets;
    @Inject AssetProfileHistoryRepository profileHistory;
    @Inject AssetConfigurationHistoryRepository configurationHistory;
    @Inject SimulationRepository simulations;
    @Inject SimulationAssetRepository simulationAssets;
    @Inject WorkspaceGrantRepository grants;
    @Inject UserService users;
    @Inject RoleGrantService roleGrants;
    @Inject WorkspaceService workspaceService;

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
        SimulationSandboxControllerTest.clean(this.simulations, this.simulationAssets, List.of(SIMULATION, LINKED));
        ContextControllerCleanup.clean(this.environments, this.assets, this.profileHistory, this.configurationHistory, List.of(ENVIRONMENT, PROVISIONED, OTHER), List.of(OTHER_ASSET));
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
        this.move(FROM, TO, List.of(), List.of(SIMULATION))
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

    @Test
    void aLinkedSimulation_andItsEnvironment_moveOnlyTogether()
    {
        this.linkedSimulation();

        this.moveEnvironments(FROM, TO, ENVIRONMENT)
            .then()
            .statusCode(409)
            .body("status.message", is("Can't move this alone. " + LINKED + " copies from " + ENVIRONMENT + "."
                + " A simulation must stay in the same workspace as the environments it copies from. Move them together instead."))
            .body("status.metadata.joint.environments", contains(ENVIRONMENT))
            .body("status.metadata.joint.simulations", contains(LINKED));
        this.move(FROM, TO, List.of(), List.of(LINKED))
            .then()
            .statusCode(409)
            .body("status.metadata.joint.environments", contains(ENVIRONMENT))
            .body("status.metadata.joint.simulations", contains(LINKED));
        given().queryParam("workspace", FROM).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);

        this.move(FROM, TO, List.of(ENVIRONMENT), List.of(LINKED)).then().statusCode(200);
        given().queryParam("workspace", TO).when().get("/api/simulation/sandbox/" + LINKED).then().statusCode(200);
    }

    /* The joint move would split the simulation from OTHER: it is left to the user */
    @Test
    void noJointMove_isOffered_whenItWouldStillSplitALink()
    {
        this.linkedSimulation();
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("id", OTHER, "name", "Other")).when().post("/api/environments").then().statusCode(201);
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(AssetControllerTest.createBody(OTHER_ASSET, OTHER, AssetControllerTest.properties()))
            .when().post("/api/assets")
            .then()
            .statusCode(201);
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("sourceAssetId", OTHER_ASSET))
            .when().post("/api/simulation/sandbox/" + LINKED + "/assets")
            .then()
            .statusCode(201);

        this.moveEnvironments(FROM, TO, ENVIRONMENT)
            .then()
            .statusCode(409)
            .body("status.message", is("Can't move this. " + LINKED + " copies from " + ENVIRONMENT + ". Moving them together won't work either: "
                + LINKED + " also copies from " + OTHER + ". A simulation must stay in the same workspace as the environments it copies from."
                + " Remove those copies first, or move the whole workspace."))
            .body("status.metadata.joint", nullValue());

        given().contentType(ContentType.JSON).body(Map.of("to", TO)).when().post("/api/workspaces/" + FROM + "/move").then().statusCode(200);
    }

    @Test
    void aSimulation_copiesOnlyFromItsWorkspace()
    {
        given().queryParam("workspace", TO).contentType(ContentType.JSON).body(Map.of("id", LINKED, "name", "Linked", "sourceEnvironmentId", ENVIRONMENT))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(409)
            .body("status.message", containsString("in another workspace"));
        given().queryParam("workspace", TO).when().get("/api/simulation/sandbox/" + LINKED).then().statusCode(404);
    }

    /* A declaration moving an environment: the simulations left behind keep their copies, unlinked */
    @Test
    void anEnvironmentMovedByItsDeclaration_unlinksTheSimulationsLeftBehind()
    {
        this.linkedSimulation();

        QuarkusTransaction.requiringNew().run(() -> {
            this.environments.findById(ENVIRONMENT).workspaceId = TO;
            this.workspaceService.unlink(ENVIRONMENT);
        });

        given().queryParam("workspace", FROM).when().get("/api/simulation/sandbox/" + LINKED).then().statusCode(200).body("payload.sourceEnvironmentId", nullValue());
    }

    private void linkedSimulation()
    {
        given().queryParam("workspace", FROM).contentType(ContentType.JSON).body(Map.of("id", LINKED, "name", "Linked", "sourceEnvironmentId", ENVIRONMENT))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(201);
    }

    private io.restassured.response.Response moveEnvironments(String from, String to, String... ids)
    {
        return this.move(from, to, List.of(ids), List.of());
    }

    private io.restassured.response.Response move(String from, String to, List<String> environments, List<String> simulations)
    {
        Map<String, Object> body = new HashMap<>();
        body.put("to", to);
        body.put("environments", environments);
        body.put("simulations", simulations);
        return (from == null ? given() : given().queryParam("workspace", from)).contentType(ContentType.JSON).body(body).when().post("/api/workspaces/move");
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
