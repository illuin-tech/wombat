package tech.illuin.wombat.endpoint;

import io.quarkus.narayana.jta.QuarkusTransaction;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.AssetService;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.EnvironmentService;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceEntity;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Grants;
import tech.illuin.wombat.security.Permission;
import tech.illuin.wombat.security.PermissionAugmentor;
import tech.illuin.wombat.security.Role;
import tech.illuin.wombat.security.WorkspaceRole;
import tech.illuin.wombat.security.apikey.ApiKeyService;
import tech.illuin.wombat.security.user.RoleGrantService;
import tech.illuin.wombat.security.user.UserService;
import tech.illuin.wombat.security.user.WorkspaceGrantRepository;
import tech.illuin.wombat.ui.AuthenticationEnabledTest;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/**
 * Who reaches a named workspace: its members by their role, admins, and nobody else, global users included.
 */
@QuarkusTest
@TestProfile(AuthenticationEnabledTest.AuthenticationEnabledProfile.class)
class WorkspaceAccessTest
{
    private static final String WORKSPACE = "access-ws";
    private static final String ENVIRONMENT = "access-ws-env";
    private static final String CREATED = "access-ws-created";
    private static final String SIMULATION = "access-ws-sim";
    /* Deleted in the default workspace */
    private static final String DELETED_ENVIRONMENT = "access-deleted-env";
    private static final String DELETED_ASSET = "access-deleted-asset";
    /* Subjects of the @TestSecurity users, whose issuer is empty */
    private static final String MEMBER = "access-member";
    private static final String WORKSPACE_ADMIN = "access-admin";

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
    @Inject ApiKeyService apiKeys;
    @Inject EnvironmentService environmentService;
    @Inject AssetService assetService;
    @Inject JsonMapper mapper;

    private String memberId;

    @BeforeEach
    void setUp()
    {
        this.clean();
        QuarkusTransaction.requiringNew().run(() -> {
            WorkspaceEntity workspace = new WorkspaceEntity();
            workspace.id = WORKSPACE;
            workspace.name = "Access";
            this.workspaces.persist(workspace);

            EnvironmentEntity environment = new EnvironmentEntity();
            environment.id = ENVIRONMENT;
            environment.name = "In a workspace";
            environment.workspaceId = WORKSPACE;
            this.environments.persist(environment);
        });
        this.memberId = this.grant(MEMBER, WorkspaceRole.USER);
        this.grant(WORKSPACE_ADMIN, WorkspaceRole.ADMIN);
    }

    @AfterEach
    void clean()
    {
        SimulationSandboxControllerTest.clean(this.simulations, this.simulationAssets, List.of(SIMULATION));
        ContextControllerCleanup.clean(this.environments, this.assets, this.profileHistory, this.configurationHistory, List.of(ENVIRONMENT, CREATED, DELETED_ENVIRONMENT), List.of(DELETED_ASSET));
        QuarkusTransaction.requiringNew().run(() -> this.grants.deleteByWorkspace(WORKSPACE));
        ContextControllerCleanup.cleanWorkspaces(this.workspaces, List.of(WORKSPACE));
    }

    @Test
    @TestSecurity(user = MEMBER, augmentors = PermissionAugmentor.class)
    void member_readsTheirWorkspace_andNothingElse()
    {
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments").then().statusCode(200).body("payload.id", contains(ENVIRONMENT));
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);
        given().when().get("/api/environments").then().statusCode(403);
        given().queryParam("workspace", "other-ws").when().get("/api/environments").then().statusCode(403);
        /* test-llm is in the default workspace: an environment of this one does not open its history */
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments/" + ENVIRONMENT + "/assets/test-llm/history").then().statusCode(404);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("name", "Renamed"))
            .when().put("/api/environments/" + ENVIRONMENT)
            .then()
            .statusCode(403);

        given().when().get("/api/modules").then().statusCode(200);
        given().when().get("/api/workspaces").then().statusCode(200).body("payload.id", contains(WORKSPACE));
        given().when().get("/api/workspaces/" + WORKSPACE).then().statusCode(200);
        given().when().get("/api/workspaces/other-ws").then().statusCode(403);
        given().when().get("/api/workspaces/" + WORKSPACE + "/members").then().statusCode(403);
        given().when().get("/api/app")
            .then()
            .statusCode(200)
            .body("payload.user.workspaces.id", contains(WORKSPACE))
            .body("payload.user.workspaces[0].permissions", hasItem(Permission.Names.API_ENVIRONMENT_READ))
            .body("payload.user.workspaces[0].permissions", not(hasItem(Permission.Names.API_ENVIRONMENT_WRITE)));

