const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");

global.__BPM_TEST__ = true;
const source = fs.readFileSync("src/main/resources/web/player-models.js", "utf8");
vm.runInThisContext(source);
assert.doesNotMatch(source, /playerheads\/|minecraft\/assets\/|pending/);
assert.match(source, /realtimeRetryMs = Math\.min\(realtimeRetryMs \* 2, 60000\)/);
assert.doesNotMatch(source, /if \(wasConnected\) retryRealtime\(token\);/);
assert.doesNotMatch(source, /new window\.WebSocket/);
assert.match(source, /vitals\.setAttribute\("role", "img"\)/);

const {
    advanceWalkAnimation,
    armorTextureKey,
    attachedPose,
    boxRegions,
    defaultFaceUv,
    entityFamily,
    entityModelAliases,
    entityModelKeys,
    entityTextureKeys,
    firstAnimationFrame,
    geoModelGeometry,
    geoModelKeys,
    grayscaleRgba,
    horizontalSpeed,
    inventoryOrder,
    interpolationSpeed,
    itemVisualKey,
    mapAssetUrl,
    mergePlayerMotion,
    quaternionYaw,
    validAttachment,
    minecraftSkinUrl,
    modelOverrideMatches,
    movementFeedAccepted,
    movementFeedUrl,
    movementInterval,
    movementPollDelay,
    normalizeResourceId,
    normalizeInterval,
    playerAnimationPose,
    playerDataUrl,
    playerLiveUrl,
    playerLocks,
    playerSettings,
    playerVitals,
    playerVitalsText,
    resolveTextureReference,
    sampledHorizontalSpeed,
    syncSlotNodes,
    splitId,
    stripLockedItems,
    visibleEntities
} = global.__BPM_TEST_API__;
assert.deepEqual(boxRegions(16, 16, 8, 12, 4), [
    [28, 20, 4, 12],
    [16, 20, 4, 12],
    [20, 16, 8, 4],
    [28, 16, 8, 4],
    [20, 20, 8, 12],
    [32, 20, 8, 12]
]);
assert.deepEqual(inventoryOrder(Array.from({length: 36}, (_, index) => index)).map(slot => slot.index), [
    9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26,
    27, 28, 29, 30, 31, 32, 33, 34, 35, 0, 1, 2, 3, 4, 5, 6, 7, 8
]);
assert.equal(
    playerDataUrl({mapDataRoot: "maps/world", dataUrl: "old/"}),
    "maps/world/assets/bluemap-player-models/players.json"
);
assert.equal(
    playerDataUrl({dataUrl: "maps/world/"}),
    "maps/world/assets/bluemap-player-models/players.json"
);
assert.equal(
    playerLiveUrl("http://example.test/maps/world", "world", 7),
    "http://example.test/bluemap-player-models/live?mapId=world&after=7"
);
assert.equal(
    playerLiveUrl("https://example.test:8443/maps/world", "world 2", 9),
    "https://example.test:8443/bluemap-player-models/live?mapId=world+2&after=9"
);
assert.equal(
    movementFeedUrl({mapDataRoot: "maps/world/"}),
    "maps/world/assets/bluemap-player-models/players-live.json"
);
assert.equal(movementFeedUrl({}), undefined);
assert.deepEqual([0, 99, 100, 250, 999.4, 1000, "x", null].map(movementInterval), [0, 0, 100, 250, 999, 0, 0, 0]);
const feed = {mapId: "w", updatedAt: 500, players: []};
assert.equal(movementFeedAccepted(feed, "w", 499), true);
assert.equal(movementFeedAccepted(feed, "w", 500), false);
assert.equal(movementFeedAccepted(feed, "other", 0), false);
assert.equal(movementFeedAccepted({...feed, players: null}, "w", 0), false);
assert.equal(movementFeedAccepted({...feed, updatedAt: "x"}, "w", 0), false);
assert.equal(movementPollDelay(250, 0, false), 250);
assert.equal(movementPollDelay(250, 0, true), 1000);
assert.equal(movementPollDelay(250, 1, false), 500);
assert.equal(movementPollDelay(250, 9, false), 10000);
const currentMotion = {
    x: 9,
    y: 8,
    z: 7,
    yaw: 6,
    pitch: 5,
    moving: true,
    sprinting: true,
    crouching: true,
    swinging: true,
    health: 18.5,
    maxHealth: 20,
    foodLevel: 14,
    lastSeen: 200
};
assert.deepEqual(
    mergePlayerMotion(currentMotion, {
        x: 1,
        y: 2,
        z: 3,
        yaw: 4,
        pitch: 5,
        moving: false,
        crouching: false,
        lastSeen: 100,
        inventory: ["new"]
    }, 200),
    {...currentMotion, inventory: ["new"]}
);
assert.deepEqual(
    mergePlayerMotion(currentMotion, {...currentMotion, x: 10, lastSeen: 300}, 200),
    {...currentMotion, x: 10, lastSeen: 300}
);
assert.equal(
    mapAssetUrl(
        {mapDataRoot: "custom/maps/world/"},
        "bluemap-player-models/skins/player skin.png"
    ),
    "custom/maps/world/assets/bluemap-player-models/skins/player%20skin.png"
);
assert.equal(mapAssetUrl({mapDataRoot: "maps/world"}, "../bad.png"), null);
assert.equal(
    minecraftSkinUrl("http://textures.minecraft.net/texture/abcdef"),
    null
);
assert.equal(
    minecraftSkinUrl("https://textures.minecraft.net/texture/31f477eb1a7beee6"),
    "https://textures.minecraft.net/texture/31f477eb1a7beee6"
);
assert.equal(minecraftSkinUrl("https://example.com/texture/abcdef"), null);
assert.equal(normalizeInterval(5000), 5000);
assert.equal(normalizeInterval(0), 1000);
assert.equal(playerSettings({}).realTimePlayers, true);
assert.equal(playerSettings({}).unloadedEntities, true);
assert.equal(playerSettings(null, {unloadedEntities: false}).unloadedEntities, false);
const payloadEntities = [
    {uuid: "a", type: "minecraft:cow"},
    {uuid: "b", type: "minecraft:boat", unloaded: true, lastSeen: 1},
    {uuid: "c"},
    null
];
assert.deepEqual(
    visibleEntities(payloadEntities, {unloadedEntities: true}).map(data => data.uuid),
    ["a", "b"]
);
assert.deepEqual(
    visibleEntities(payloadEntities, {unloadedEntities: false}).map(data => data.uuid),
    ["a"]
);
assert.deepEqual(visibleEntities(undefined, {unloadedEntities: true}), []);
const configuredSettings = playerSettings(
    {labels: false},
    {labels: true, realTimePlayers: false, playerRefreshMs: 5000}
);
assert.deepEqual(
    {
        labels: configuredSettings.labels,
        realTimePlayers: configuredSettings.realTimePlayers,
        playerRefreshMs: configuredSettings.playerRefreshMs
    },
    {labels: false, realTimePlayers: false, playerRefreshMs: 5000}
);
assert.deepEqual(playerLocks(undefined), {
    publishInventories: true,
    publishHeldItems: true,
    publishArmor: true
});
assert.deepEqual(playerLocks({publishInventories: false, publishArmor: "no"}), {
    publishInventories: false,
    publishHeldItems: true,
    publishArmor: true
});
assert.equal(playerSettings({armor: true}, {armor: true}, {publishArmor: false}).armor, false);
assert.equal(playerSettings({armor: true}, {}, {}).armor, true);
const itemPlayer = {uuid: "u", inventory: [1], mainHand: {id: "a"}, offHand: {id: "b"}, armor: [1]};
assert.equal(stripLockedItems(itemPlayer, playerLocks({})), itemPlayer);
assert.deepEqual(
    stripLockedItems(itemPlayer, playerLocks({publishInventories: false, publishArmor: false})),
    {uuid: "u", mainHand: {id: "a"}, offHand: {id: "b"}}
);
assert.deepEqual(
    stripLockedItems(itemPlayer, playerLocks({publishHeldItems: false})),
    {uuid: "u", inventory: [1], armor: [1]}
);
assert.equal(interpolationSpeed(10, 1000), 0.01);
assert.equal(interpolationSpeed(2, 1000), 0.002);
assert.equal(interpolationSpeed(-1, 1000), 0);
assert.equal(interpolationSpeed(10, 0), 10);
assert.equal(
    horizontalSpeed({x: 0, y: 0, z: 0}, {x: 0, y: 10, z: 0}, 1000),
    0
);
assert.equal(
    horizontalSpeed({x: 0, y: 0, z: 0}, {x: 3, y: 10, z: 4}, 1000),
    0.005
);
assert.equal(
    sampledHorizontalSpeed(0.5, {x: 3, z: 4}, {x: 3, z: 4}, 1000, false),
    0.5
);
assert.equal(
    sampledHorizontalSpeed(0.5, {x: 3, z: 4}, {x: 3, z: 4}, 1000, true),
    0
);
const splitWalkState = {
    walkPosition: 0,
    walkPreviousAmount: 0,
    walkAmount: 0,
    walkTickMs: 0
};
advanceWalkAnimation(splitWalkState, 1, 25, true);
advanceWalkAnimation(splitWalkState, 1, 25, true);
assert.equal(splitWalkState.walkAmount, 0.4);
assert.equal(splitWalkState.walkPosition, 0.4);
const longWalkState = {
    walkPosition: 0,
    walkPreviousAmount: 0,
    walkAmount: 0,
    walkTickMs: 0
};
advanceWalkAnimation(longWalkState, 1, 100, true);
assert.ok(Math.abs(longWalkState.walkAmount - 0.64) < 1e-12);
assert.ok(Math.abs(longWalkState.walkPosition - 1.04) < 1e-12);
advanceWalkAnimation(longWalkState, 1, 16, false);
assert.equal(longWalkState.walkAmount, 0);
assert.equal(longWalkState.walkPreviousAmount, 0);
assert.equal(longWalkState.walkTickMs, 0);
const walkPose = playerAnimationPose(
    0,
    0.5,
    0,
    {online: true, moving: true},
    true
);
const runPose = playerAnimationPose(
    0,
    1,
    0,
    {online: true, moving: true, sprinting: true},
    true
);
assert.equal(walkPose.running, false);
assert.equal(runPose.running, true);
assert.equal(walkPose.rightArmX, -0.5);
assert.equal(walkPose.rightLegX, 0.7);
assert.equal(runPose.rightArmX, -1);
assert.equal(runPose.rightLegX, 1.4);
const sitPose = playerAnimationPose(1, 1, 0, {online: true, moving: true, sitting: true}, true);
assert.equal(sitPose.animated, false);
assert.equal(sitPose.rightLegX, -1.4137167);
assert.equal(sitPose.leftLegX, -1.4137167);
assert.equal(sitPose.rightLegRoll, -Math.PI / 10);
assert.equal(sitPose.leftLegRoll, Math.PI / 10);
assert.equal(sitPose.rightArmX, -Math.PI / 5);
assert.equal(walkPose.rightLegRoll, 0);
assert.deepEqual(
    mergePlayerMotion({x: 1, lastSeen: 20, mount: {id: "boat"}}, {x: 0, lastSeen: 10}, 20),
    {x: 1, lastSeen: 20, mount: {id: "boat"}}
);
const crouchPose = playerAnimationPose(
    0,
    0,
    0,
    {online: true, crouching: true},
    true
);
assert.equal(crouchPose.modelY, 0);
assert.equal(crouchPose.headY, 1.575 - 4.2 * 0.05625);
assert.equal(crouchPose.bodyY, 1.35 - 3.2 * 0.05625);
assert.equal(crouchPose.rightLegY, 0.675 - 0.2 * 0.05625);
assert.equal(crouchPose.rightLegZ, -4 * 0.05625);
assert.equal(crouchPose.bodyX, 0.5);
assert.equal(crouchPose.rightArmX, 0.4);
assert.equal(crouchPose.leftArmX, 0.4);
assert.equal(crouchPose.rightLegX, 0);
assert.equal(Math.abs(crouchPose.leftLegX), 0);
assert.equal(
    playerAnimationPose(0, 0, 0, {online: true, crouching: true}, false).bodyX,
    0
);
assert.equal(
    playerAnimationPose(
        0,
        0,
        0,
        {online: true, swinging: true, leftHanded: false},
        true
    ).rightArmX,
    -1.05
);
assert.equal(
    playerAnimationPose(
        0,
        0,
        0,
        {online: true, swinging: true, leftHanded: true},
        true
    ).leftArmX,
    -1.05
);
assert.equal(
    playerVitalsText({
        online: true,
        health: 18.5,
        maxHealth: 20,
        foodLevel: 14
    }),
    "Health 18.5/20 · Hunger 14/20"
);
assert.deepEqual(
    playerVitals({online: true, health: 18.5, maxHealth: 20, foodLevel: 14}),
    {
        health: "18.5/20",
        hunger: "14/20",
        label: "Health 18.5/20 · Hunger 14/20"
    }
);
assert.equal(
    playerVitalsText({online: true, health: 0, maxHealth: 20, foodLevel: 0}),
    "Health 0/20 · Hunger 0/20"
);
assert.equal(
    playerVitalsText({online: false, health: 18, maxHealth: 20, foodLevel: 14}),
    ""
);
assert.equal(playerVitalsText({online: true}), "");
assert.equal(playerVitals({online: true}), null);
assert.deepEqual(splitId("minecraft:diamond_sword"), {
    namespace: "minecraft",
    path: "diamond_sword"
});
assert.equal(splitId("../bad"), null);
assert.equal(
    armorTextureKey("minecraft:golden_chestplate", 1),
    "minecraft:models/armor/gold_layer_1"
);
assert.equal(
    armorTextureKey("minecraft:diamond_leggings", 2),
    "minecraft:models/armor/diamond_layer_2"
);
assert.equal(entityFamily("minecraft:creeper"), "creeper");
assert.equal(entityFamily("minecraft:cow"), "quadruped");
assert.equal(entityFamily("minecraft:zombie"), "humanoid");
assert.equal(entityFamily("example:unknown_beast"), "generic");
assert.deepEqual(entityModelKeys("minecraft:pig"), ["minecraft:pig"]);
assert.deepEqual(entityModelKeys("minecraft:pufferfish"), [
    "minecraft:pufferfish_big"
]);
assert.deepEqual(entityModelKeys("minecraft:boat"), ["minecraft:boat/oak"]);
assert.deepEqual(entityModelKeys("minecraft:boat", "spruce"), [
    "minecraft:boat/spruce",
    "minecraft:boat/oak"
]);
assert.deepEqual(entityModelKeys("minecraft:chest_boat", "bamboo"), [
    "minecraft:chest_boat/bamboo",
    "minecraft:chest_boat/oak"
]);
assert.deepEqual(entityModelKeys("minecraft:boat", "../oak"), ["minecraft:boat/oak"]);
assert.deepEqual(entityModelKeys("minecraft:hopper_minecart"), ["minecraft:hopper_minecart"]);
assert.deepEqual(entityModelKeys("minecraft:pig", "spruce"), ["minecraft:pig"]);
assert.deepEqual(
    entityTextureKeys("minecraft:chest_boat", "cherry"),
    ["minecraft:entity/chest_boat/cherry", "minecraft:entity/chest_boat/oak"]
);
assert.deepEqual(entityTextureKeys("minecraft:boat"), ["minecraft:entity/boat/oak"]);
assert.deepEqual(
    entityTextureKeys("minecraft:hopper_minecart"),
    ["minecraft:entity/minecart"]
);
assert.deepEqual(entityModelKeys("example:unknown_beast"), ["example:unknown_beast"]);
assert.deepEqual(
    entityTextureKeys("minecraft:creeper"),
    ["minecraft:entity/creeper/creeper"]
);
assert.deepEqual(
    entityTextureKeys("minecraft:mooshroom"),
    ["minecraft:entity/cow/red_mooshroom"]
);
assert.deepEqual(
    entityTextureKeys("example:unknown_beast"),
    ["example:entity/unknown_beast/unknown_beast"]
);
const aliases = entityModelAliases({
    "vinery:mule": {model: "minecraft:mule"},
    "biomesoplenty:boat": {model: "minecraft:boat", texture: "biomesoplenty:entity/boat/fir"},
    "example:fish": {model: "minecraft:pufferfish", texture: "../bad"},
    "example:bad": {model: "not an id"},
    "Bad Type": {model: "minecraft:cow"}
});
assert.deepEqual([...aliases.keys()], ["vinery:mule", "biomesoplenty:boat", "example:fish"]);
assert.equal(entityModelAliases(null).size, 0);
assert.equal(entityModelAliases(["vinery:mule=minecraft:mule"]).size, 0);
assert.deepEqual(entityModelKeys("vinery:mule", undefined, aliases), ["minecraft:mule"]);
assert.deepEqual(entityModelKeys("example:fish", undefined, aliases), ["minecraft:pufferfish_big"]);
assert.deepEqual(entityModelKeys("minecraft:cow", undefined, aliases), ["minecraft:cow"]);
assert.deepEqual(entityTextureKeys("vinery:mule", undefined, aliases), [
    "vinery:entity/mule/mule",
    "minecraft:entity/horse/mule"
]);
assert.deepEqual(entityTextureKeys("biomesoplenty:boat", undefined, aliases), [
    "biomesoplenty:entity/boat/fir",
    "biomesoplenty:entity/boat/boat",
    "minecraft:entity/boat/oak"
]);
assert.deepEqual(entityTextureKeys("example:fish", undefined, aliases), [
    "example:entity/fish/fish",
    "minecraft:entity/fish/pufferfish"
]);
assert.deepEqual(entityTextureKeys("minecraft:cow", undefined, aliases), ["minecraft:entity/cow/cow"]);
assert.deepEqual(geoModelKeys("example:beast", {}), {
    models: ["example:beast", "example:entity/beast"],
    textures: ["example:entity/beast", "example:entity/beast/beast"]
});
assert.deepEqual(
    geoModelKeys("example:beast", {"example:beast": {model: "example:mobs/beast", texture: "example:entity/beast_red"}}),
    {
        models: ["example:mobs/beast", "example:beast", "example:entity/beast"],
        textures: ["example:entity/beast_red", "example:entity/beast", "example:entity/beast/beast"]
    }
);
assert.deepEqual(geoModelKeys("not an id", {}), {models: [], textures: []});
assert.equal(geoModelGeometry({}), null);
assert.equal(geoModelGeometry({"minecraft:geometry": [{bones: [{name: "empty"}]}]}), null);
assert.throws(() => geoModelGeometry({
    "minecraft:geometry": [{bones: [{name: "orphan", parent: "missing", cubes: [{origin: [0, 0, 0], size: [1, 1, 1]}]}]}]
}));
const geoFixture = geoModelGeometry({
    format_version: "1.12.0",
    "minecraft:geometry": [{
        description: {identifier: "geometry.fixture", texture_width: 64, texture_height: 32},
        bones: [
            {
                name: "root",
                pivot: [0, 0, 0],
                cubes: [
                    {origin: [0, 0, 0], size: [2, 4, 2], uv: [0, 0]},
                    {origin: [4, 0, 0], size: [4, 2, 2], pivot: [4, 0, 0], rotation: [0, 90, 0], uv: [16, 0]}
                ]
            },
            {
                name: "arm",
                parent: "root",
                pivot: [0, 4, 0],
                rotation: [0, 0, 90],
                cubes: [{
                    origin: [0, 4, 0],
                    size: [4, 1, 1],
                    uv: {
                        north: {uv: [8, 0], uv_size: [4, 1]},
                        up: {uv: [8, 2], uv_size: [4, 1], uv_rotation: 90}
                    }
                }]
            }
        ]
    }]
});
const geoVertices = (start, count) => Array.from({length: count}, (_, offset) => [
    ...geoFixture.positions.slice((start + offset) * 3, (start + offset) * 3 + 3),
    ...geoFixture.uvs.slice((start + offset) * 2, (start + offset) * 2 + 2)
]);
const assertGeoVertices = (actual, expected) => {
    assert.equal(actual.length, expected.length);
    actual.forEach((vertex, index) => vertex.forEach((value, axis) => assert.ok(
        Math.abs(value - expected[index][axis]) < 1e-9,
        `vertex ${index} axis ${axis}: ${value} != ${expected[index][axis]}`
    )));
};
const quadVertices = quad => [0, 1, 2, 0, 2, 3].map(index => quad[index]);
assert.equal(geoFixture.positions.length, (36 + 36 + 12) * 3);
assert.equal(geoFixture.uvs.length, (36 + 36 + 12) * 2);
assertGeoVertices(geoVertices(0, 6), quadVertices([
    [0.125, 0.25, -0.125, 0.09375, 0.9375],
    [0.125, 0.25, 0, 0.0625, 0.9375],
    [0.125, 0, 0, 0.0625, 0.8125],
    [0.125, 0, -0.125, 0.09375, 0.8125]
]));
assertGeoVertices(geoVertices(36, 1), [[0.375, 0.125, 0.25, 0.375, 0.9375]]);
assertGeoVertices(geoVertices(72, 6), quadVertices([
    [0.0625, 0, 0, 0.1875, 1],
    [0.0625, 0.25, 0, 0.125, 1],
    [0, 0.25, 0, 0.125, 0.96875],
    [0, 0, 0, 0.1875, 0.96875]
]));
assertGeoVertices(geoVertices(78, 6).map(vertex => vertex.slice(3)), quadVertices([
    [0.125, 0.9375],
    [0.125, 0.90625],
    [0.1875, 0.90625],
    [0.1875, 0.9375]
]));
assert.equal(normalizeResourceId("item/diamond_sword"), "minecraft:item/diamond_sword");
assert.equal(normalizeResourceId("example:item/hammer"), "example:item/hammer");
assert.equal(normalizeResourceId("../secret"), null);
assert.equal(
    resolveTextureReference({layer0: "#base", base: "item/apple"}, "#layer0"),
    "minecraft:item/apple"
);
assert.equal(resolveTextureReference({a: "#b", b: "#a"}, "#a"), null);
const from = [1, 2, 3];
const to = [11, 13, 15];
assert.deepEqual(defaultFaceUv(from, to, "down"), [1, 1, 11, 13]);
assert.deepEqual(defaultFaceUv(from, to, "up"), [1, 3, 11, 15]);
assert.deepEqual(defaultFaceUv(from, to, "north"), [5, 3, 15, 14]);
assert.deepEqual(defaultFaceUv(from, to, "south"), [1, 3, 11, 14]);
assert.deepEqual(defaultFaceUv(from, to, "west"), [3, 3, 15, 14]);
assert.deepEqual(defaultFaceUv(from, to, "east"), [1, 3, 13, 14]);
assert.deepEqual(firstAnimationFrame({animation: {frames: [2]}}, 16, 64), {
    repeatX: 1,
    repeatY: 0.25,
    offsetX: 0,
    offsetY: 0.25
});
assert.deepEqual(firstAnimationFrame({animation: {frames: [{index: 3}]}}, 64, 16), {
    repeatX: 0.25,
    repeatY: 1,
    offsetX: 0.75,
    offsetY: 0
});
assert.equal(firstAnimationFrame({}, 16, 64), null);
assert.deepEqual(
    [...grayscaleRgba(new Uint8ClampedArray([
        255, 0, 0, 255,
        0, 255, 0, 128,
        0, 0, 255, 0
    ]))],
    [
        54, 54, 54, 255,
        182, 182, 182, 128,
        18, 18, 18, 0
    ]
);

