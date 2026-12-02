package de.decode.bluemapplayermodels;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.mojang.authlib.properties.Property;
import com.mojang.logging.LogUtils;
import de.bluecolored.bluemap.api.AssetStorage;
import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.resource.DelegatingPackResources;
import net.minecraftforge.resource.ResourcePackLoader;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class BlueMapPlayerModelsServer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
    private static final String ASSET_ROOT = "bluemap-player-models";
    private static final String PLAYER_DATA_ASSET = ASSET_ROOT + "/players.json";
    private static final String MOVEMENT_FEED_ASSET = ASSET_ROOT + "/players-live.json";
    private static final String SKIN_ASSET_ROOT = ASSET_ROOT + "/skins";
    private static final String WEB_ASSET_VERSION = "1.3.6";
    private static final String MINECRAFT_CLIENT = "minecraft-client-1.20.1.jar";
    private static final int RESOURCE_MANIFEST_FORMAT = 1;
    private static final int MAX_SKIN_BYTES = 2_000_000;
    private static final int MAX_PROFILE_BYTES = 64_000;
    private static final int ENTITY_LIMIT = 128;
    private static final int LIVE_UPDATE_TICKS = 2;
    private static final long ENTITY_STATE_SAVE_MS = 60_000;
    private static final long SKIN_RETRY_DELAY_MS = 60_000;
    private static final long SKIN_REFRESH_MS = 24 * 60 * 60 * 1_000L;
    private static final Pattern DATA_PATH = Pattern.compile(
        "^\\s*data\\s*:\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s#]+))\\s*(?:#.*)?$"
    );
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Set<String> BAKED_ENTITY_MODELS = bakedEntityModelKeys();
    private static final Pattern PROFILE_UUID = Pattern.compile(
        "([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})"
            + "([0-9a-fA-F]{4})([0-9a-fA-F]{12})"
    );

    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    private final EntityCache<EntityData> entityCache = new EntityCache<>();
    private final AtomicBoolean publishing = new AtomicBoolean();
    private final Map<String, MovementFeed> movementFeeds = new ConcurrentHashMap<>();
    private final Set<UUID> requestedSkins = ConcurrentHashMap.newKeySet();
    private final Set<String> publishedSkins = ConcurrentHashMap.newKeySet();
    private final Set<UUID> recentSwings = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> skinAssets = new ConcurrentHashMap<>();
    private final Map<UUID, URI> skinSources = new ConcurrentHashMap<>();
    private final Map<UUID, Long> skinRetryAt = new ConcurrentHashMap<>();
    private final ExecutorService skinExecutor = daemonExecutor("bluemap-player-models-skin", 2);
    private final ExecutorService publicationExecutor = daemonExecutor("bluemap-player-models-publish", 1);

    private static volatile EntityTypeRules entityTypeRules;

    private volatile BlueMapAPI blueMap;
    private volatile long apiGeneration;
    private volatile Map<String, List<EntityData>> entitiesByWorld = Map.of();
    private volatile List<StoredEntity> storedEntities = List.of();
    private volatile Path skinRoot;
    private MinecraftServer server;
    private volatile PlayerLiveUpdates playerLiveUpdates;
    private Path stateFile;
    private int ticks;
    private boolean entityStateChanged;
    private long entityStateSavedAt;

    BlueMapPlayerModelsServer() {
        MinecraftForge.EVENT_BUS.register(this);
        BlueMapAPI.onEnable(this::enableBlueMap);
        BlueMapAPI.onDisable(api -> {
            if (blueMap == api) {
                closeLiveUpdates();
                apiGeneration++;
                blueMap = null;
                entitiesByWorld = Map.of();
                skinRoot = null;
                publishedSkins.clear();
            }
        });
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        server = event.getServer();
        stateFile = server.getWorldPath(LevelResource.ROOT)
            .resolve("data")
            .resolve(ASSET_ROOT + ".json");
        loadState();
        importStoredPlayers();
        updateOnlinePlayers();
        updateEntities();
        publish();
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        event.getServer().getPlayerList().getPlayers().forEach(player -> snapshot(player, false));
        saveState();
        entitiesByWorld = Map.of();
        closeLiveUpdates();
        server = null;
        skinExecutor.shutdownNow();
        publicationExecutor.shutdown();
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            snapshot(player, true);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            snapshot(player, false);
            recentSwings.remove(player.getUUID());
            saveState();
            publish();
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || server == null) {
            return;
        }

        server.getPlayerList().getPlayers().forEach(player -> {
            if (isSwinging(player)) {
                recentSwings.add(player.getUUID());
            }
        });
        ticks++;
        if (ticks % LIVE_UPDATE_TICKS == 0) {
            broadcastRealtimePlayers();
        }
        int movementTicks = movementFeedTicks();
        if (movementTicks > 0 && ticks % movementTicks == 0) {
            writeMovementFeeds();
        }
        if (ticks % 20 != 0) {
            return;
        }

        updateOnlinePlayers();
        recentSwings.clear();
        updateEntities();
        publish();
    }

    private void enableBlueMap(BlueMapAPI api) {
        try {
            Path root = api.getWebApp().getWebRoot();
            String script = writeConfiguredScript(root.resolve(ASSET_ROOT));
            String style = "player-models-" + WEB_ASSET_VERSION + ".css";
            String entityModels = "entity-models-" + WEB_ASSET_VERSION + ".json";
            copyResource("/web/player-models.css", root.resolve(ASSET_ROOT).resolve(style));
            copyResource("/web/entity-models.json", root.resolve(ASSET_ROOT).resolve(entityModels));
            publishClientResources(root.resolve(ASSET_ROOT));
            api.getWebApp().registerScript(ASSET_ROOT + "/" + script);
            api.getWebApp().registerStyle(ASSET_ROOT + "/" + style);
            skinRoot = Files.createDirectories(root.resolve(ASSET_ROOT).resolve("skins"));
            apiGeneration++;
            publishedSkins.clear();
            skinRetryAt.clear();
            movementFeeds.clear();
            blueMap = api;
            installLiveUpdates(api);
            importStoredPlayers();
            publish();
            LOGGER.info("BlueMap Player Models {} web assets installed", WEB_ASSET_VERSION);
        } catch (IOException exception) {
            LOGGER.error("Failed to install BlueMap Player Models web assets", exception);
        }
    }

    private static String writeConfiguredScript(Path root) throws IOException {
        Files.createDirectories(root);
        String source;
        try (InputStream input =
                 BlueMapPlayerModelsServer.class.getResourceAsStream("/web/player-models.js")) {
            if (input == null) {
                throw new IOException("Missing bundled resource /web/player-models.js");
            }
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonObject geoModels = GeckoLibModels.browserMappings();
        String script = "window.__blueMapPlayerModelsDefaults = "
            + GSON.toJson(BlueMapPlayerModelsConfig.browserDefaults()) + ";\n"
            + "window.__blueMapPlayerModelsLocks = "
            + GSON.toJson(BlueMapPlayerModelsConfig.browserLocks()) + ";\n"
            + "window.__blueMapPlayerModelsMovementMs = "
            + BlueMapPlayerModelsConfig.movementRefreshMs() + ";\n"
            + entityAliasScript()
            + (geoModels.size() == 0
                ? ""
                : "window.__blueMapPlayerModelsGeoModels = " + GSON.toJson(geoModels) + ";\n")
            + source;
        byte[] content = script.getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(sha256().digest(content), 0, 8);
        String fileName = "player-models-" + WEB_ASSET_VERSION + "-" + hash + ".js";
        Files.write(root.resolve(fileName), content);
        return fileName;
    }

    private static void copyResource(String resource, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try (InputStream input = BlueMapPlayerModelsServer.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Missing bundled resource " + resource);
            }
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void updateOnlinePlayers() {
        if (server != null) {
            server.getPlayerList().getPlayers().forEach(player -> snapshot(player, true));
        }
    }

    private void broadcastRealtimePlayers() {
        PlayerLiveUpdates liveUpdates = playerLiveUpdates;
        MinecraftServer currentServer = server;
        BlueMapAPI api = blueMap;
        if (liveUpdates == null || currentServer == null || api == null) {
            return;
        }

        Set<String> subscriptions = liveUpdates.subscribedMaps();
        if (subscriptions.isEmpty()) {
            return;
        }

        long updatedAt = System.currentTimeMillis();
        Map<String, List<LivePlayerData>> playersByWorld = livePlayersByWorld(currentServer, api);
        for (BlueMapMap map : api.getMaps()) {
            if (subscriptions.contains(map.getId())) {
                liveUpdates.publish(
                    map.getId(),
                    GSON.toJson(new LivePayload(
                        updatedAt,
                        map.getId(),
                        playersByWorld.getOrDefault(map.getWorld().getId(), List.of())
                    ))
                );
            }
        }
    }

    /** Snapshots visible online players by world id; call on the server thread. */
    private Map<String, List<LivePlayerData>> livePlayersByWorld(MinecraftServer currentServer, BlueMapAPI api) {
        Map<String, List<LivePlayerData>> playersByWorld = new HashMap<>();
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
            if (!api.getWebApp().getPlayerVisibility(player.getUUID())) {
                continue;
            }
            ContraptionAttachment attachment = attachment(player, player.getYHeadRot());
            api.getWorld(player.serverLevel()).ifPresent(world ->
                playersByWorld.computeIfAbsent(world.getId(), ignored -> new ArrayList<>()).add(
                    new LivePlayerData(
                        player.getStringUUID(),
                        player.getX(),
                        player.getY(),
                        player.getZ(),
                        player.getYHeadRot(),
                        player.getXRot(),
                        player.getDeltaMovement().horizontalDistanceSqr() > 0.0004,
                        player.isCrouching(),
                        player.isSprinting(),
                        isSwinging(player),
                        player.getHealth(),
                        player.getMaxHealth(),
                        player.getFoodData().getFoodLevel(),
                        attachment,
                        mount(player, player.getYHeadRot(), attachment),
                        sitting(player)
                    )
                )
            );
        }
        return playersByWorld;
    }

    private static int movementFeedTicks() {
        int interval = BlueMapPlayerModelsConfig.movementRefreshMs();
        return interval == 0 ? 0 : Math.max(1, Math.round(interval / 50f));
    }

    /**
     * Writes each map's players-live.json when its players changed since the last write.
     * Positions are read on the server thread; IO runs on the publication executor with at
     * most one pending write per map, so a busy executor skips ticks instead of queueing.
     */
    private void writeMovementFeeds() {
        MinecraftServer currentServer = server;
        BlueMapAPI api = blueMap;
        long generation = apiGeneration;
        if (currentServer == null || api == null) {
            return;
        }

        long updatedAt = System.currentTimeMillis();
        Map<String, List<LivePlayerData>> playersByWorld = livePlayersByWorld(currentServer, api);
        for (BlueMapMap map : api.getMaps()) {
            List<LivePlayerData> visible = playersByWorld.getOrDefault(map.getWorld().getId(), List.of());
            MovementFeed feed = movementFeeds.computeIfAbsent(map.getId(), ignored -> new MovementFeed());
            String content = GSON.toJson(visible);
            if (content.equals(feed.content) || !feed.writing.compareAndSet(false, true)) {
                continue;
            }

            byte[] json = GSON.toJson(new LivePayload(updatedAt, map.getId(), visible))
                .getBytes(StandardCharsets.UTF_8);
            AssetStorage storage = map.getAssetStorage();
            try {
                CompletableFuture.runAsync(() -> {
                    if (!isActiveApi(api, generation)) {
                        return;
                    }
                    try (OutputStream output = storage.writeAsset(MOVEMENT_FEED_ASSET)) {
                        output.write(json);
                        feed.content = content;
                    } catch (IOException exception) {
                        LOGGER.warn("Failed to write the player movement feed", exception);
                    }
                }, publicationExecutor).whenComplete((ignored, error) -> feed.writing.set(false));
            } catch (RuntimeException exception) {
                feed.writing.set(false);
            }
        }
    }

    private void installLiveUpdates(BlueMapAPI api) {
        closeLiveUpdates();
        try {
            playerLiveUpdates = PlayerLiveUpdates.install(
                api,
                api.getMaps().stream().map(BlueMapMap::getId).collect(Collectors.toSet())
            );
            LOGGER.info("BETA live updates registered on BlueMap's webserver");
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not register BETA live updates on BlueMap's webserver", exception);
        }
    }

    private void closeLiveUpdates() {
        PlayerLiveUpdates liveUpdates = playerLiveUpdates;
        playerLiveUpdates = null;
        if (liveUpdates != null) {
            try {
                liveUpdates.close();
            } catch (RuntimeException exception) {
                LOGGER.warn("Could not restore BlueMap's HTTP handler", exception);
            }
        }
    }

    private void importStoredPlayers() {
        MinecraftServer currentServer = server;
        BlueMapAPI api = blueMap;
        if (currentServer == null || api == null) {
            return;
        }

        Path directory = currentServer.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(directory)) {
            return;
        }

        int imported = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.dat")) {
            for (Path file : files) {
                try {
                    String filename = file.getFileName().toString();
                    UUID uuid = UUID.fromString(filename.substring(0, filename.length() - 4));
                    PlayerData data = storedPlayer(currentServer, api, uuid, file);
                    PlayerData previous = players.get(uuid);
                    if (data == null
                        || (previous != null
                            && (previous.online || previous.lastSeen >= data.lastSeen))) {
                        continue;
                    }
                    if (previous != null) {
                        if (data.name.equals(uuid.toString())) {
                            data.name = previous.name;
                        }
                        data.skin = previous.skin;
                        data.skinUrl = previous.skinUrl;
                        data.slim = previous.slim;
                    }
                    players.put(uuid, data);
                    imported++;
                } catch (IOException | RuntimeException exception) {
                    LOGGER.debug("Could not import offline player from {}", file, exception);
                }
            }
        } catch (IOException exception) {
            LOGGER.warn("Could not scan offline players in {}", directory, exception);
        }

        if (imported > 0) {
            saveState();
            LOGGER.info("Imported {} historical offline player(s)", imported);
        }
    }

    private static PlayerData storedPlayer(
        MinecraftServer server,
        BlueMapAPI api,
        UUID uuid,
        Path file
    ) throws IOException {
        CompoundTag tag = NbtIo.readCompressed(file.toFile());
        var position = tag.getList("Pos", Tag.TAG_DOUBLE);
        if (position.size() < 3) {
            return null;
        }

        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
        ServerLevel level = dimension == null
            ? null
            : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        String worldId = level == null
            ? null
            : api.getWorld(level).map(world -> world.getId()).orElse(null);
        if (worldId == null) {
            return null;
        }

        PlayerData data = new PlayerData();
        data.uuid = uuid.toString();
        data.name = server.getProfileCache().get(uuid)
            .map(profile -> profile.getName())
            .filter(name -> name != null && !name.isBlank())
            .orElse(data.uuid);
        data.profileName = PLAYER_NAME.matcher(data.name).matches() ? data.name : null;
        data.worldId = worldId;
        data.online = false;
        data.leftHanded = tag.getBoolean("LeftHanded");
        data.x = position.getDouble(0);
        data.y = position.getDouble(1);
        data.z = position.getDouble(2);
        if (!Double.isFinite(data.x) || !Double.isFinite(data.y) || !Double.isFinite(data.z)) {
            return null;
        }
        var rotation = tag.getList("Rotation", Tag.TAG_FLOAT);
        data.yaw = rotation.size() > 0 ? rotation.getFloat(0) : 0;
        data.pitch = rotation.size() > 1 ? rotation.getFloat(1) : 0;
        data.lastSeen = Files.getLastModifiedTime(file).toMillis();
        data.selectedSlot = Math.max(0, Math.min(8, tag.getInt("SelectedItemSlot")));

        boolean inventories = BlueMapPlayerModelsConfig.publishInventories();
        boolean heldItems = BlueMapPlayerModelsConfig.publishHeldItems();
        boolean armorItems = BlueMapPlayerModelsConfig.publishArmor();
        List<ItemData> inventory = new ArrayList<>(Collections.nCopies(36, null));
        ItemData[] armor = new ItemData[4];
        var storedInventory = tag.getList("Inventory", Tag.TAG_COMPOUND);
        for (int index = 0; index < storedInventory.size(); index++) {
            CompoundTag stored = storedInventory.getCompound(index);
            int slot = stored.getByte("Slot") & 255;
            boolean mainHandSlot = slot == data.selectedSlot;
            boolean wanted = slot < inventory.size()
                ? inventories || (heldItems && mainHandSlot)
                : slot >= 100 && slot < 104
                    ? armorItems
                    : slot == 150 && heldItems;
            if (!wanted) {
                continue;
            }
            ItemData value = storedItem(stored);
            if (slot < inventory.size()) {
                inventory.set(slot, value);
            } else if (slot >= 100 && slot < 104) {
                armor[3 - (slot - 100)] = value;
            } else if (slot == 150) {
                data.offHand = value;
            }
        }
        if (armorItems) {
            data.armor = Arrays.asList(armor);
        }
        if (heldItems) {
            data.mainHand = inventory.get(data.selectedSlot);
        }
        if (inventories) {
            data.inventory = inventory;
        }
        return data;
    }

    private static ItemData storedItem(CompoundTag tag) {
        try {
            return item(ItemStack.of(tag), null, false, false);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void updateEntities() {
        MinecraftServer currentServer = server;
        BlueMapAPI api = blueMap;
        if (currentServer == null || api == null) {
            entitiesByWorld = Map.of();
            return;
        }

        int unloadedLimit = BlueMapPlayerModelsConfig.unloadedEntityLimit();
        long now = System.currentTimeMillis();
        EntityTypeRules rules = entityTypeRules();
        entityCache.removeIf(data -> !rules.publishes(data.type));
        Set<String> mappedWorlds = api.getMaps().stream()
            .map(map -> map.getWorld().getId())
            .collect(java.util.stream.Collectors.toSet());
        Map<String, List<EntityData>> snapshot = new HashMap<>();
        for (ServerLevel level : currentServer.getAllLevels()) {
            String worldId = api.getWorld(level)
                .map(world -> world.getId())
                .orElse(null);
            if (worldId == null || !mappedWorlds.contains(worldId)) {
                continue;
            }

            List<EntityData> entities = new ArrayList<>();
            Set<UUID> cached = new HashSet<>();
            for (Entity entity : level.getAllEntities()) {
                boolean full = entities.size() >= ENTITY_LIMIT;
                if (full && unloadedLimit == 0) {
                    break;
                }
                if (entity instanceof ServerPlayer || entity.isRemoved() || !entity.isAlive()) {
                    continue;
                }
                var type = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
                if (type == null || !rules.publishes(type.toString())) {
                    continue;
                }
                boolean cacheable = unloadedLimit > 0 && persistsWhileUnloaded(entity);
                if (full && !cacheable) {
                    continue;
                }

                EntityData data = entity(entity);
                if (data == null) {
                    continue;
                }
                if (!full) {
                    entities.add(data);
                }
                if (cacheable) {
                    cached.add(entity.getUUID());
                    entityCache.seen(
                        worldId,
                        entity.getUUID(),
                        data,
                        entity.chunkPosition().toLong(),
                        now
                    );
                }
            }
            if (unloadedLimit > 0) {
                entityCache.unloaded(
                    worldId,
                    cached,
                    chunk -> entitiesLoaded(level, chunk),
                    unloadedLimit
                ).forEach(entry -> entities.add(unloadedEntity(entry.data(), entry.lastSeen())));
            }
            snapshot.put(worldId, List.copyOf(entities));
        }
        entitiesByWorld = Map.copyOf(snapshot);
        storeEntityState(unloadedLimit, now);
    }

    /** Current entity type rules, rebuilt when the {@code entities} config section changes. */
    private static EntityTypeRules entityTypeRules() {
        List<? extends String> excluded = BlueMapPlayerModelsConfig.excludedEntityTypes();
        boolean requireModel = BlueMapPlayerModelsConfig.requireEntityModel();
        List<? extends String> aliases = BlueMapPlayerModelsConfig.entityModelAliases();
        EntityTypeRules rules = entityTypeRules;
        if (rules == null || !rules.sameSource(excluded, requireModel, aliases)) {
            rules = EntityTypeRules.of(
                excluded,
                requireModel,
                aliases,
                BlueMapPlayerModelsServer::hasEntityModel,
                LOGGER::warn
            );
            entityTypeRules = rules;
        }
        return rules;
    }

    /**
     * Whether the browser can draw this resolved model key with a real model: a baked
     * layer, a baked per-variant layer such as {@code minecraft:boat/oak}, or a geo model.
     */
    private static boolean hasEntityModel(String modelKey) {
        if (BAKED_ENTITY_MODELS.contains(modelKey) || GeckoLibModels.hasGeoModel(modelKey)) {
            return true;
        }
        String variantPrefix = modelKey + "/";
        return BAKED_ENTITY_MODELS.stream().anyMatch(key -> key.startsWith(variantPrefix));
    }

    private static Set<String> bakedEntityModelKeys() {
        try (InputStream input =
                 BlueMapPlayerModelsServer.class.getResourceAsStream("/web/entity-models.json")) {
            if (input == null) {
                throw new IOException("Missing bundled resource /web/entity-models.json");
            }
            Set<String> keys = new HashSet<>();
            try (JsonReader reader = new JsonReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                reader.beginObject();
                while (reader.hasNext()) {
                    if (!reader.nextName().equals("models")) {
                        reader.skipValue();
                        continue;
                    }
                    reader.beginObject();
                    while (reader.hasNext()) {
                        keys.add(reader.nextName());
                        reader.skipValue();
                    }
                    reader.endObject();
                }
            }
            return Set.copyOf(keys);
        } catch (IOException | RuntimeException exception) {
            LOGGER.error("Failed to read bundled entity model keys", exception);
            return Set.of();
        }
    }

    private static String entityAliasScript() {
        EntityTypeRules rules = entityTypeRules();
        return rules.hasAliases()
            ? "window.__blueMapPlayerModelsAliases = " + GSON.toJson(rules.browserAliases()) + ";\n"
            : "";
    }

    /**
     * Whether an entity is saved with its chunk and not despawned by distance, mirroring the
     * conditions under which {@link Mob#checkDespawn()} discards a mob.
     */
    private static boolean persistsWhileUnloaded(Entity entity) {
        if (!entity.getType().canSerialize()) {
            return false;
        }
        if (entity instanceof Mob mob) {
            return mob.isPersistenceRequired()
                || mob.requiresCustomPersistence()
                || !mob.removeWhenFarAway(Double.MAX_VALUE);
        }
        return entity instanceof AbstractMinecart
            || entity instanceof Boat
            || entity instanceof ArmorStand
            || entity instanceof HangingEntity;
    }

    /** Whether the chunk is loaded and its entities are in the level, without loading anything. */
    private static boolean entitiesLoaded(ServerLevel level, long chunk) {
        return level.getChunkSource()
                .getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) != null
            && level.areEntitiesLoaded(chunk);
    }

    private static long entityChunk(EntityData data) {
        return ChunkPos.asLong(Mth.floor(data.x) >> 4, Mth.floor(data.z) >> 4);
    }

    private static EntityData unloadedEntity(EntityData source, long lastSeen) {
        EntityData data = new EntityData();
        data.uuid = source.uuid;
        data.type = source.type;
        data.name = source.name;
        data.customName = source.customName;
        data.x = source.x;
        data.y = source.y;
        data.z = source.z;
        data.yaw = source.yaw;
        data.pitch = source.pitch;
        data.width = source.width;
        data.height = source.height;
        data.variant = source.variant;
        data.attachment = source.attachment;
        data.mount = source.mount;
        data.unloaded = true;
        data.lastSeen = lastSeen;
        return data;
    }

    private void storeEntityState(int unloadedLimit, long now) {
        if (unloadedLimit == 0) {
            if (!storedEntities.isEmpty()) {
                entityCache.clear();
                storedEntities = List.of();
            }
            return;
        }

        List<StoredEntity> stored = new ArrayList<>();
        entityCache.forEach((worldId, entry) ->
            stored.add(new StoredEntity(worldId, entry.lastSeen(), entry.data()))
        );
        storedEntities = Collections.unmodifiableList(stored);
        entityStateChanged |= entityCache.takeChanged();
        if (entityStateChanged && now - entityStateSavedAt >= ENTITY_STATE_SAVE_MS) {
            entityStateChanged = false;
            entityStateSavedAt = now;
            saveState();
        }
    }

    private static EntityData entity(Entity entity) {
        var type = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (type == null) {
            return null;
        }

        EntityData data = new EntityData();
        data.uuid = entity.getStringUUID();
        data.type = type.toString();
        data.name = entity.getDisplayName().getString();
        data.customName = entity.hasCustomName() && entity.getCustomName() != null
            ? entity.getCustomName().getString()
            : null;
        data.x = entity.getX();
        data.y = entity.getY();
        data.z = entity.getZ();
        data.yaw = entity.getYRot();
        data.pitch = entity.getXRot();
        data.width = entity.getBbWidth();
        data.height = entity.getBbHeight();
        data.variant = entity instanceof Boat boat ? boat.getVariant().getSerializedName() : null;
        data.attachment = attachment(entity, data.yaw);
        data.mount = mount(entity, data.yaw, data.attachment);
        return data;
    }

    /**
     * The entity's pose on the entity it rides, or {@code null} when it rides nothing or
     * {@code attachment} already puts it on a BlueMap3D object. The vehicle's frame is its
     * published position and yaw.
     */
    private static ContraptionAttachment mount(Entity entity, float yaw, ContraptionAttachment attachment) {
        Entity vehicle = entity.getVehicle();
        if (vehicle == null || attachment != null) {
            return null;
        }
        return ContraptionAttachment.relativeToYaw(
            vehicle.getStringUUID(),
            new double[] {vehicle.getX(), vehicle.getY(), vehicle.getZ()},
            vehicle.getYRot(),
            entity.getX(),
            entity.getY(),
            entity.getZ(),
            yaw
        );
    }

    /** Whether the entity is drawn seated, by the rule Minecraft's own renderer uses. */
    private static boolean sitting(Entity entity) {
        Entity vehicle = entity.getVehicle();
        return vehicle != null && vehicle.shouldRiderSit();
    }

    /** The BlueMap3D contraption the entity rides or carries, if publishing attachments is on. */
    private static ContraptionAttachment attachment(Entity entity, float yaw) {
        return BlueMapPlayerModelsConfig.publishAttachments()
            ? CreateContraptions.attachment(entity, yaw)
            : null;
    }

    private void snapshot(ServerPlayer player, boolean online) {
        PlayerData previous = players.get(player.getUUID());
        PlayerData data = new PlayerData();
        data.uuid = player.getStringUUID();
        data.name = player.getDisplayName().getString();
        data.profileName = player.getGameProfile().getName();
        data.online = online;
        data.moving = online && player.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
        data.crouching = online && player.isCrouching();
        data.sprinting = online && player.isSprinting();
        data.swinging = online
            && (isSwinging(player) || recentSwings.contains(player.getUUID()));
        data.health = online ? player.getHealth() : null;
        data.maxHealth = online ? player.getMaxHealth() : null;
        data.foodLevel = online ? player.getFoodData().getFoodLevel() : null;
        data.leftHanded = player.getMainArm() == HumanoidArm.LEFT;
        data.x = player.getX();
        data.y = player.getY();
        data.z = player.getZ();
        data.yaw = player.getYHeadRot();
        data.pitch = player.getXRot();
        data.attachment = online ? attachment(player, data.yaw) : null;
        data.mount = online ? mount(player, data.yaw, data.attachment) : null;
        data.sitting = online && sitting(player);
        data.lastSeen = System.currentTimeMillis();
        data.selectedSlot = player.getInventory().selected;
        data.worldId = worldId(player, previous);

        SkinInfo skin = skinInfo(player);
        data.slim = skin.slim();
        data.skin = skinAssets.get(player.getUUID());
        data.skinUrl = skin.uri() == null
            ? previous == null ? null : previous.skinUrl
            : skin.uri().toString();

        boolean usingMainHand = player.isUsingItem()
            && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
        boolean usingOffHand = player.isUsingItem()
            && player.getUsedItemHand() == InteractionHand.OFF_HAND;
        if (BlueMapPlayerModelsConfig.publishHeldItems()) {
            data.mainHand = item(player.getMainHandItem(), player, usingMainHand, true);
            data.offHand = item(player.getOffhandItem(), player, usingOffHand, true);
        }
        if (BlueMapPlayerModelsConfig.publishArmor()) {
            data.armor = Arrays.asList(
                item(player.getItemBySlot(EquipmentSlot.HEAD), player, false, false),
                item(player.getItemBySlot(EquipmentSlot.CHEST), player, false, false),
                item(player.getItemBySlot(EquipmentSlot.LEGS), player, false, false),
                item(player.getItemBySlot(EquipmentSlot.FEET), player, false, false)
            );
        }
        if (BlueMapPlayerModelsConfig.publishInventories()) {
            data.inventory = new ArrayList<>(player.getInventory().items.size());
            for (int index = 0; index < player.getInventory().items.size(); index++) {
                data.inventory.add(item(
                    player.getInventory().items.get(index),
                    player,
                    usingMainHand && index == data.selectedSlot,
                    index == data.selectedSlot
                ));
            }
        }
        players.put(player.getUUID(), data);
        cacheSkin(player.getUUID(), data.profileName, skin.uri());
    }

    private static boolean isSwinging(ServerPlayer player) {
        // ponytail: swings cover mining and attacks; track block interactions if mining-only is required.
        return player.swinging || player.getAttackAnim(1.0F) > 0.0F;
    }

    private String worldId(ServerPlayer player, PlayerData previous) {
        BlueMapAPI api = blueMap;
        if (api != null) {
            return api.getWorld(player.serverLevel())
                .map(world -> world.getId())
                .orElse(previous == null ? null : previous.worldId);
        }
        return previous == null ? null : previous.worldId;
    }

    private static ItemData item(
        ItemStack stack,
        ServerPlayer user,
        boolean active,
        boolean held
    ) {
        if (stack.isEmpty()) {
            return null;
        }

        ItemData item = new ItemData();
        item.id = String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()));
        item.name = stack.getHoverName().getString();
        item.count = stack.getCount();
        item.damage = stack.getDamageValue();
        item.maxDamage = stack.getMaxDamage();
        item.glint = stack.hasFoil();
        item.active = active;
        item.leftHanded = user != null && user.getMainArm() == HumanoidArm.LEFT;
        item.cast = user != null
            && held
            && user.fishing != null
            && stack.is(Items.FISHING_ROD);
        item.charged = stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack);
        item.firework = stack.getItem() instanceof CrossbowItem
            && CrossbowItem.containsChargedProjectile(stack, Items.FIREWORK_ROCKET);
        item.filled = stack.is(Items.BUNDLE)
            && stack.hasTag()
            && !stack.getTag().getList("Items", Tag.TAG_COMPOUND).isEmpty();
        if (stack.is(Items.LIGHT) && stack.hasTag()) {
            CompoundTag blockState = stack.getTag().getCompound("BlockStateTag");
            try {
                item.level = Math.max(0, Math.min(15, Integer.parseInt(blockState.getString("level"))))
                    / 15.0F;
            } catch (NumberFormatException ignored) {
                item.level = 0;
            }
        }
        if (active) {
            int usedTicks = Math.max(
                0,
                stack.getUseDuration() - user.getUseItemRemainingTicks()
            );
            item.useProgress = stack.getItem() instanceof CrossbowItem
                ? usedTicks / (float) Math.max(1, CrossbowItem.getChargeDuration(stack))
                : usedTicks / 20.0F;
        }
        if (stack.hasTag()
            && stack.getTag().contains("CustomModelData", Tag.TAG_ANY_NUMERIC)) {
            item.customModelData = stack.getTag().getInt("CustomModelData");
        }
        if (stack.getItem() instanceof DyeableLeatherItem dyeable) {
            item.color = String.format("#%06x", dyeable.getColor(stack));
        }
        if (stack.getItem() instanceof ArmorItem armor) {
            item.armorTexture = armorTexture(armor, false);
            if (stack.getItem() instanceof DyeableLeatherItem) {
                item.armorOverlayTexture = armorTexture(armor, true);
            }
        }
        if (user != null) {
            ArmorTrim.getTrim(user.level().registryAccess(), stack).ifPresent(trim -> {
                item.trimType = trim.material().value().itemModelIndex();
                if (stack.getItem() instanceof ArmorItem armor) {
                    item.trimTexture = (armor.getType() == ArmorItem.Type.LEGGINGS
                        ? trim.innerTexture(armor.getMaterial())
                        : trim.outerTexture(armor.getMaterial())).toString();
                }
            });
        }
        if (stack.getItem() instanceof SpawnEggItem egg) {
            item.tints = List.of(
                String.format("#%06x", egg.getColor(0)),
                String.format("#%06x", egg.getColor(1))
            );
        } else if (stack.is(Items.POTION)
            || stack.is(Items.SPLASH_POTION)
            || stack.is(Items.LINGERING_POTION)
            || stack.is(Items.TIPPED_ARROW)) {
            item.tints = List.of(String.format("#%06x", PotionUtils.getColor(stack)));
        }
        return item;
    }

    private static String armorTexture(ArmorItem armor, boolean overlay) {
        ResourceLocation material = ResourceLocation.tryParse(armor.getMaterial().getName());
        if (material == null) {
            return null;
        }
        int layer = armor.getType() == ArmorItem.Type.LEGGINGS ? 2 : 1;
        return material.getNamespace() + ":models/armor/" + material.getPath()
            + "_layer_" + layer + (overlay ? "_overlay" : "");
    }

    private static SkinInfo skinInfo(ServerPlayer player) {
        Property property = player.getGameProfile().getProperties().get("textures").stream()
            .findFirst()
            .orElse(null);
        if (property == null) {
            return SkinInfo.EMPTY;
        }

        try {
            String json = new String(Base64.getDecoder().decode(property.getValue()), StandardCharsets.UTF_8);
            JsonObject skin = JsonParser.parseString(json).getAsJsonObject()
                .getAsJsonObject("textures")
                .getAsJsonObject("SKIN");
            URI uri = validatedSkinUri(skin.get("url").getAsString());
            boolean slim = skin.has("metadata")
                && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
            return new SkinInfo(uri, slim);
        } catch (RuntimeException exception) {
            LOGGER.debug("Invalid skin metadata for {}", player.getGameProfile().getName(), exception);
            return SkinInfo.EMPTY;
        }
    }

    private static URI validatedSkinUri(String value) {
        URI uri = URI.create(value);
        String path = uri.getRawPath();
        if (!"textures.minecraft.net".equalsIgnoreCase(uri.getHost())
            || (!"http".equalsIgnoreCase(uri.getScheme())
                && !"https".equalsIgnoreCase(uri.getScheme()))
            || path == null
            || !path.matches("/texture/[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("Unexpected Minecraft skin URL");
        }
        return URI.create("https://textures.minecraft.net" + path);
    }

    private void cacheSkin(UUID uuid, String profileName, URI uri) {
        Path root = skinRoot;
        BlueMapAPI api = blueMap;
        long generation = apiGeneration;
        if (root == null || api == null) {
            return;
        }

        Path target = root.resolve(uuid + ".png");
        long now = System.currentTimeMillis();
        boolean sourceChanged = uri != null && !uri.equals(skinSources.get(uuid));
        boolean fresh = !sourceChanged && isFreshSkin(target, now);
        String knownAsset = skinAssets.get(uuid);
        if ((fresh && knownAsset != null && isSkinPublished(api, knownAsset))
            || skinRetryAt.getOrDefault(uuid, 0L) > now
            || !requestedSkins.add(uuid)) {
            return;
        }

        CompletableFuture.runAsync(() -> {
            Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
            try {
                if (!isActiveApi(api, generation)) {
                    return;
                }
                boolean published = true;
                if (Files.isRegularFile(target) && Files.size(target) > 0) {
                    String cachedAsset = skinAssetName(uuid, target);
                    published = publishSkin(api, generation, target, cachedAsset);
                    activateSkin(api, generation, uuid, cachedAsset);
                }
                if (!fresh) {
                    BufferedImage skin = loadSkin(api, uuid, profileName, uri);
                    if (skin == null) {
                        skinRetryAt.put(uuid, System.currentTimeMillis() + SKIN_RETRY_DELAY_MS);
                        return;
                    }
                    if (!isActiveApi(api, generation)) {
                        return;
                    }
                    Files.createDirectories(target.getParent());
                    if (!ImageIO.write(skin, "png", temporary.toFile())) {
                        throw new IOException("No PNG image writer is available");
                    }
                    replaceAtomically(temporary, target);
                    if (uri != null) {
                        skinSources.put(uuid, uri);
                    }
                    String asset = skinAssetName(uuid, target);
                    published = publishSkin(api, generation, target, asset);
                    activateSkin(api, generation, uuid, asset);
                }
                if (published) {
                    skinRetryAt.remove(uuid);
                } else {
                    skinRetryAt.put(uuid, System.currentTimeMillis() + SKIN_RETRY_DELAY_MS);
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                skinRetryAt.put(uuid, System.currentTimeMillis() + SKIN_RETRY_DELAY_MS);
            } catch (IOException | RuntimeException exception) {
                skinRetryAt.put(uuid, System.currentTimeMillis() + SKIN_RETRY_DELAY_MS);
                LOGGER.warn("Failed to cache skin for {}", uuid, exception);
            } finally {
                requestedSkins.remove(uuid);
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException exception) {
                    LOGGER.debug("Failed to remove temporary skin {}", temporary, exception);
                }
            }
        }, skinExecutor);
    }

    private boolean isActiveApi(BlueMapAPI api, long generation) {
        return blueMap == api && apiGeneration == generation;
    }

    private void activateSkin(BlueMapAPI api, long generation, UUID uuid, String asset) {
        if (!isActiveApi(api, generation)) {
            return;
        }
        skinAssets.put(uuid, asset);
        PlayerData player = players.get(uuid);
        if (player != null) {
            player.skin = asset;
        }
        publish();
    }

    private static BufferedImage loadSkin(
        BlueMapAPI api,
        UUID uuid,
        String profileName,
        URI uri
    )
        throws IOException, InterruptedException {
        if (uri != null) {
            try {
                HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
                HttpResponse<InputStream> response = HTTP.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
                );
                try (InputStream input = response.body()) {
                    byte[] body = input.readNBytes(MAX_SKIN_BYTES + 1);
                    if (response.statusCode() == 200 && body.length <= MAX_SKIN_BYTES) {
                        BufferedImage image = ImageIO.read(new ByteArrayInputStream(body));
                        if (isMinecraftSkin(image)) {
                            return image;
                        }
                    }
                }
                LOGGER.debug("Invalid skin response for {}: HTTP {}", uuid, response.statusCode());
            } catch (IOException exception) {
                LOGGER.debug("Direct skin download failed for {}; trying BlueMap's provider", uuid, exception);
            }
        }

        BufferedImage image = providedSkin(api, uuid);
        if (isMinecraftSkin(image)) {
            return image;
        }

        UUID onlineUuid = resolveOnlineUuid(profileName);
        if (onlineUuid == null || onlineUuid.equals(uuid)) {
            return null;
        }
        image = providedSkin(api, onlineUuid);
        return isMinecraftSkin(image) ? image : null;
    }

    private static BufferedImage providedSkin(BlueMapAPI api, UUID uuid) {
        try {
            return api.getPlugin().getSkinProvider().load(uuid).orElse(null);
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("BlueMap's skin provider failed for {}", uuid, exception);
            return null;
        }
    }

    private static UUID resolveOnlineUuid(String profileName) throws InterruptedException {
        if (profileName == null || !PLAYER_NAME.matcher(profileName).matches()) {
            return null;
        }

        try {
            HttpRequest request = HttpRequest.newBuilder(
                    URI.create("https://api.mojang.com/users/profiles/minecraft/" + profileName)
                )
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
            HttpResponse<InputStream> response = HTTP.send(
                request,
                HttpResponse.BodyHandlers.ofInputStream()
            );
            try (InputStream input = response.body()) {
                byte[] body = input.readNBytes(MAX_PROFILE_BYTES + 1);
                if (response.statusCode() != 200 || body.length > MAX_PROFILE_BYTES) {
                    LOGGER.debug(
                        "No online Minecraft profile for {}: HTTP {}",
                        profileName,
                        response.statusCode()
                    );
                    return null;
                }
                String id = JsonParser.parseString(new String(body, StandardCharsets.UTF_8))
                    .getAsJsonObject()
                    .get("id")
                    .getAsString();
                Matcher matcher = PROFILE_UUID.matcher(id);
                if (!matcher.matches()) {
                    return null;
                }
                return UUID.fromString(String.join(
                    "-",
                    matcher.group(1),
                    matcher.group(2),
                    matcher.group(3),
                    matcher.group(4),
                    matcher.group(5)
                ));
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("Failed to resolve online Minecraft profile {}", profileName, exception);
            return null;
        }
    }

    private static boolean isMinecraftSkin(BufferedImage image) {
        return image != null
            && image.getWidth() == 64
            && (image.getHeight() == 32 || image.getHeight() == 64);
    }

    private boolean isSkinPublished(BlueMapAPI api, String asset) {
        return api.getMaps().stream()
            .allMatch(map -> isSkinPublished(map, asset));
    }

    private boolean isSkinPublished(BlueMapMap map, String asset) {
        return asset != null && publishedSkins.contains(map.getId() + ":" + asset);
    }

    private boolean publishSkin(BlueMapAPI api, long generation, Path source, String asset) {
        boolean complete = true;
        for (BlueMapMap map : api.getMaps()) {
            if (!isActiveApi(api, generation)) {
                return false;
            }
            String key = map.getId() + ":" + asset;
            if (publishedSkins.contains(key)) {
                continue;
            }
            try (InputStream input = Files.newInputStream(source);
                 OutputStream output = map.getAssetStorage().writeAsset(asset)) {
                input.transferTo(output);
            } catch (IOException exception) {
                publishedSkins.remove(key);
                complete = false;
                LOGGER.warn("Failed to publish skin {} to BlueMap map {}", asset, map.getId(), exception);
                continue;
            }
            if (!isActiveApi(api, generation)) {
                return false;
            }
            publishedSkins.add(key);
        }
        return complete;
    }

    private static String skinAssetName(UUID uuid, Path source) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source));
            String hash = HexFormat.of().formatHex(digest, 0, 8);
            // ponytail: superseded fingerprinted skins stay cached; prune if storage growth becomes measurable.
            return SKIN_ASSET_ROOT + "/" + uuid + "-" + hash + ".png";
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable", exception);
        }
    }

    private static boolean isFreshSkin(Path target, long now) {
        try {
            return Files.isRegularFile(target)
                && Files.size(target) > 0
                && Files.getLastModifiedTime(target).toMillis() > now - SKIN_REFRESH_MS;
        } catch (IOException exception) {
            return false;
        }
    }

    private static void publishClientResources(Path targetRoot) {
        try {
            List<PackResources> packs = clientResourcePacks();
            if (packs.isEmpty()) {
                LOGGER.warn("No client resource packs were available; keeping the previous resource manifest");
                return;
            }

            Path safeRoot = Files.createDirectories(targetRoot).toAbsolutePath().normalize();
            Path objectsRoot = Files.createDirectories(resolveInside(safeRoot, "resources/objects"));
            Map<String, String> models = new TreeMap<>();
            Map<String, String> textures = new TreeMap<>();
            Map<String, String> metadata = new TreeMap<>();
            Map<String, String> atlases = new TreeMap<>();
            Map<String, String> geo = new TreeMap<>();

            try (MultiPackResourceManager resources =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, packs)) {
                Map<ResourceLocation, Resource> textureResources = resources.listResources(
                    "textures",
                    id -> id.getPath().endsWith(".png")
                );
                Map<ResourceLocation, Resource> atlasResources = resources.listResources(
                    "atlases",
                    id -> id.getPath().endsWith(".json")
                );
                publishResources(
                    resources.listResources("models", id -> id.getPath().endsWith(".json")),
                    "models/",
                    ".json",
                    "json",
                    objectsRoot,
                    models
                );
                publishResources(
                    textureResources,
                    "textures/",
                    ".png",
                    "png",
                    objectsRoot,
                    textures
                );
                publishTextureMetadata(
                    resources,
                    textureResources,
                    objectsRoot,
                    metadata
                );
                publishResources(
                    atlasResources,
                    "atlases/",
                    ".json",
                    "json",
                    objectsRoot,
                    atlases
                );
                publishAtlasTextures(
                    resources,
                    atlasResources,
                    textureResources,
                    objectsRoot,
                    textures,
                    metadata
                );
                publishResources(
                    resources.listResources("geo", id -> id.getPath().endsWith(".geo.json")),
                    "geo/",
                    ".geo.json",
                    "json",
                    objectsRoot,
                    geo
                );
            }

            String generation = resourceGeneration(models, textures, metadata, atlases, geo);
            writeResourceManifest(
                safeRoot,
                new ResourceManifest(
                    RESOURCE_MANIFEST_FORMAT,
                    generation,
                    models,
                    textures,
                    metadata,
                    atlases,
                    geo.isEmpty() ? null : geo
                )
            );
            GeckoLibModels.setPublishedModels(geo.keySet());
            // ponytail: immutable orphan objects stay cached; prune if web-root growth becomes measurable.
            LOGGER.info(
                "Published client-resource manifest {} with {} model(s), {} texture(s), "
                    + "{} metadata file(s), {} atlas file(s), and {} geo model(s)",
                generation,
                models.size(),
                textures.size(),
                metadata.size(),
                atlases.size(),
                geo.size()
            );
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Failed to publish client resources; keeping the previous manifest", exception);
        }
    }

    private static void publishTextureMetadata(
        MultiPackResourceManager resources,
        Map<ResourceLocation, Resource> textures,
        Path objectsRoot,
        Map<String, String> manifestEntries
    ) throws IOException {
        Map<String, Integer> packPriorities = new HashMap<>();
        List<PackResources> packs = resources.listPacks().toList();
        for (int index = 0; index < packs.size(); index++) {
            packPriorities.put(packs.get(index).packId(), index);
        }

        for (var entry : new TreeMap<>(textures).entrySet()) {
            ResourceLocation id = entry.getKey();
            int texturePriority = packPriorities.getOrDefault(entry.getValue().sourcePackId(), 0);
            Resource metadata = null;
            for (Resource candidate : resources.getResourceStack(id.withSuffix(".mcmeta"))) {
                if (packPriorities.getOrDefault(candidate.sourcePackId(), 0) >= texturePriority) {
                    metadata = candidate;
                }
            }
            if (metadata == null) {
                continue;
            }

            String path = id.getPath();
            String key = id.getNamespace() + ":"
                + path.substring("textures/".length(), path.length() - ".png".length());
            manifestEntries.put(key, publishResourceObject(objectsRoot, metadata, "mcmeta"));
        }
    }

    private static List<PackResources> clientResourcePacks() throws IOException {
        List<PackResources> packs = new ArrayList<>();
        Path minecraftClient = findMinecraftClient();
        if (minecraftClient == null) {
            LOGGER.warn("Could not find {}; keeping the previous resource manifest", MINECRAFT_CLIENT);
            return packs;
        }
        packs.add(new FilePackResources("bpm-vanilla", minecraftClient.toFile(), true));

        List<PackResources> modPacks = ModList.get().getModFiles().stream()
            .filter(file -> file.requiredLanguageLoaders().stream()
                .noneMatch(loader -> "minecraft".equals(loader.languageName())))
            .map(ResourcePackLoader::createPackForMod)
            .map(PackResources.class::cast)
            .toList();
        if (!modPacks.isEmpty()) {
            packs.add(new DelegatingPackResources(
                "bpm-mod-resources",
                true,
                new PackMetadataSection(
                    Component.literal("Loaded mod resources"),
                    SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES)
                ),
                modPacks
            ));
        }

        Path packsFolder = FMLPaths.CONFIGDIR.get()
            .resolve("bluemap")
            .resolve("packs");
        if (Files.isDirectory(packsFolder)) {
            try (var entries = Files.list(packsFolder)) {
                entries
                    .filter(path -> Files.isDirectory(path)
                        || path.getFileName().toString()
                            .toLowerCase(java.util.Locale.ROOT)
                            .endsWith(".zip"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(path -> packs.add(Files.isDirectory(path)
                        ? new PathPackResources("bpm-pack-" + path.getFileName(), path, false)
                        : new FilePackResources("bpm-pack-" + path.getFileName(), path.toFile(), false)));
            }
        }
        return packs;
    }

    private static void publishAtlasTextures(
        MultiPackResourceManager resources,
        Map<ResourceLocation, Resource> atlases,
        Map<ResourceLocation, Resource> sourceTextures,
        Path objectsRoot,
        Map<String, String> textures,
        Map<String, String> metadata
    ) throws IOException {
        for (ResourceLocation atlasId : new TreeMap<>(atlases).keySet()) {
            for (Resource atlas : resources.getResourceStack(atlasId)) {
                JsonObject root;
                try (InputStreamReader reader =
                         new InputStreamReader(atlas.open(), StandardCharsets.UTF_8)) {
                    root = JsonParser.parseReader(reader).getAsJsonObject();
                } catch (RuntimeException exception) {
                    LOGGER.warn("Skipping malformed client atlas {}", atlasId, exception);
                    continue;
                }
                if (!root.has("sources") || !root.get("sources").isJsonArray()) {
                    continue;
                }
                int sourceIndex = 0;
                for (var sourceElement : root.getAsJsonArray("sources")) {
                    try {
                        JsonObject source = sourceElement.getAsJsonObject();
                        String type = source.get("type").getAsString();
                        if (type.startsWith("minecraft:")) {
                            type = type.substring("minecraft:".length());
                        }
                        if ("single".equals(type)) {
                            publishAtlasAlias(source, textures, metadata);
                        } else if ("paletted_permutations".equals(type)) {
                            publishPaletteTextures(
                                source,
                                sourceTextures,
                                objectsRoot,
                                textures,
                                metadata
                            );
                        }
                    } catch (RuntimeException exception) {
                        LOGGER.warn(
                            "Skipping invalid source {} in client atlas {}",
                            sourceIndex,
                            atlasId,
                            exception
                        );
                    }
                    sourceIndex++;
                }
            }
        }
    }

    private static void publishAtlasAlias(
        JsonObject source,
        Map<String, String> textures,
        Map<String, String> metadata
    ) {
        ResourceLocation resource = resourceLocation(source, "resource");
        ResourceLocation sprite = source.has("sprite")
            ? resourceLocation(source, "sprite")
            : resource;
        String object = textures.get(resource.toString());
        if (object != null) {
            textures.put(sprite.toString(), object);
            String animation = metadata.get(resource.toString());
            if (animation == null) {
                metadata.remove(sprite.toString());
            } else {
                metadata.put(sprite.toString(), animation);
            }
        }
    }

    private static void publishPaletteTextures(
        JsonObject source,
        Map<ResourceLocation, Resource> sourceTextures,
        Path objectsRoot,
        Map<String, String> textures,
        Map<String, String> metadata
    ) throws IOException {
        BufferedImage paletteKey = readTexture(
            sourceTextures,
            resourceLocation(source, "palette_key")
        );
        if (paletteKey == null) {
            return;
        }
        int width = paletteKey.getWidth();
        int height = paletteKey.getHeight();
        int[] keys = paletteKey.getRGB(0, 0, width, height, null, 0, width);

        Map<String, Map<Integer, Integer>> palettes = new TreeMap<>();
        for (var permutation : source.getAsJsonObject("permutations").entrySet()) {
            BufferedImage values = readTexture(
                sourceTextures,
                ResourceLocation.tryParse(permutation.getValue().getAsString())
            );
            if (values == null || values.getWidth() != width || values.getHeight() != height) {
                continue;
            }
            int[] colors = values.getRGB(0, 0, width, height, null, 0, width);
            Map<Integer, Integer> palette = new HashMap<>();
            for (int index = 0; index < keys.length; index++) {
                if ((keys[index] >>> 24) != 0) {
                    palette.put(keys[index] & 0x00ffffff, colors[index]);
                }
            }
            palettes.put(permutation.getKey(), palette);
        }

        for (var textureElement : source.getAsJsonArray("textures")) {
            ResourceLocation textureId = ResourceLocation.tryParse(textureElement.getAsString());
            BufferedImage input = readTexture(sourceTextures, textureId);
            if (input == null) {
                continue;
            }
            int inputWidth = input.getWidth();
            int inputHeight = input.getHeight();
            int[] pixels = input.getRGB(
                0,
                0,
                inputWidth,
                inputHeight,
                null,
                0,
                inputWidth
            );
            for (var permutation : palettes.entrySet()) {
                int[] output = pixels.clone();
                for (int index = 0; index < output.length; index++) {
                    int sourceColor = output[index];
                    int sourceAlpha = sourceColor >>> 24;
                    if (sourceAlpha == 0) {
                        continue;
                    }
                    int targetColor = permutation.getValue().getOrDefault(
                        sourceColor & 0x00ffffff,
                        0xff000000 | (sourceColor & 0x00ffffff)
                    );
                    int targetAlpha = targetColor >>> 24;
                    output[index] = ((sourceAlpha * targetAlpha / 255) << 24)
                        | (targetColor & 0x00ffffff);
                }
                BufferedImage image =
                    new BufferedImage(inputWidth, inputHeight, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, inputWidth, inputHeight, output, 0, inputWidth);
                ResourceLocation generated =
                    textureId.withSuffix("_" + permutation.getKey());
                textures.put(
                    generated.toString(),
                    publishImageObject(objectsRoot, image)
                );
                metadata.remove(generated.toString());
            }
        }
    }

    private static ResourceLocation resourceLocation(JsonObject object, String key) {
        ResourceLocation location = ResourceLocation.tryParse(object.get(key).getAsString());
        if (location == null) {
            throw new IllegalArgumentException("Invalid resource location in " + key);
        }
        return location;
    }

    private static BufferedImage readTexture(
        Map<ResourceLocation, Resource> textures,
        ResourceLocation id
    ) throws IOException {
        if (id == null) {
            return null;
        }
        Resource resource = textures.get(
            id.withPrefix("textures/").withSuffix(".png")
        );
        if (resource == null) {
            return null;
        }
        try (InputStream input = resource.open()) {
            try {
                return ImageIO.read(input);
            } catch (javax.imageio.IIOException exception) {
                LOGGER.warn("Skipping unreadable client texture {}", id, exception);
                return null;
            }
        }
    }

    private static void publishResources(
        Map<ResourceLocation, Resource> resources,
        String pathPrefix,
        String pathSuffix,
        String objectExtension,
        Path objectsRoot,
        Map<String, String> manifestEntries
    ) throws IOException {
        for (var entry : new TreeMap<>(resources).entrySet()) {
            ResourceLocation id = entry.getKey();
            String path = id.getPath();
            if (!path.startsWith(pathPrefix) || !path.endsWith(pathSuffix)) {
                continue;
            }

            String key = id.getNamespace() + ":"
                + path.substring(pathPrefix.length(), path.length() - pathSuffix.length());
            manifestEntries.put(key, publishResourceObject(objectsRoot, entry.getValue(), objectExtension));
        }
    }

    private static String publishResourceObject(
        Path objectsRoot,
        Resource resource,
        String extension
    ) throws IOException {
        try (InputStream input = resource.open()) {
            return publishResourceObject(objectsRoot, input, extension);
        }
    }

    private static String publishImageObject(
        Path objectsRoot,
        BufferedImage image
    ) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output)) {
            throw new IOException("PNG encoder is unavailable");
        }
        try (InputStream input = new ByteArrayInputStream(output.toByteArray())) {
            return publishResourceObject(objectsRoot, input, "png");
        }
    }

    private static String publishResourceObject(
        Path objectsRoot,
        InputStream input,
        String extension
    ) throws IOException {
        Path temporary = Files.createTempFile(objectsRoot, ".resource-", ".tmp");
        try {
            MessageDigest digest = sha256();
            try (DigestOutputStream output =
                     new DigestOutputStream(Files.newOutputStream(temporary), digest)) {
                input.transferTo(output);
            }

            String fileName = HexFormat.of().formatHex(digest.digest()) + "." + extension;
            Path target = resolveInside(objectsRoot, fileName);
            if (!Files.isRegularFile(target) || Files.size(target) != Files.size(temporary)) {
                replaceAtomically(temporary, target);
            }
            return "objects/" + fileName;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String resourceGeneration(
        Map<String, String> models,
        Map<String, String> textures,
        Map<String, String> metadata,
        Map<String, String> atlases,
        Map<String, String> geo
    ) throws IOException {
        MessageDigest digest = sha256();
        digest.update(("format\0" + RESOURCE_MANIFEST_FORMAT + "\0").getBytes(StandardCharsets.UTF_8));
        updateResourceDigest(digest, "models", models);
        updateResourceDigest(digest, "textures", textures);
        updateResourceDigest(digest, "metadata", metadata);
        updateResourceDigest(digest, "atlases", atlases);
        if (!geo.isEmpty()) {
            updateResourceDigest(digest, "geo", geo);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void updateResourceDigest(
        MessageDigest digest,
        String category,
        Map<String, String> resources
    ) {
        digest.update(category.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        resources.forEach((key, value) -> {
            digest.update(key.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(value.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        });
    }

    private static void writeResourceManifest(Path root, ResourceManifest manifest) throws IOException {
        Path target = resolveInside(root, "resource-manifest.json");
        Path temporary = Files.createTempFile(root, ".resource-manifest-", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(manifest), StandardCharsets.UTF_8);
            if (!Files.isRegularFile(target) || Files.mismatch(temporary, target) != -1) {
                replaceAtomically(temporary, target);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path resolveInside(Path root, String relativePath) throws IOException {
        Path target = root.resolve(relativePath).toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new IOException("Unsafe resource output path: " + relativePath);
        }
        return target;
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable", exception);
        }
    }

    private static Path findMinecraftClient() {
        Path serverRoot = Path.of("").toAbsolutePath().normalize();
        Path configuredData = configuredBlueMapData(serverRoot);
        if (configuredData != null) {
            Path configuredClient = configuredData.resolve(MINECRAFT_CLIENT);
            if (Files.isRegularFile(configuredClient)) {
                return configuredClient;
            }
        }

        Path defaultClient = serverRoot.resolve("bluemap").resolve(MINECRAFT_CLIENT);
        return Files.isRegularFile(defaultClient) ? defaultClient : null;
    }

    private static Path configuredBlueMapData(Path serverRoot) {
        Path coreConfig = serverRoot.resolve("config").resolve("bluemap").resolve("core.conf");
        if (!Files.isRegularFile(coreConfig)) {
            return null;
        }

        try {
            for (String line : Files.readAllLines(coreConfig, StandardCharsets.UTF_8)) {
                Matcher matcher = DATA_PATH.matcher(line);
                if (!matcher.matches()) {
                    continue;
                }

                String value = matcher.group(1) != null
                    ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
                if (value == null || value.contains("${")) {
                    return null;
                }
                Path configured = Path.of(value.replace("\\\\", "\\"));
                return (configured.isAbsolute() ? configured : serverRoot.resolve(configured))
                    .toAbsolutePath()
                    .normalize();
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("Could not read BlueMap data path from {}", coreConfig, exception);
        }
        return null;
    }

    private void publish() {
        BlueMapAPI api = blueMap;
        long generation = apiGeneration;
        if (api == null) {
            return;
        }
        players.forEach((uuid, player) -> cacheSkin(
            uuid,
            player.profileName == null ? player.name : player.profileName,
            null
        ));
        if (!publishing.compareAndSet(false, true)) {
            return;
        }

        List<Publication> publications = new ArrayList<>();
        for (BlueMapMap map : api.getMaps()) {
            List<PlayerData> visible = players.values().stream()
                .filter(player -> map.getWorld().getId().equals(player.worldId))
                .filter(player -> api.getWebApp().getPlayerVisibility(UUID.fromString(player.uuid)))
                .toList();
            List<EntityData> entities = entitiesByWorld.getOrDefault(map.getWorld().getId(), List.of());
            var payload = GSON.toJsonTree(
                new Payload(System.currentTimeMillis(), visible, entities)
            ).getAsJsonObject();
            var jsonPlayers = payload.getAsJsonArray("players");
            for (int index = 0; index < visible.size(); index++) {
                if (!isSkinPublished(map, visible.get(index).skin)) {
                    jsonPlayers.get(index).getAsJsonObject().remove("skin");
                }
            }
            byte[] json = GSON.toJson(payload)
                .getBytes(StandardCharsets.UTF_8);
            publications.add(new Publication(map.getAssetStorage(), json));
        }

        CompletableFuture.runAsync(() -> {
            for (Publication publication : publications) {
                if (!isActiveApi(api, generation)) {
                    return;
                }
                try (OutputStream output = publication.storage.writeAsset(PLAYER_DATA_ASSET)) {
                    output.write(publication.json);
                } catch (IOException exception) {
                    LOGGER.warn("Failed to publish player models to BlueMap", exception);
                }
            }
        }, publicationExecutor).whenComplete((ignored, error) -> {
            publishing.set(false);
            if (error != null) {
                LOGGER.warn("Failed to publish player models to BlueMap", error);
            }
            if (blueMap != null && !isActiveApi(api, generation)) {
                publish();
            }
        });
    }

    private void loadState() {
        players.clear();
        skinAssets.clear();
        entityCache.clear();
        storedEntities = List.of();
        if (stateFile == null || !Files.isRegularFile(stateFile)) {
            return;
        }

        try {
            State state = GSON.fromJson(Files.readString(stateFile), State.class);
            if (state == null) {
                return;
            }
            loadEntities(state.entities);
            if (state.players == null) {
                return;
            }
            for (PlayerData player : state.players) {
                if (player == null || player.uuid == null || player.worldId == null) {
                    continue;
                }
                UUID uuid = UUID.fromString(player.uuid);
                player.online = false;
                player.moving = false;
                player.crouching = false;
                player.sprinting = false;
                player.swinging = false;
                player.health = null;
                player.maxHealth = null;
                player.foodLevel = null;
                player.attachment = null;
                player.mount = null;
                player.sitting = false;
                applyItemLocks(player);
                String skinPrefix = SKIN_ASSET_ROOT + "/" + uuid + "-";
                if (player.skin != null
                    && player.skin.startsWith(skinPrefix)
                    && player.skin.endsWith(".png")
                    && !player.skin.contains("..")) {
                    skinAssets.put(uuid, player.skin);
                } else {
                    player.skin = null;
                }
                try {
                    player.skinUrl = player.skinUrl == null
                        ? null
                        : validatedSkinUri(player.skinUrl).toString();
                } catch (RuntimeException exception) {
                    player.skinUrl = null;
                }
                players.put(uuid, player);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.error("Failed to read {}", stateFile, exception);
        }
    }

    /** Drops item data whose publication is disabled in the server config. */
    private static void applyItemLocks(PlayerData player) {
        if (!BlueMapPlayerModelsConfig.publishInventories()) {
            player.inventory = null;
        }
        if (!BlueMapPlayerModelsConfig.publishHeldItems()) {
            player.mainHand = null;
            player.offHand = null;
        }
        if (!BlueMapPlayerModelsConfig.publishArmor()) {
            player.armor = null;
        }
    }

    private void loadEntities(JsonElement stored) {
        if (stored == null
            || !stored.isJsonArray()
            || BlueMapPlayerModelsConfig.unloadedEntityLimit() == 0) {
            return;
        }

        List<StoredEntity> restored = new ArrayList<>();
        for (JsonElement element : stored.getAsJsonArray()) {
            try {
                StoredEntity entry = GSON.fromJson(element, StoredEntity.class);
                EntityData data = entry == null ? null : entry.entity();
                if (data == null
                    || entry.worldId() == null
                    || data.uuid == null
                    || data.type == null
                    || !Double.isFinite(data.x)
                    || !Double.isFinite(data.y)
                    || !Double.isFinite(data.z)) {
                    continue;
                }
                UUID uuid = UUID.fromString(data.uuid);
                data.uuid = uuid.toString();
                data.unloaded = null;
                data.lastSeen = null;
                entityCache.restore(
                    entry.worldId(),
                    uuid,
                    data,
                    entityChunk(data),
                    entry.lastSeen()
                );
                restored.add(new StoredEntity(entry.worldId(), entry.lastSeen(), data));
            } catch (RuntimeException exception) {
                LOGGER.debug("Skipping malformed entity in {}", stateFile, exception);
            }
        }
        storedEntities = Collections.unmodifiableList(restored);
    }

    private void saveState() {
        if (stateFile == null) {
            return;
        }

        try {
            Files.createDirectories(stateFile.getParent());
            Path temporary = stateFile.resolveSibling(stateFile.getFileName() + ".tmp");
            List<StoredEntity> entities = storedEntities;
            Files.writeString(temporary, GSON.toJson(new State(
                new ArrayList<>(players.values()),
                entities.isEmpty() ? null : GSON.toJsonTree(entities)
            )));
            replaceAtomically(temporary, stateFile);
        } catch (IOException exception) {
            LOGGER.error("Failed to save {}", stateFile, exception);
        }
    }

    private static void replaceAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static ExecutorService daemonExecutor(String name, int threads) {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newFixedThreadPool(threads, task -> {
            Thread thread = new Thread(task, name + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    private record SkinInfo(URI uri, boolean slim) {
        private static final SkinInfo EMPTY = new SkinInfo(null, false);
    }

    private static final class MovementFeed {
        final AtomicBoolean writing = new AtomicBoolean();
        volatile String content;
    }

    private record Publication(AssetStorage storage, byte[] json) {}

    private record Payload(long updatedAt, List<PlayerData> players, List<EntityData> entities) {}

    private record LivePayload(long updatedAt, String mapId, List<LivePlayerData> players) {}

    private record LivePlayerData(
        String uuid,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        boolean moving,
        boolean crouching,
        boolean sprinting,
        boolean swinging,
        float health,
        float maxHealth,
        int foodLevel,
        ContraptionAttachment attachment,
        ContraptionAttachment mount,
        boolean sitting
    ) {}

    private record State(List<PlayerData> players, JsonElement entities) {}

    private record StoredEntity(String worldId, long lastSeen, EntityData entity) {}

    private record ResourceManifest(
        int format,
        String generation,
        Map<String, String> models,
        Map<String, String> textures,
        Map<String, String> metadata,
        Map<String, String> atlases,
        Map<String, String> geo
    ) {}

    private static final class PlayerData {
        String uuid;
        String name;
        transient String profileName;
        String worldId;
        String skin;
        String skinUrl;
        boolean slim;
        boolean online;
        boolean moving;
        boolean crouching;
        boolean sprinting;
        boolean swinging;
        Float health;
        Float maxHealth;
        Integer foodLevel;
        boolean leftHanded;
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        long lastSeen;
        int selectedSlot;
        ItemData mainHand;
        ItemData offHand;
        List<ItemData> armor;
        List<ItemData> inventory;
        ContraptionAttachment attachment;
        ContraptionAttachment mount;
        boolean sitting;
    }

    private static final class ItemData {
        String id;
        String name;
        String color;
        List<String> tints;
        int count;
        int damage;
        int maxDamage;
        int customModelData;
        float useProgress;
        float trimType;
        float level;
        String armorTexture;
        String armorOverlayTexture;
        String trimTexture;
        boolean glint;
        boolean active;
        boolean charged;
        boolean firework;
        boolean filled;
        boolean cast;
        boolean leftHanded;
    }

    private static final class EntityData {
        String uuid;
        String type;
        String name;
        String customName;
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        float width;
        float height;
        /** Model and texture variant the browser cannot derive from the type, such as boat wood. */
        String variant;
        ContraptionAttachment attachment;
        ContraptionAttachment mount;
        Boolean unloaded;
        Long lastSeen;
    }
}
