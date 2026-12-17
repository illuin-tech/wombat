package tech.illuin.wombat.engine.module.settings;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.module.Settings;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The settings of the asset modules, as defaults for those of their assets: when an asset is written, a setting it leaves
 * at its default, the value its settings record fills when the setting is left out, takes the module's. The asset then
 * keeps it, whatever the module's settings become.
 */
public final class SettingsDefaults
{
    private final Map<String, Settings> modules;

    public static final SettingsDefaults NONE = new SettingsDefaults(Map.of());

    /**
     * @param modules the settings of each module, by its name
     */
    public SettingsDefaults(Map<String, Settings> modules)
    {
        this.modules = Map.copyOf(modules);
    }

    /**
     * @return {@code asset} with the settings it leaves at their default taken from its module's
     */
    public Asset apply(Asset asset)
    {
        /* A missing asset is left for validation to report */
        if (asset == null || !(asset.settings() instanceof Record own))
            return asset;
        Map<String, Object> defaults = this.of(asset.type().name());
        if (defaults.isEmpty() || own.getClass() != this.modules.get(asset.type().name()).getClass())
            return asset;

        Record blank = blank(own.getClass());
        RecordComponent[] components = own.getClass().getRecordComponents();
        Object[] values = new Object[components.length];
        for (int i = 0; i < components.length; i++)
        {
            Object value = value(components[i], own);
            boolean left = Objects.equals(value, value(components[i], blank));
            values[i] = left && defaults.containsKey(components[i].getName()) ? defaults.get(components[i].getName()) : value;
        }
        return new Asset(asset.identity(), asset.type(), asset.profile(), (Settings) construct(own.getClass(), values));
    }

    /**
     * @return the settings the module named {@code type} sets otherwise than their default, by property name
     */
    public Map<String, Object> of(String type)
    {
        if (!(this.modules.get(type) instanceof Record module))
            return Map.of();
        Record blank = blank(module.getClass());
        Map<String, Object> defaults = new LinkedHashMap<>();
        for (RecordComponent component : module.getClass().getRecordComponents())
        {
            Object value = value(component, module);
            if (!Objects.equals(value, value(component, blank)))
                defaults.put(component.getName(), value);
        }
        return defaults;
    }

    /* The record of every setting left out: its compact constructor fills their defaults */
    private static Record blank(Class<?> type)
    {
        Object[] values = Arrays.stream(type.getRecordComponents())
            .map(component -> component.getType().isPrimitive() ? Array.get(Array.newInstance(component.getType(), 1), 0) : null)
            .toArray();
        return (Record) construct(type, values);
    }

    private static Object construct(Class<?> type, Object[] values)
    {
        Class<?>[] types = Arrays.stream(type.getRecordComponents())
            .map(RecordComponent::getType)
            .toArray(Class<?>[]::new);
        try {
            Constructor<?> constructor = type.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        }
        catch (InvocationTargetException e) {
            throw new IllegalStateException("Cannot build the settings " + type.getName() + ": " + e.getCause().getMessage(), e.getCause());
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot build the settings " + type.getName(), e);
        }
    }

    private static Object value(RecordComponent component, Record record)
    {
        try {
            component.getAccessor().setAccessible(true);
            return component.getAccessor().invoke(record);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read the setting " + component.getName() + " of " + record.getClass().getName(), e);
        }
    }
}
