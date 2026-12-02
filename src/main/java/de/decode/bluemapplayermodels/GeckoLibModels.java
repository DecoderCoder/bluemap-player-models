package de.decode.bluemapplayermodels;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Resolves which published GeckoLib geo model and texture belong to an entity type.
 * Manifest keys drop the {@code geo/} and {@code .geo.json} or {@code textures/} and
 * {@code .png} affixes, so {@code ns:geo/duck.geo.json} is {@code ns:duck}.
 */
final class GeckoLibModels {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String GEO_PREFIX = "geo/";
    private static final String GEO_SUFFIX = ".geo.json";
    private static final String TEXTURE_PREFIX = "textures/";
    private static final String TEXTURE_SUFFIX = ".png";
    /** Verified mappings for mods whose renderers pick resources in code, applied when the mod is loaded. */
    private static final Map<String, List<String>> BUILT_IN = Map.of(
        "untitledduckmod", List.of(
            "untitledduckmod:duck=untitledduckmod:geo/duck.geo.json,untitledduckmod:textures/entity/duck.png",
            "untitledduckmod:goose=untitledduckmod:geo/goose.geo.json,untitledduckmod:textures/entity/goose.png"
        )
    );

    private static volatile Map<String, Mapping> mappings;
    private static volatile Set<String> publishedModels = Set.of();

    private GeckoLibModels() {
    }

    /** Returns whether the entity type id resolves to a geo model in the last published manifest. */
    static boolean hasGeoModel(String entityTypeId) {
        ResourceLocation id = ResourceLocation.tryParse(entityTypeId);
        if (id == null) {
            return false;
        }
        Set<String> published = publishedModels;
        Mapping mapping = mappings().get(id.toString());
        return (mapping != null && published.contains(mapping.model()))
            || published.contains(id.toString())
            || published.contains(id.getNamespace() + ":entity/" + id.getPath());
    }

    static void setPublishedModels(Set<String> models) {
        publishedModels = Set.copyOf(models);
    }

    /** Mappings for the browser as {@code {entity: {model, texture}}}; empty without mappings. */
    static JsonObject browserMappings() {
        JsonObject result = new JsonObject();
        mappings().forEach((entity, mapping) -> {
            JsonObject value = new JsonObject();
            value.addProperty("model", mapping.model());
            if (mapping.texture() != null) {
                value.addProperty("texture", mapping.texture());
            }
            result.add(entity, value);
        });
        return result;
    }

    private static Map<String, Mapping> mappings() {
        Map<String, Mapping> current = mappings;
        if (current == null) {
            synchronized (GeckoLibModels.class) {
                current = mappings;
                if (current == null) {
                    current = parseMappings();
                    mappings = current;
                }
            }
        }
        return current;
    }

    private static Map<String, Mapping> parseMappings() {
        Map<String, Mapping> result = new TreeMap<>();
        List<String> malformed = new ArrayList<>();
        BUILT_IN.forEach((modId, entries) -> {
            if (ModList.get() != null && ModList.get().isLoaded(modId)) {
                entries.forEach(entry -> parse(entry, result, malformed));
            }
        });
        BlueMapPlayerModelsConfig.geoModels().forEach(entry -> parse(entry, result, malformed));
        if (!malformed.isEmpty()) {
            LOGGER.warn(
                "Skipping {} malformed geckolib.geoModels entr{} (expected "
                    + "\"<entity>=<ns>:geo/<path>.geo.json[,<ns>:textures/<path>.png]\"): {}",
                malformed.size(),
                malformed.size() == 1 ? "y" : "ies",
                malformed
            );
        }
        return Collections.unmodifiableMap(result);
    }

    private static void parse(Object raw, Map<String, Mapping> result, List<String> malformed) {
        String entry = raw == null ? "" : raw.toString().trim();
        int separator = entry.indexOf('=');
        if (separator <= 0) {
            malformed.add(entry);
            return;
        }
        ResourceLocation entity = ResourceLocation.tryParse(entry.substring(0, separator).trim());
        String[] resources = entry.substring(separator + 1).split(",", -1);
        String model = resources.length <= 2
            ? manifestKey(resources[0], GEO_PREFIX, GEO_SUFFIX)
            : null;
        String texture = resources.length == 2
            ? manifestKey(resources[1], TEXTURE_PREFIX, TEXTURE_SUFFIX)
            : null;
        if (entity == null || entity.getPath().isEmpty() || model == null || (resources.length == 2 && texture == null)) {
            malformed.add(entry);
            return;
        }
        result.put(entity.toString(), new Mapping(model, texture));
    }

    private static String manifestKey(String value, String prefix, String suffix) {
        ResourceLocation id = ResourceLocation.tryParse(value.trim());
        if (id == null
            || !id.getPath().startsWith(prefix)
            || !id.getPath().endsWith(suffix)
            || id.getPath().length() <= prefix.length() + suffix.length()) {
            return null;
        }
        String path = id.getPath();
        return id.getNamespace() + ":" + path.substring(prefix.length(), path.length() - suffix.length());
    }

    private record Mapping(String model, String texture) {}
}