const sword = {
    id: "minecraft:diamond_sword",
    name: "Diamond Sword",
    count: 1,
    damage: 3,
    maxDamage: 1561,
    glint: false,
    customModelData: 0
};
assert.equal(itemVisualKey(sword), itemVisualKey({...sword, count: 2}));
assert.notEqual(itemVisualKey(sword), itemVisualKey({...sword, damage: 4}));
assert.notEqual(itemVisualKey(sword), itemVisualKey({...sword, customModelData: 7}));
assert.equal(modelOverrideMatches({damage: 0.5}, {...sword, damage: 800}), true);
assert.equal(modelOverrideMatches({broken: 1}, {...sword, damage: 1560}), true);
assert.equal(modelOverrideMatches({lefthanded: 1}, {...sword, leftHanded: true}), true);
assert.equal(modelOverrideMatches({firework: 1}, {...sword, firework: true}), true);
assert.equal(modelOverrideMatches({brushing: 1}, {...sword, active: true}), true);
assert.equal(modelOverrideMatches({filled: 1}, {...sword, filled: true}), true);
assert.equal(modelOverrideMatches({level: 0.5}, {...sword, level: 8 / 15}), true);
assert.equal(modelOverrideMatches({angle: 0, time: 0}, sword), true);
assert.equal(modelOverrideMatches({trim_type: 0.8}, {...sword, trimType: 0.9}), true);
assert.equal(modelOverrideMatches({unknown: 1}, sword), false);

