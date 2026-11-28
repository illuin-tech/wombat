package tech.illuin.wombat.engine.module.extension;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.module.WombatModule;

import java.util.List;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.*;

class CoreExtensionLoaderTest
{
    /* The app declares no module as a service: the providers on the classpath are those wombat-core-module declares */
    @Test
    void loadsAllCoreModules()
    {
        List<Class<? extends WombatModule>> declared = ServiceLoader.load(WombatModule.class).stream()
            .map(ServiceLoader.Provider::type)
            .toList();

        List<WombatModule> modules = new CoreExtensionLoader().load();

        assertFalse(declared.isEmpty());
        assertEquals(declared, modules.stream().<Class<? extends WombatModule>>map(WombatModule::getClass).toList());
    }
}
