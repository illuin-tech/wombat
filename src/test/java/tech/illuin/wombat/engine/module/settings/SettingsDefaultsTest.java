package tech.illuin.wombat.engine.module.settings;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.Settings;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class SettingsDefaultsTest
{
    private static final AssetType TYPE = AssetType.of("acme", "test", "api", ActivityRegime.MEASURED, ServiceFamily.LLM);
    private static final SettingsDefaults DEFAULTS = new SettingsDefaults(Map.of(TYPE.name(), new ApiSettings("http://module", "http://proxy", null, 0)));

    @Test
    void of_tellsTheSettingsAModuleSetsOtherwiseThanTheirDefault()
    {
        assertEquals(Map.of("apiUrl", "http://module", "proxyUrl", "http://proxy"), DEFAULTS.of(TYPE.name()));
        assertEquals(Map.of(), DEFAULTS.of("acme.other"));
    }

    @Test
    void apply_fillsTheSettingsAnAssetLeavesAtTheirDefault_andKeepsThoseItSets()
    {
        Asset asset = asset(new ApiSettings(null, "http://own-proxy", "key", 3));

        assertEquals(new ApiSettings("http://module", "http://own-proxy", "key", 3), DEFAULTS.apply(asset).settings());
    }

    @Test
    void apply_leavesAnAssetAsIs_whenItsModuleSetsNothing()
    {
        Asset asset = asset(new ApiSettings(null, null, "key", 3));

        AssetType otherType = AssetType.of("acme", "other", ActivityRegime.MEASURED, ServiceFamily.LLM);
        Asset other = Asset.of(AssetIdentity.of("a", "e", otherType), otherType, new TestProfile(), asset.settings());

        assertSame(asset, SettingsDefaults.NONE.apply(asset));
        assertSame(other, DEFAULTS.apply(other));
    }

    private static Asset asset(ApiSettings settings)
    {
        return Asset.of(AssetIdentity.of("a", "e", TYPE), TYPE, new TestProfile(), settings);
    }

    private record TestProfile() implements Profile {}

    /* A URL filled with a default, values left null, and a primitive */
    private record ApiSettings(String apiUrl, String proxyUrl, String key, int retries) implements Settings
    {
        ApiSettings
        {
            apiUrl = apiUrl != null ? apiUrl : "https://api.acme";
        }
    }
}
