package tech.illuin.wombat.engine.module.extension;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConverter;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.WombatCore;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.source.AssetMonitor;
import tech.illuin.wombat.core.source.Monitorable;
import tech.illuin.wombat.core.source.WombatSource;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironment;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DynamicModuleIntegrationTest
{
    @Test
    void dynamicModule_e2e_discovery_jackson_persistence_core(@TempDir Path tempDir) throws Exception
    {
        Path jarFile = tempDir.resolve("custom-extension.jar");
        createExtensionJar(jarFile, CustomDynamicModule.class, CustomDynamicProfile.class, CustomDynamicSettings.class);

        try (DynamicExtensionLoader loader = new DynamicExtensionLoader(tempDir))
        {
            List<WombatModule> modules = loader.load();
            assertEquals(1, modules.size());
            WombatModule dynamicModule = modules.getFirst();

            assertEquals("tech.custom.extension.custom-source", dynamicModule.type().name());

            // 1. YAML Deserialization via WombatModuleConfig
            WombatModuleConfig moduleConfig = new WombatModuleConfig();
            YAMLMapper yamlMapper = moduleConfig.provideYAMLMapper(modules);

            String yaml = """
                environments:
                  dynamic-env:
                    id: dynamic-env
                    assets:
                      - type: tech.custom.extension.custom-source
                        id: dyn-asset-1
                        environment-id: dynamic-env
                        profile: {}
                        settings:
                          endpoint: http://custom-source:8080
                          period: 1s
                """;

            MonitoredEnvironments envs = yamlMapper.readValue(yaml, MonitoredEnvironments.class);
            assertEquals(1, envs.environments().size());
            MonitoredEnvironment env = envs.environments().get("dynamic-env");
            assertNotNull(env);
            assertEquals(1, env.assets().size());

            Asset customAsset = env.assets().getFirst();
            CustomDynamicSettings settings = assertInstanceOf(CustomDynamicSettings.class, customAsset.settings());
            assertEquals("dyn-asset-1", customAsset.identity().id());
            assertEquals("http://custom-source:8080", settings.endpoint());
            assertEquals("tech.custom.extension.custom-source", customAsset.type().name());

            // 2. Entity Persistence & Converter Round-trip
            AssetEntity entity = AssetEntity.from("dynamic-env", customAsset);
            assertEquals("tech.custom.extension.custom-source", entity.type);
            assertEquals(customAsset, entity.toProperties());

            JsonMapper jsonMapper = moduleConfig.provideJsonMapper(modules);
            AssetConverter converter = new AssetConverter(jsonMapper);
            String dbJson = converter.convertToDatabaseColumn(customAsset);
            assertTrue(dbJson.contains("\"type\":\"tech.custom.extension.custom-source\""));

            Asset restoredAsset = converter.convertToEntityAttribute(dbJson);
            assertEquals(customAsset, restoredAsset);

            // 3. WombatCore Registration & Execution
            try (WombatCore core = new WombatCore(
                () -> new ResolvedContext(List.of(new Environment(env.id(), env.assets()))),
                new WombatServices(SecretResolver.standard(), new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)), TermResolver.DIRECT, Map.of(), null),
                (asset, type, metrics) -> {},
                List.of(dynamicModule)
            ); AssetMonitor monitor = core.createMonitor()) {
                monitor.trigger();
            }

            Object src = dynamicModule.getClass().getMethod("getSource").invoke(dynamicModule);
            AtomicBoolean sampledFlag = (AtomicBoolean) src.getClass().getField("sampled").get(src);
            assertTrue(sampledFlag.get());
        }
    }

    @Test
    void dynamicModule_whenDropped_databaseRowGracefullyIgnored(@TempDir Path tempDir) throws Exception
    {
        Path jarFile = tempDir.resolve("custom-extension.jar");
        createExtensionJar(jarFile, CustomDynamicModule.class, CustomDynamicProfile.class, CustomDynamicSettings.class);

        String dbJson;
        try (DynamicExtensionLoader loader = new DynamicExtensionLoader(tempDir))
        {
            List<WombatModule> modules = loader.load();
            WombatModuleConfig moduleConfig = new WombatModuleConfig();
            JsonMapper jsonMapper = moduleConfig.provideJsonMapper(modules);
            AssetConverter converter = new AssetConverter(jsonMapper);

            Asset customAsset = Asset.of(
                AssetIdentity.of("dyn-asset-1", "dynamic-env", CustomDynamicModule.TYPE),
                CustomDynamicModule.TYPE,
                new CustomDynamicProfile(),
                new CustomDynamicSettings("http://custom-source:8080", Period.ONE_SECOND)
            );
            dbJson = converter.convertToDatabaseColumn(customAsset);
        }

        // Now simulate the JAR being removed/dropped: standard modules only
        WombatModuleConfig standardConfig = new WombatModuleConfig();
        JsonMapper standardJsonMapper = standardConfig.provideJsonMapper(List.of());
        AssetConverter standardConverter = new AssetConverter(standardJsonMapper);

        Asset parsedAsset = standardConverter.convertToEntityAttribute(dbJson);
        assertTrue(UnrecognizedAsset.is(parsedAsset));

        Asset unrecognized = parsedAsset;
        assertEquals("dyn-asset-1", unrecognized.identity().id());
        assertEquals("tech.custom.extension.custom-source", unrecognized.identity().assetType());
        assertEquals(dbJson, standardConverter.convertToDatabaseColumn(unrecognized));

        // YAML recovery verification for dropped module
        YAMLMapper standardYamlMapper = standardConfig.provideYAMLMapper(List.of());
        String yaml = """
            environments:
              dynamic-env:
                id: dynamic-env
                assets:
                  - type: tech.custom.extension.custom-source
                    id: dyn-asset-1
                    environment-id: dynamic-env
                    name: Dynamic Asset One
            """;
        MonitoredEnvironments monitoredEnvironments = standardYamlMapper.readValue(yaml, MonitoredEnvironments.class);
        assertNotNull(monitoredEnvironments);
        assertEquals(1, monitoredEnvironments.allAssets().size());
        Asset yamlAsset = monitoredEnvironments.allAssets().getFirst();
        assertTrue(UnrecognizedAsset.is(yamlAsset));
        Asset unrecognizedYaml = yamlAsset;
        assertEquals("dyn-asset-1", unrecognizedYaml.identity().id());
        assertEquals("dynamic-env", unrecognizedYaml.identity().environmentId());
        assertEquals("tech.custom.extension.custom-source", unrecognizedYaml.identity().assetType());
    }

    private static void createExtensionJar(Path jarPath, Class<? extends WombatModule> moduleClass, Class<?>... classes) throws Exception
    {
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jarPath.toFile())))
        {
            JarEntry spiEntry = new JarEntry("META-INF/services/" + WombatModule.class.getName());
            jos.putNextEntry(spiEntry);
            jos.write((moduleClass.getName() + "\n").getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();

            addClass(jos, moduleClass);
            for (Class<?> clazz : classes)
                addClass(jos, clazz);
            addClass(jos, CustomDynamicSource.class);
        }
    }

    private static void addClass(JarOutputStream jos, Class<?> clazz) throws Exception
    {
        String path = clazz.getName().replace('.', '/') + ".class";
        JarEntry entry = new JarEntry(path);
        jos.putNextEntry(entry);
        try (InputStream is = clazz.getClassLoader().getResourceAsStream(path))
        {
            if (is != null)
                is.transferTo(jos);
        }
        jos.closeEntry();
    }

    public static final class CustomDynamicModule implements WombatModule
    {
        public static final AssetType TYPE = AssetType.of("tech.custom.extension", "custom-source", ActivityRegime.MEASURED, ServiceFamily.LLM);
        public final CustomDynamicSource source = new CustomDynamicSource();

        @Override
        public AssetType type()
        {
            return TYPE;
        }

        @Override
        public Optional<Class<? extends Profile>> profileClass()
        {
            return Optional.of(CustomDynamicProfile.class);
        }

        @Override
        public Optional<Class<? extends Settings>> settingsClass()
        {
            return Optional.of(CustomDynamicSettings.class);
        }

        @Override
        public Optional<ProcessorFactory<WombatSource>> source()
        {
            return Optional.of((services, asset) -> this.source);
        }

        public CustomDynamicSource getSource()
        {
            return this.source;
        }
    }

    public static final class CustomDynamicSource implements WombatSource
    {
        public final AtomicBoolean sampled = new AtomicBoolean(false);

        @Override
        public List<tech.illuin.wombat.core.source.data.MetricData> source(AssetIdentity identity, Profile profile, Settings settings, Instant heartbeat, Instant lastActivated)
        {
            this.sampled.set(true);
            return Collections.emptyList();
        }
    }

    public record CustomDynamicProfile() implements Profile {}

    public record CustomDynamicSettings(String endpoint, Period period) implements Settings, Monitorable {}
}
