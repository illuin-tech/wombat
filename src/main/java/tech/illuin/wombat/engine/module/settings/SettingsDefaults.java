package tech.illuin.wombat.engine.module.settings;

import tech.illuin.wombat.core.module.Settings;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The settings given to the asset modules, as defaults for those of their assets: when an asset is written, a setting it
 * leaves out takes the one given to its module, or the default of its settings record when the module was given none. The
 * asset then keeps it, whatever the module's settings become.
 */
public final class SettingsDefaults
{
    private final Map<String, Settings> modules;
    private final Map<String, Set<String>> given;

    public static final SettingsDefaults NONE = new SettingsDefaults(Map.of(), Map.of());

    /**
     * @param modules    the settings of each module, by its name
     * @param properties what they were read from, by module name then property path: tells the settings a module was given
     *                   from those its settings record filled
     */
    public SettingsDefaults(Map<String, Settings> modules, Map<String, Map<String, String>> properties)
    {
        this.modules = Map.copyOf(modules);
        this.given = properties.entrySet().stream().collect(Collectors.toMap(
            Map.Entry::getKey,
            entry -> entry.getValue().keySet().stream()
                .map(path -> normalized(path.split("[.\\[]")[0]))
                .collect(Collectors.toSet())
        ));
    }

    /**
     * @return a reader of {@code type} completing the settings of the assets it reads; {@code mapper} alone reads them as
     *         they were written
     */
    public ObjectReader reader(ObjectMapper mapper, Class<?> type)
    {
        Completion completion = (module, settings) -> this.complete(settings, this.of(module, mapper));
        return mapper.readerFor(type).withAttribute(Completion.class, completion);
    }

    /**
     * @return the settings given to the module named {@code module}, as {@code mapper} writes them
     */
    public ObjectNode of(String module, ObjectMapper mapper)
    {
        if (!this.modules.containsKey(module))
            return mapper.createObjectNode();
        ObjectNode settings = mapper.valueToTree(this.modules.get(module));
        List<String> left = settings.properties().stream()
            .filter(setting -> setting.getValue().isNull() || !this.given.getOrDefault(module, Set.of()).contains(normalized(setting.getKey())))
            .map(Map.Entry::getKey)
            .toList();
        settings.remove(left);
        return settings;
    }

    private void complete(ObjectNode settings, ObjectNode defaults)
    {
        Set<String> own = settings.properties().stream()
            .filter(setting -> !setting.getValue().isNull())
            .map(setting -> normalized(setting.getKey()))
            .collect(Collectors.toSet());
        for (Map.Entry<String, JsonNode> setting : defaults.properties())
        {
            if (!own.contains(normalized(setting.getKey())))
                settings.set(setting.getKey(), setting.getValue());
        }
    }

    /* camelCase in JSON, kebab-case in YAML */
    private static String normalized(String name)
    {
        return name.replace("-", "").toLowerCase(Locale.ROOT);
    }

    /**
     * Completes the settings of an asset before they are bound to their record, whose defaults could not be told from
     * what the asset sets: the attribute of a {@link #reader}, under this class.
     */
    @FunctionalInterface
    public interface Completion
    {
        void complete(String module, ObjectNode settings);
    }
}
