package de.decode.bluemapplayermodels;

import com.google.gson.JsonObject;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

final class BlueMapPlayerModelsConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.BooleanValue PLAYER_MODELS;
    private static final ForgeConfigSpec.BooleanValue ANIMATE_PLAYERS;
    private static final ForgeConfigSpec.BooleanValue ARMOR;
    private static final ForgeConfigSpec.BooleanValue OFFLINE_PLAYERS;
    private static final ForgeConfigSpec.BooleanValue ENTITIES;
    private static final ForgeConfigSpec.BooleanValue UNLOADED_ENTITIES;
    private static final ForgeConfigSpec.BooleanValue LABELS;
    private static final ForgeConfigSpec.BooleanValue PLAYER_VITALS;
    private static final ForgeConfigSpec.BooleanValue REAL_TIME_PLAYERS;
    private static final ForgeConfigSpec.ConfigValue<Integer> PLAYER_REFRESH_MS;
    private static final ForgeConfigSpec.ConfigValue<Integer> ENTITY_REFRESH_MS;
    private static final ForgeConfigSpec.BooleanValue PUBLISH_INVENTORIES;
    private static final ForgeConfigSpec.BooleanValue PUBLISH_HELD_ITEMS;
    private static final ForgeConfigSpec.BooleanValue PUBLISH_ARMOR;
    private static final ForgeConfigSpec.IntValue MOVEMENT_REFRESH_MS;
    private static final ForgeConfigSpec.IntValue UNLOADED_ENTITY_LIMIT;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> EXCLUDED_TYPES;
    private static final ForgeConfigSpec.BooleanValue REQUIRE_MODEL;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> MODEL_ALIASES;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> GEO_MODELS;
    private static final ForgeConfigSpec.BooleanValue BLUEMAP3D_ATTACHMENTS;

    static final ForgeConfigSpec SPEC;

    static {
        BUILDER.comment(
            "Default browser settings for new visitors.",
            "Visitors can still override these values in the Player Models panel."
        ).push("defaults");
        PLAYER_MODELS = BUILDER.comment("Show 3D player models.")
            .define("playerModels", true);
        ANIMATE_PLAYERS = BUILDER.comment("Animate walking, running, crouching, and mining.")
            .define("animatePlayers", true);
        ARMOR = BUILDER.comment("Show equipped armor layers.")
            .define("armor", true);
        OFFLINE_PLAYERS = BUILDER.comment("Keep logout positions in gray.")
            .define("offlinePlayers", true);
        ENTITIES = BUILDER.comment("Show loaded non-player entities.")
            .define("entities", true);
        UNLOADED_ENTITIES = BUILDER.comment("Keep entities in unloaded chunks at their last known positions.")
            .define("unloadedEntities", true);
        LABELS = BUILDER.comment("Show player labels.")
            .define("labels", true);
        PLAYER_VITALS = BUILDER.comment("Show health and hunger below online player names.")
            .define("playerVitals", false);
        REAL_TIME_PLAYERS = BUILDER.comment("Use real-time online-player movement.")
            .define("realTimePlayers", true);
        PLAYER_REFRESH_MS = BUILDER.comment(
            "Player refresh interval in milliseconds: 1000, 2000, 5000, 10000, or 30000."
        )
            .defineInList("playerRefreshMs", 1000, List.of(1000, 2000, 5000, 10000, 30000));
        ENTITY_REFRESH_MS = BUILDER.comment(
            "Entity refresh interval in milliseconds: 1000, 2000, 5000, 10000, or 30000."
        )
            .defineInList("entityRefreshMs", 1000, List.of(1000, 2000, 5000, 10000, 30000));
        BUILDER.pop();
        BUILDER.comment(
            "Server-side privacy locks.",
            "Data set to false is never published and visitors cannot turn it back on.",
            "Restart the server after changing these values."
        ).push("serverLocks");
        PUBLISH_INVENTORIES = BUILDER.comment("Publish the 36 inventory slots of online and offline players.")
            .define("publishInventories", true);
        PUBLISH_HELD_ITEMS = BUILDER.comment("Publish main-hand and off-hand items.")
            .define("publishHeldItems", true);
        PUBLISH_ARMOR = BUILDER.comment("Publish equipped armor.")
            .define("publishArmor", true);
        BUILDER.pop();
        BUILDER.comment("Server-side online-player movement feed.").push("movement");
        MOVEMENT_REFRESH_MS = BUILDER.comment(
            "Interval in milliseconds for writing the small players-live.json movement feed that",
            "browsers poll when BETA live updates are unavailable. 100 to 999; 0 or 1000 turns the feed off.",
            "Restart the server after changing this value."
        )
            .defineInRange("movementRefreshMs", 250, 0, 1000);
        BUILDER.pop();
        BUILDER.comment("Server-side entity settings.").push("entities");
        UNLOADED_ENTITY_LIMIT = BUILDER.comment(
            "Maximum remembered entities in unloaded chunks per world, kept across restarts.",
            "The least recently seen are dropped first. 0 disables remembering."
        )
            .defineInRange("unloadedEntityLimit", 256, 0, 4096);
        EXCLUDED_TYPES = BUILDER.comment(
            "Entity types never published, as exact ids or namespace wildcards.",
            "Example: [\"adpother:purified_air\", \"somemod:*\"]"
        )
            .defineListAllowEmpty("excludedTypes", List.of(), String.class::isInstance);
        REQUIRE_MODEL = BUILDER.comment(
            "Publish only entity types the map can draw with a bundled model, after modelAliases."
        )
            .define("requireModel", false);
        MODEL_ALIASES = BUILDER.comment(
            "Draw modded entity types with a bundled model: \"type=model\" or \"type=model;texture\".",
            "Without a texture the type's own entity/<path>/<path> texture is tried, then the model's.",
            "Example: [\"vinery:mule=minecraft:mule\", \"biomesoplenty:boat=minecraft:boat;biomesoplenty:entity/boat/fir\"]",
            "Malformed entries are skipped with a warning. Restart the server after changing aliases."
        )
            .defineListAllowEmpty("modelAliases", List.of(), String.class::isInstance);
        BUILDER.pop();
        BUILDER.comment("GeckoLib entity models published from geo/**/*.geo.json resources.").push("geckolib");
        GEO_MODELS = BUILDER.comment(
            "Entity type to geo model and optional texture, overriding the conventional guess",
            "<ns>:geo/<path>.geo.json or <ns>:geo/entity/<path>.geo.json with <ns>:textures/entity/<path>.png.",
            "Format: \"<entity>=<ns>:geo/<file>.geo.json[,<ns>:textures/<file>.png]\". Malformed entries are skipped."
        )
            .defineListAllowEmpty(List.of("geoModels"), List::of, entry -> entry instanceof String);
        BUILDER.pop();
        BUILDER.comment("Optional integration with BlueMap3D's Create contraptions.").push("bluemap3d");
        BLUEMAP3D_ATTACHMENTS = BUILDER.comment(
            "Publish which Create contraption an entity or player rides or carries, so browsers with",
            "BlueMap3D draw them moving together. Has no effect without Create."
        )
            .define("publishAttachments", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    private BlueMapPlayerModelsConfig() {
    }

    static boolean publishInventories() {
        return PUBLISH_INVENTORIES.get();
    }

    static boolean publishHeldItems() {
        return PUBLISH_HELD_ITEMS.get();
    }

    static boolean publishArmor() {
        return PUBLISH_ARMOR.get();
    }

    /** Movement feed interval in milliseconds, or 0 when the feed is off. */
    static int movementRefreshMs() {
        int interval = MOVEMENT_REFRESH_MS.get();
        return interval <= 0 || interval >= 1000 ? 0 : Math.max(100, interval);
    }

    static JsonObject browserLocks() {
        JsonObject locks = new JsonObject();
        locks.addProperty("publishInventories", PUBLISH_INVENTORIES.get());
        locks.addProperty("publishHeldItems", PUBLISH_HELD_ITEMS.get());
        locks.addProperty("publishArmor", PUBLISH_ARMOR.get());
        return locks;
    }

    static JsonObject browserDefaults() {
        JsonObject defaults = new JsonObject();
        defaults.addProperty("playerModels", PLAYER_MODELS.get());
        defaults.addProperty("animatePlayers", ANIMATE_PLAYERS.get());
        defaults.addProperty("armor", ARMOR.get());
        defaults.addProperty("offlinePlayers", OFFLINE_PLAYERS.get());
        defaults.addProperty("entities", ENTITIES.get());
        defaults.addProperty("unloadedEntities", UNLOADED_ENTITIES.get());
        defaults.addProperty("labels", LABELS.get());
        defaults.addProperty("playerVitals", PLAYER_VITALS.get());
        defaults.addProperty("realTimePlayers", REAL_TIME_PLAYERS.get());
        defaults.addProperty("playerRefreshMs", PLAYER_REFRESH_MS.get());
        defaults.addProperty("entityRefreshMs", ENTITY_REFRESH_MS.get());
        return defaults;
    }

    static List<? extends String> geoModels() {
        return GEO_MODELS.get();
    }

    static int unloadedEntityLimit() {
        return UNLOADED_ENTITY_LIMIT.get();
    }

    static List<? extends String> excludedEntityTypes() {
        return EXCLUDED_TYPES.get();
    }

    static boolean requireEntityModel() {
        return REQUIRE_MODEL.get();
    }

    static List<? extends String> entityModelAliases() {
        return MODEL_ALIASES.get();
    }

    static boolean publishAttachments() {
        return BLUEMAP3D_ATTACHMENTS.get();
    }
}
