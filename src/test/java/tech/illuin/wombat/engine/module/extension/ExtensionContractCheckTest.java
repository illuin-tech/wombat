package tech.illuin.wombat.engine.module.extension;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.WombatModule;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExtensionContractCheckTest
{
    private static final AssetType VALID_TYPE = AssetType.of("tech.test", "sample", ActivityRegime.MODELED, ServiceFamily.LLM);

    @Test
    void check_validModule_passes()
    {
        assertTrue(ExtensionContractCheck.check(new TestModule(VALID_TYPE, Optional.of(TestProfile.class))).isEmpty());
    }

    @Test
    void check_nullType_throwsIllegalArgumentException()
    {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> ExtensionContractCheck.check(new TestModule(null, Optional.of(TestProfile.class)))
        );
        assertTrue(exception.getMessage().contains("has invalid type"));
    }

    @Test
    void check_blankTypeName_throwsIllegalArgumentException()
    {
        AssetType blankType = mock(AssetType.class);
        when(blankType.name()).thenReturn("   ");

        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> ExtensionContractCheck.check(new TestModule(blankType, Optional.of(TestProfile.class)))
        );
        assertTrue(exception.getMessage().contains("has invalid type"));
    }

    @Test
    void check_familyModule_passes()
    {
        FamilyType family = FamilyType.of("tech.test", "methodology", ServiceFamily.LLM);
        assertTrue(ExtensionContractCheck.check(new TestModule(family, Optional.empty())).isEmpty());
    }

    @Test
    void check_nullProfileClass_throwsIllegalArgumentException()
    {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> ExtensionContractCheck.check(new TestModule(VALID_TYPE, null))
        );
        assertTrue(exception.getMessage().contains("has null profileClass"));
    }

    private record TestModule(ModuleType type, Optional<Class<? extends AssetProfile>> profileClass) implements WombatModule
    {
    }

    public record TestProfile() implements AssetProfile {}
}