        given().when().get("/w/" + WORKSPACE + "/environments").then().statusCode(not(403));
        given().when().get("/environments").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = WORKSPACE_ADMIN, augmentors = PermissionAugmentor.class)
    void workspaceAdmin_editsTheirWorkspace_butNeitherItsMembersNorItsExistence()
    {
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("name", "Renamed"))
            .when().put("/api/environments/" + ENVIRONMENT)
            .then()
            .statusCode(200);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", CREATED, "name", "Created"))
            .when().post("/api/environments")
            .then()
            .statusCode(201)
            .body("payload.workspaceId", is(WORKSPACE));
        given().contentType(ContentType.JSON).body(Map.of("id", CREATED, "name", "Elsewhere")).when().post("/api/environments").then().statusCode(403);

        given().contentType(ContentType.JSON).body(Map.of("name", "Renamed workspace")).when().put("/api/workspaces/" + WORKSPACE).then().statusCode(200);
        given().contentType(ContentType.JSON).body(Map.of("id", "access-ws-new", "name", "New")).when().post("/api/workspaces").then().statusCode(403);
        given().when().get("/api/workspaces/" + WORKSPACE + "/members").then().statusCode(200).body("payload", hasSize(2));
        given().contentType(ContentType.JSON).body(Map.of("role", "admin"))
            .when().put("/api/workspaces/" + WORKSPACE + "/members/" + this.memberId)
            .then()
            .statusCode(403);
        given().when().delete("/api/workspaces/" + WORKSPACE).then().statusCode(403);
    }

    /* An id deleted elsewhere keeps its past: taking it over takes writing where it was deleted too */
    @Test
    @TestSecurity(user = WORKSPACE_ADMIN, augmentors = PermissionAugmentor.class)
    void workspaceAdmin_cannotTakeOverAnIdDeletedInAnotherWorkspace()
    {
        Map<String, Object> asset = this.deleteInTheDefaultWorkspace();
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", DELETED_ENVIRONMENT, "name", "Taken"))
            .when().post("/api/environments")
            .then()
            .statusCode(409);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(asset)
            .when().post("/api/assets")
            .then()
            .statusCode(409);
    }

    @Test
    @TestSecurity(user = "access-boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void admin_takesOverAnIdDeletedInAnotherWorkspace()
    {
        Map<String, Object> asset = this.deleteInTheDefaultWorkspace();
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("id", DELETED_ENVIRONMENT, "name", "Taken"))
            .when().post("/api/environments")
            .then()
            .statusCode(201);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(asset)
            .when().post("/api/assets")
            .then()
            .statusCode(201);
    }

    /** @return a request creating the deleted asset again, in this workspace's environment */
    private Map<String, Object> deleteInTheDefaultWorkspace()
    {
        AssetEntity provisioned = QuarkusTransaction.requiringNew().call(() -> this.assets.findById("test-llm"));
        ObjectNode properties = this.mapper.valueToTree(provisioned.properties);
        properties.remove(List.of("id", "environment-id", "environmentId", "name", "type"));

        this.environmentService.create(null, DELETED_ENVIRONMENT, "Deleted", null, false, workspace -> true);
        this.environmentService.delete(null, DELETED_ENVIRONMENT);
        this.assetService.create(null, DELETED_ASSET, "test", "Deleted", provisioned.type, null, false, properties, workspace -> true);
        this.assetService.delete(null, DELETED_ASSET);
        return Map.of("id", DELETED_ASSET, "environmentId", ENVIRONMENT, "name", "Taken", "type", provisioned.type, "properties", properties);
    }

    /* Moving into the default workspace, open to every role on the instance, takes global writes */
    @Test
    @TestSecurity(user = WORKSPACE_ADMIN, augmentors = PermissionAugmentor.class)
    void workspaceAdmin_cannotMoveIntoTheDefaultWorkspace_norMerge()
    {
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("environments", List.of(ENVIRONMENT)))
            .when().post("/api/workspaces/move")
            .then()
            .statusCode(403);
        given().contentType(ContentType.JSON).body("{}").when().post("/api/workspaces/" + WORKSPACE + "/move").then().statusCode(403);
        given().contentType(ContentType.JSON).body("{}").when().post("/api/workspaces/" + WORKSPACE + "/merge").then().statusCode(403);
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);
    }

    @Test
    @TestSecurity(user = WORKSPACE_ADMIN, augmentors = PermissionAugmentor.class)
    void copies_comeFromTheSimulationsWorkspaceOnly()
    {
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON)
            .body(Map.of("id", SIMULATION, "name", "Copy", "sourceEnvironmentId", "test", "assetIds", List.of("test-llm")))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(409);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON)
            .body(Map.of("id", SIMULATION, "name", "Copy", "sourceEnvironmentId", ENVIRONMENT))
            .when().post("/api/simulation/sandbox")
            .then()
            .statusCode(201)
            .body("payload.sourceEnvironmentName", is("In a workspace"));
    }

    @Test
    @TestSecurity(user = "access-user", roles = "wombat-users", augmentors = PermissionAugmentor.class)
    void globalUser_readsTheDefaultWorkspace_only()
    {
        given().when().get("/api/environments").then().statusCode(200);
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments").then().statusCode(403);
        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body("{}").when().post("/api/impact").then().statusCode(403);
        given().when().get("/api/workspaces").then().statusCode(200).body("payload", empty());
        given().when().get("/api/workspaces/" + WORKSPACE).then().statusCode(403);
        given().when().get("/w/" + WORKSPACE + "/environments").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "access-boss", roles = "wombat-admins", augmentors = PermissionAugmentor.class)
    void admin_reachesEveryWorkspace_andManagesItsMembers()
    {
        given().queryParam("workspace", WORKSPACE).when().get("/api/environments").then().statusCode(200).body("payload.id", contains(ENVIRONMENT));
        given().when().get("/api/workspaces").then().statusCode(200).body("payload.id", hasItem(WORKSPACE));

        String members = "/api/workspaces/" + WORKSPACE + "/members/";
        given().contentType(ContentType.JSON).body(Map.of("role", "admin")).when().put(members + this.memberId).then().statusCode(200);
        given().when().get("/api/workspaces/" + WORKSPACE + "/members")
            .then()
            .statusCode(200)
            .body("payload.find { it.userId == '" + this.memberId + "' }.role", is("admin"));
        given().contentType(ContentType.JSON).body(Map.of("role", "owner")).when().put(members + this.memberId).then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("role", "user")).when().put("/api/workspaces/no-such-ws/members/" + this.memberId).then().statusCode(404);
        given().when().delete(members + this.memberId).then().statusCode(200);
        given().when().get("/api/workspaces/" + WORKSPACE + "/members").then().statusCode(200).body("payload", hasSize(1));

        given().queryParam("workspace", WORKSPACE).contentType(ContentType.JSON).body(Map.of("environments", List.of(ENVIRONMENT)))
            .when().post("/api/workspaces/move")
            .then()
            .statusCode(200);
        given().when().get("/api/environments/" + ENVIRONMENT).then().statusCode(200);
    }

    @Test
    void memberKey_readsTheWorkspaceOfItsOwner_withinItsPermissions()
    {
        Caller member = new Caller("", MEMBER, MEMBER, null, EnumSet.noneOf(Role.class), Set.of(), Grants.of(Set.of(), Map.of(WORKSPACE, WorkspaceRole.USER)));
        String token = this.apiKeys.create(member, "access", List.of(Permission.Names.API_ENVIRONMENT_READ), Instant.now().plus(Duration.ofDays(1))).token();

        given().header("X-API-Key", token).queryParam("workspace", WORKSPACE).when().get("/api/environments").then().statusCode(200);
        given().header("X-API-Key", token).when().get("/api/environments").then().statusCode(403);
        given().header("X-API-Key", token).queryParam("workspace", WORKSPACE).when().get("/api/assets").then().statusCode(403);
    }

    private String grant(String subject, WorkspaceRole role)
    {
        String userId = this.users.record(new Caller("", subject, subject, null, EnumSet.noneOf(Role.class), Set.of())).id;
        this.roleGrants.grantWorkspace(admin(), WORKSPACE, userId, role.value());
        return userId;
    }

    private static Caller admin()
    {
        return new Caller("https://idp", UUID.randomUUID().toString(), "admin", null, EnumSet.of(Role.ADMIN), Role.ADMIN.permissions());
    }
}