const fakeContainer = {
    children: [],
    append(node) {
        return this.insertBefore(node, null);
    },
    insertBefore(node, reference) {
        if (node.parent === this) {
            this.children.splice(this.children.indexOf(node), 1);
        }
        const index = reference ? this.children.indexOf(reference) : this.children.length;
        this.children.splice(index, 0, node);
        node.parent = this;
        return node;
    }
};
const fakeNode = () => ({
    dataset: {},
    parent: null,
    replaceWith(replacement) {
        const index = this.parent.children.indexOf(this);
        this.parent.children[index] = replacement;
        replacement.parent = this.parent;
        this.parent = null;
    },
    remove() {
        if (!this.parent) return;
        this.parent.children.splice(this.parent.children.indexOf(this), 1);
        this.parent = null;
    }
});
let createdSlots = 0;
const createSlot = () => {
    createdSlots++;
    return fakeNode();
};
const slots = [
    {slot: "inventory:0", item: sword},
    {slot: "inventory:1", item: {...sword, id: "minecraft:apple", name: "Apple"}}
];
syncSlotNodes(fakeContainer, slots, createSlot);
const originalSlots = [...fakeContainer.children];
syncSlotNodes(fakeContainer, slots.map(slot => ({...slot, update: node => node.stable = true})), createSlot);
assert.equal(createdSlots, 2);
assert.equal(fakeContainer.children[0], originalSlots[0]);
assert.equal(fakeContainer.children[1], originalSlots[1]);
assert.equal(fakeContainer.children[0].stable, true);
syncSlotNodes(fakeContainer, [
    slots[0],
    {...slots[1], item: {...slots[1].item, count: 2}}
], createSlot);
assert.equal(createdSlots, 2);
assert.equal(fakeContainer.children[0], originalSlots[0]);
assert.equal(fakeContainer.children[1], originalSlots[1]);

