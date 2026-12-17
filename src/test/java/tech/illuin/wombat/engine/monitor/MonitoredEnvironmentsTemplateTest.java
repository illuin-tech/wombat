package tech.illuin.wombat.engine.monitor;

import tools.jackson.dataformat.yaml.YAMLMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.module.settings.SettingsDefaults;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.secret.SecretAware;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.engine.module.extension.WombatModuleProperties;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.persistence.backend.push.WorkerProperties;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The `.dist` template is what a developer copies to bootstrap a local configuration, so a key that drifted out of
 * sync with the asset records costs them a boot failure to discover. Parsing it through the real mapper keeps it
 * honest — it once carried `asset-id` where the records expect `id`, which silently yields assets with a null id.
 */
class MonitoredEnvironmentsTemplateTest
{
    private static final String TEMPLATE = "monitored-environments-test-template.yaml";

    @Test
    void theTemplateParsesIntoFullyPopulatedAssets()
    {
        List<Asset> assets = load().allAssets();

        assertEquals(3, assets.size());
        for (Asset asset : assets)
        {
            assertNotNull(asset.identity(), () -> asset.type() + " parsed with a null id");
            assertEquals("preprod", asset.identity().environmentId());
        }
    }

    @Test
    void theTemplateCoversEveryAssetType()
    {
        List<Asset> assets = load().allAssets();

        assertInstanceOf(KubernetesAPISettings.class, byType(assets, KubernetesAPIModule.TYPE).settings());
        assertInstanceOf(LLMStaticProfile.class, byType(assets, LLMStaticModule.TYPE).profile());
        assertInstanceOf(LLMPrometheusSettings.class, byType(assets, LLMPrometheusModule.TYPE).settings());
    }

    @Test
    void theTemplateReferencesItsPrometheusPasswordByVariableName()
    {
        SecretAware settings = assertInstanceOf(SecretAware.class, byType(load().allAssets(), LLMPrometheusModule.TYPE).settings());

        assertEquals(Set.of("WOMBAT_PROMETHEUS_PASSWORD"), settings.requiredSecretKeys());
    }

    @Test
    void invalidEnvironmentThrowsConstraintViolationException()
    {
        String invalidYaml = """
            environments:
              bad-env:
                id: ""
                assets:
                  - type: tech.illuin.wombat-module.kubernetes-api
                    id: "valid-cluster"
                    environment-id: "valid-env"
                    profile:
                      type: inferred
                    settings:
                      auth:
                        type: kubeconfig
                        key: "kubeconfig"
            """;
        YAMLMapper yamlMapper = mapper();
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        assertThrows(ConstraintViolationException.class, () -> {
            MonitoredEnvironments envs = yamlMapper.readValue(invalidYaml, MonitoredEnvironments.class);
            Set<ConstraintViolation<MonitoredEnvironments>> violations = validator.validate(envs);
            if (!violations.isEmpty())
                throw new ConstraintViolationException(violations);
        });
    }

    private static MonitoredEnvironments load()
    {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        return new MonitorConfig().provideMonitoredEnvironments(wombatProperties(TEMPLATE), mapper(), validator, SettingsDefaults.NONE);
    }

    /**
     * Built through the real producer: a bare {@code new YAMLMapper()} carries no asset subtypes, so every asset in
     * the template would fail on an unresolvable {@code type} discriminator rather than on anything the template says.
     * Only {@code type()}, {@code profileClass()} and {@code settingsClass()} are read, so the modules' collaborators go unused.
     */
    private static YAMLMapper mapper()
    {
        return new WombatModuleConfig().provideYAMLMapper(List.of(
            new KubernetesAPIModule(),
            new LLMPrometheusModule(),
            new LLMStaticModule()
        ));
    }

    private static Asset byType(List<Asset> assets, AssetType type)
    {
        return assets.stream()
            .filter(asset -> asset.type().equals(type))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Template declares no " + type + " asset"));
    }

    private static WombatProperties wombatProperties(String environmentsFile)
    {
        return new WombatProperties()
        {
            @Override public NodeMode mode() { return NodeMode.standalone; }
            @Override public WorkerProperties worker()
            {
                return new WorkerProperties() {
                    @Override public Optional<String> id() { return Optional.empty(); }
                    @Override public Optional<tech.illuin.wombat.persistence.backend.push.AggregatorProperties> aggregator() { return Optional.empty(); }
                    @Override public EnvironmentsProperties environments() { return () -> false; }
                };
            }

            @Override public MonitorProperties monitor()
            {
                return new MonitorProperties()
                {
                    @Override public Period heartbeat() { return Period.parse("1s"); }
                    @Override public String environmentsFile() { return environmentsFile; }
                };
            }

            @Override public WombatProperties.EvaluatorProperties evaluator()
            {
                return new WombatProperties.EvaluatorProperties()
                {
                    @Override public CachedAssetEvaluatorProperties cache() { return null; }
                    @Override public WombatProperties.InferredProfilesProperties inferredProfiles() { return null; }
                };
            }

            @Override public WombatModuleProperties module()
            {
                return new WombatModuleProperties()
                {
                    @Override public WombatModuleProperties.ExtensionProperties extension()
                    {
                        return new WombatModuleProperties.ExtensionProperties()
                        {
                            @Override public Path path() { return Path.of("extensions"); }
                            @Override public boolean autoDeploy() { return true; }
                        };
                    }
                    @Override public WombatModuleProperties.DeploymentProperties deployment() { return null; }
                    @Override public WombatModuleProperties.ReferentialProperties referential() { return null; }
                    @Override public Map<String, Map<String, String>> settings() { return Map.of(); }
                };
            }
        };
    }
}
