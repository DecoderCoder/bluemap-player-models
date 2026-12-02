package de.decode.bluemapplayermodels;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Which entity types are published and which baked model each one is drawn with.
 * Immutable; built from the {@code entities} config section.
 */
final class EntityTypeRules {
    /** Built-in model keys for vanilla types whose baked model uses another name. */
    private static final Map<String, String> BUILTIN_MODEL_ALIASES = Map.of(
        "minecraft:pufferfish", "minecraft:pufferfish_big",
        "minecraft:tropical_fish", "minecraft:tropical_fish_large"
    );
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*");

    private final List<?> excludedSource;
    private final boolean requireModel;
    private final List<?> aliasSource;
    private final Set<String> excludedTypes;
    private final Set<String> excludedNamespaces;
    private final Map<String, Alias> aliases;
    private final Predicate<String> hasModel;

    private EntityTypeRules(
        List<?> excludedSource,
        boolean requireModel,
        List<?> aliasSource,
        Predicate<String> hasModel,
        Consumer<String> warn
    ) {
        this.excludedSource = List.copyOf(excludedSource);
        this.requireModel = requireModel;
        this.aliasSource = List.copyOf(aliasSource);
        this.hasModel = hasModel;
        Set<String> types = new HashSet<>();
        Set<String> namespaces = new HashSet<>();
        Map<String, Alias> parsedAliases = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        for (Object entry : excludedSource) {
            String value = normalized(entry);
            if (value != null && value.endsWith(":*")
                && NAMESPACE.matcher(value.substring(0, value.length() - 2)).matches()) {
                namespaces.add(value.substring(0, value.length() - 2));
            } else if (validId(value)) {
                types.add(resourceId(value));
            } else {
                skipped.add("excludedTypes \"" + entry + "\"");
            }
        }
        for (Object entry : aliasSource) {
            String value = normalized(entry);
            Alias alias = value == null ? null : alias(value);
            if (alias == null) {
                skipped.add("modelAliases \"" + entry + "\"");
            } else {
                parsedAliases.put(alias.type(), alias);
            }
        }
        excludedTypes = Set.copyOf(types);
        excludedNamespaces = Set.copyOf(namespaces);
        aliases = Collections.unmodifiableMap(parsedAliases);
        if (!skipped.isEmpty()) {
            warn.accept("Skipping malformed entity config entries: " + String.join(", ", skipped));
        }
    }

    /** Parses the config lists; malformed entries are skipped and reported once through {@code warn}. */
    static EntityTypeRules of(
        List<?> excludedTypes,
        boolean requireModel,
        List<?> modelAliases,
        Predicate<String> hasModel,
        Consumer<String> warn
    ) {
        return new EntityTypeRules(excludedTypes, requireModel, modelAliases, hasModel, warn);
    }

    /** Whether these rules were built from the given config values. */
    boolean sameSource(List<?> excludedTypes, boolean requireModel, List<?> modelAliases) {
        return this.requireModel == requireModel
            && excludedSource.equals(excludedTypes)
            && aliasSource.equals(modelAliases);
    }

    /** Whether entities of this type are published. */
    boolean publishes(String type) {
        if (type == null || excludedTypes.contains(type)) {
            return false;
        }
        int separator = type.indexOf(':');
        if (separator > 0 && excludedNamespaces.contains(type.substring(0, separator))) {
            return false;
        }
        return !requireModel || hasModel.test(modelKey(type));
    }

    /** The baked model key an entity type is drawn with, after configured and built-in aliases. */
    String modelKey(String type) {
        Alias alias = aliases.get(type);
        String target = alias == null ? type : alias.model();
        return BUILTIN_MODEL_ALIASES.getOrDefault(target, target);
    }

    /** Configured aliases as {@code {type: {model, texture?}}} for the browser. */
    JsonObject browserAliases() {
        JsonObject result = new JsonObject();
        aliases.values().forEach(alias -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("model", alias.model());
            if (alias.texture() != null) {
                entry.addProperty("texture", alias.texture());
            }
            result.add(alias.type(), entry);
        });
        return result;
    }

    boolean hasAliases() {
        return !aliases.isEmpty();
    }

    /** Parses {@code type=model} or {@code type=model;texture}. */
    private static Alias alias(String value) {
        int equals = value.indexOf('=');
        if (equals < 0) {
            return null;
        }
        String type = value.substring(0, equals).trim();
        String target = value.substring(equals + 1);
        String texture = null;
        int semicolon = target.indexOf(';');
        if (semicolon >= 0) {
            texture = target.substring(semicolon + 1).trim();
            target = target.substring(0, semicolon);
        }
        target = target.trim();
        if (!validId(type) || !validId(target) || texture != null && !validId(texture)) {
            return null;
        }
        return new Alias(resourceId(type), resourceId(target), texture == null ? null : resourceId(texture));
    }

    private static String normalized(Object entry) {
        return entry instanceof String value && !value.isBlank()
            ? value.trim().toLowerCase(Locale.ROOT)
            : null;
    }

    private static boolean validId(String value) {
        return value != null && !value.contains("..") && RESOURCE_ID.matcher(resourceId(value)).matches();
    }

    private static String resourceId(String value) {
        return value.indexOf(':') < 0 ? "minecraft:" + value : value;
    }

    record Alias(String type, String model, String texture) {}
}