const entityModels = JSON.parse(fs.readFileSync(
    "build/generated/entity-models/web/entity-models.json",
    "utf8"
));
assert.equal(entityModels.format, 1);
assert.equal(entityModels.minecraft, "1.20.1");
for (const id of [
    "minecraft:bee",
    "minecraft:chicken",
    "minecraft:cow",
    "minecraft:pig",
    "minecraft:boat/oak",
    "minecraft:chest_boat/bamboo",
    "minecraft:minecart",
    "minecraft:hopper_minecart"
]) {
    const model = entityModels.models[id];
    assert.ok(model, `Missing generated ${id} model`);
    assert.ok(model.positions.length > 0, `Empty generated ${id} model`);
    assert.equal(model.positions.length % 9, 0);
    assert.equal(model.uvs.length, model.positions.length / 3 * 2);
    assert.ok(model.positions.every(Number.isFinite));
    assert.ok(model.uvs.every(Number.isFinite));
}
assert.notDeepEqual(
    entityModels.models["minecraft:pig"].positions,
    entityModels.models["minecraft:cow"].positions
);
assert.equal(entityModels.models["minecraft:boat"], undefined);
assert.equal(entityModels.models["minecraft:ender_dragon"], undefined);
assert.equal(entityModels.models["minecraft:slime"], undefined);
const axisRange = (positions, axis) => {
    const values = positions.filter((_, index) => index % 3 === axis);
    return [Math.min(...values), Math.max(...values)];
};
const [minecartBottom, minecartTop] = axisRange(
    entityModels.models["minecraft:minecart"].positions, 1
);
assert.ok(minecartBottom > 0 && minecartBottom < 0.1);
assert.ok(minecartTop > 0.6 && minecartTop < 0.75);
const [boatBottom, boatTop] = axisRange(entityModels.models["minecraft:boat/oak"].positions, 1);
assert.ok(boatBottom > -0.2 && boatTop < 1);
const ghastPositions = entityModels.models["minecraft:ghast"].positions;
assert.ok(Math.max(...ghastPositions) - Math.min(...ghastPositions) > 4);

