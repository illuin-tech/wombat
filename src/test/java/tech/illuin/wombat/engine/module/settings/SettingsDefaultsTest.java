package tech.illuin.wombat.engine.module.settings;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kepler.KeplerSettings;
import tech.illuin.wombat.module.kepler.KeplerSettings.PowerMode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SettingsDefaultsTest
{
    private static final String KEPLER = KeplerModule.TYPE.name();
    private static final List<WombatModule> MODULES = List.of(new KeplerModule());
    private static final JsonMapper JSON = new WombatModuleConfig().provideJsonMapper(MODULES);
    private static final YAMLMapper YAML = new WombatModuleConfig().provideYAMLMapper(MODULES);

    /* As given under wombat.module.settings: a power mode other than the standard one, and no zones */
    private static final Map<String, Map<String, String>> GIVEN = Map.of(KEPLER, Map.of(
        "prometheus-url", "http://module",
        "proxy-url", "http://module-proxy:3128",
        "power-mode", "with_idle_share"
    ));
    private static final SettingsDefaults DEFAULTS = new SettingsDefaults(
        new ModuleSettingsReader(GIVEN, MODULES, YAML, Validation.buildDefaultValidatorFactory().getValidator()).read(),
        GIVEN
    );

    @Test
    void anAssetTakesWhatItLeavesOutFromItsModule_thenFromTheStandardDefaults()
    {
        KeplerSettings settings = json("""
            {"proxyUrl": "http://own-proxy:3128", "powerMode": null}
            """);

        assertEquals("http://own-proxy:3128", settings.proxyUrl());
        assertEquals("http://module", settings.prometheusUrl());
        assertEquals(PowerMode.WITH_IDLE_SHARE, settings.powerMode());
        assertEquals(KeplerSettings.DEFAULT_ZONES, settings.zones());
    }

    @Test
    void anAssetKeepsWhatItSets_evenToTheStandardDefault()
    {
        KeplerSettings json = json("""
            {"powerMode": "reported"}
            """);
        KeplerSettings yaml = (KeplerSettings) DEFAULTS.reader(YAML, Asset.class).<Asset>readValue("""
            id: k
            environment-id: e
            type: tech.illuin.wombat-module.kepler
            profile:
              type: inferred
            settings:
              prometheus-url: http://own
              power-mode: reported
            """).settings();

        assertEquals(PowerMode.REPORTED, json.powerMode());
        assertEquals(PowerMode.REPORTED, yaml.powerMode());
        assertEquals("http://own", yaml.prometheusUrl());
        assertEquals("http://module-proxy:3128", yaml.proxyUrl());
    }

    @Test
    void anAssetWithoutSettings_takesItsModules()
    {
        assertEquals("http://module", json("null").prometheusUrl());
    }

    @Test
    void anAssetReadBack_isLeftAsItWasWritten()
    {
        KeplerSettings settings = (KeplerSettings) JSON.readValue(asset("{}"), Asset.class).settings();

        assertNull(settings.prometheusUrl());
        assertEquals(PowerMode.REPORTED, settings.powerMode());
    }

    @Test
    void of_tellsTheSettingsGivenToAModule_notThoseItsRecordFills()
    {
        assertEquals(
            JSON.readTree("""
                {"prometheusUrl": "http://module", "proxyUrl": "http://module-proxy:3128", "powerMode": "with_idle_share"}
                """),
            DEFAULTS.of(KEPLER, JSON)
        );
        assertEquals(JSON.createObjectNode(), DEFAULTS.of("acme.other", JSON));
    }

    private static KeplerSettings json(String settings)
    {
        return (KeplerSettings) DEFAULTS.reader(JSON, Asset.class).<Asset>readValue(asset(settings)).settings();
    }

    private static String asset(String settings)
    {
        return """
            {"id": "k", "environmentId": "e", "type": "%s", "profile": {"type": "inferred"}, "settings": %s}
            """.formatted(KEPLER, settings);
    }
}
