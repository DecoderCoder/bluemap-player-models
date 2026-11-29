package de.decode.bluemapplayermodels;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class EntityCacheSelfTest {
    public static void main(String[] args) {
        UUID boat = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UUID cow = UUID.randomUUID();
        EntityCache<String> cache = new EntityCache<>();

        cache.seen("world", boat, "boat", 1, 100);
        cache.seen("world", villager, "villager", 2, 100);
        require(cache.unloaded("world", Set.of(boat, villager), chunk -> true, 8).isEmpty(),
            "live entities were reported as unloaded");
        require(!cache.takeChanged(), "live updates marked the state as changed");

        var unloaded = cache.unloaded("world", Set.of(villager), chunk -> chunk != 1, 8);
        require(unloaded.size() == 1 && unloaded.get(0).data().equals("boat"), "unloaded boat is missing");
        require(unloaded.get(0).unloaded() && unloaded.get(0).lastSeen() == 100, "unloaded entry is wrong");
        require(cache.takeChanged(), "unloading did not mark the state as changed");
        require(cache.unloaded("world", Set.of(villager), chunk -> chunk != 1, 8).size() == 1,
            "unloaded boat was not kept");
        require(!cache.takeChanged(), "an unchanged unloaded entry marked the state as changed");

        require(cache.unloaded("world", Set.of(boat), chunk -> true, 8).isEmpty(),
            "gone villager was kept in a loaded chunk");
        require(cache.takeChanged(), "dropping did not mark the state as changed");
        require(entries(cache).equals(List.of("boat")), "only the boat should remain");

        cache.seen("world", villager, "villager", 2, 200);
        cache.seen("world", cow, "cow", 3, 300);
        cache.unloaded("world", Set.of(boat, villager, cow), chunk -> true, 8);
        var newest = cache.unloaded("world", Set.of(), chunk -> false, 2);
        require(newest.size() == 2
                && newest.get(0).data().equals("cow")
                && newest.get(1).data().equals("villager"),
            "least recently seen entry was not evicted first");
        require(!entries(cache).contains("boat"), "evicted entry was kept");
        require(cache.takeChanged(), "eviction did not mark the state as changed");

        cache.restore("nether", boat, "boat", 4, 50);
        require(cache.unloaded("nether", Set.of(), chunk -> false, 8).size() == 1,
            "restored entry was not published");
        require(!cache.takeChanged(), "restored entries marked the state as changed");
        require(cache.unloaded("nether", Set.of(), chunk -> true, 8).isEmpty(),
            "restored entry was kept after its entities loaded");
        require(cache.unloaded("missing", Set.of(), chunk -> false, 8).isEmpty(), "missing world is not empty");

        cache.seen("world", cow, "cow", 3, 400);
        cache.restore("nether", boat, "boat", 4, 50);
        cache.takeChanged();
        cache.removeIf(data -> data.equals("tnt"));
        require(!cache.takeChanged(), "removing nothing marked the state as changed");
        cache.removeIf(data -> data.equals("boat"));
        require(!entries(cache).contains("boat") && entries(cache).contains("cow"),
            "filtered entry was kept or another entry was dropped");
        require(cache.takeChanged(), "filtering did not mark the state as changed");

        cache.clear();
        require(entries(cache).isEmpty(), "clear kept entries");
        System.out.println("EntityCache self-test passed");
    }

    private static List<String> entries(EntityCache<String> cache) {
        List<String> result = new ArrayList<>();
        cache.forEach((worldId, entry) -> result.add(entry.data()));
        return result;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