const near = (actual, expected, label) =>
    assert.ok(Math.abs(actual - expected) < 1e-9, `${label}: ${actual} != ${expected}`);
const attachment = {id: "create_contraptions/minecraft/overworld/a", offset: [0, 1, 2], yaw: 90};
assert.equal(validAttachment(attachment), true);
assert.equal(validAttachment({...attachment, offset: [0, 1]}), false);
assert.equal(validAttachment({...attachment, yaw: null}), false);
assert.equal(validAttachment(null), false);
const unrotated = attachedPose({position: [10.5, 64.5, -3.5], quaternion: [0, 0, 0, 1]}, attachment);
near(unrotated.x, 10.5, "unrotated x");
near(unrotated.y, 65.5, "unrotated y");
near(unrotated.z, -1.5, "unrotated z");
near(unrotated.yaw, 90, "unrotated yaw");
const half = Math.SQRT1_2;
const turnedQuaternion = [0, half, 0, half];
near(quaternionYaw(turnedQuaternion), -90, "turned object yaw");
const turned = attachedPose({position: [10.5, 64.5, -3.5], quaternion: turnedQuaternion}, attachment);
near(turned.x, 12.5, "turned x");
near(turned.y, 65.5, "turned y");
near(turned.z, -3.5, "turned z");
near(turned.yaw, 0, "turned yaw");
const pitchedQuaternion = [half, 0, 0, half];
near(quaternionYaw(pitchedQuaternion), 0, "vertical +Z falls back to +X");
const pitched = attachedPose({position: [0, 0, 0], quaternion: pitchedQuaternion}, attachment);
near(pitched.x, 0, "pitched x");
near(pitched.y, -2, "pitched y");
near(pitched.z, 1, "pitched z");
assert.deepEqual(
    mergePlayerMotion({x: 1, lastSeen: 20}, {x: 0, lastSeen: 10, attachment}, 20),
    {x: 1, lastSeen: 20, attachment: null}
);
assert.deepEqual(
    mergePlayerMotion({x: 1, lastSeen: 20, attachment}, {x: 0, lastSeen: 10}, 20),
    {x: 1, lastSeen: 20, attachment}
);

console.log("player-models self-check passed");
