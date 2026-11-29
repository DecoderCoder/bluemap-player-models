package de.decode.bluemapplayermodels;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * Last known state of persistent entities per world, keyed by entity UUID.
 * Not thread-safe; owned by the server thread.
 */
final class EntityCache<T> {
    private static final Comparator<Entry<?>> MOST_RECENT = Comparator
        .comparingLong((Entry<?> entry) -> entry.lastSeen())
        .reversed()
        .thenComparing(Entry::uuid);

    private final Map<String, Map<UUID, Entry<T>>> worlds = new HashMap<>();
    private boolean changed;

    /** Records a live entity. */
    void seen(String worldId, UUID uuid, T data, long chunk, long seenAt) {
        worlds.computeIfAbsent(worldId, ignored -> new HashMap<>())
            .put(uuid, new Entry<>(uuid, data, chunk, seenAt, false));
    }

    /** Records a persisted entity whose chunk state is not known yet. */
    void restore(String worldId, UUID uuid, T data, long chunk, long lastSeen) {
        worlds.computeIfAbsent(worldId, ignored -> new HashMap<>())
            .put(uuid, new Entry<>(uuid, data, chunk, lastSeen, true));
    }

    void remove(String worldId, UUID uuid) {
        Map<UUID, Entry<T>> entries = worlds.get(worldId);
        if (entries != null && entries.remove(uuid) != null) {
            changed = true;
        }
    }

    /** Drops entries whose data matches the filter. */
    void removeIf(Predicate<T> filter) {
        Iterator<Map<UUID, Entry<T>>> iterator = worlds.values().iterator();
        while (iterator.hasNext()) {
            Map<UUID, Entry<T>> entries = iterator.next();
            if (entries.values().removeIf(entry -> filter.test(entry.data()))) {
                changed = true;
            }
            if (entries.isEmpty()) {
                iterator.remove();
            }
        }
    }

    /**
     * Drops entries without a live entity whose chunk has its entities loaded, keeps the
     * {@code limit} most recently seen remaining ones and returns them, newest first.
     */
    List<Entry<T>> unloaded(
        String worldId,
        Set<UUID> live,
        LongPredicate entitiesLoaded,
        int limit
    ) {
        Map<UUID, Entry<T>> entries = worlds.get(worldId);
        if (entries == null) {
            return List.of();
        }

        List<Entry<T>> result = new ArrayList<>();
        Iterator<Entry<T>> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            Entry<T> entry = iterator.next();
            if (live.contains(entry.uuid())) {
                continue;
            }
            if (entitiesLoaded.test(entry.chunk())) {
                iterator.remove();
                changed = true;
            } else {
                result.add(entry);
            }
        }
        result.sort(MOST_RECENT);
        while (result.size() > Math.max(0, limit)) {
            entries.remove(result.remove(result.size() - 1).uuid());
            changed = true;
        }
        for (int index = 0; index < result.size(); index++) {
            Entry<T> entry = result.get(index);
            if (!entry.unloaded()) {
                entry = new Entry<>(entry.uuid(), entry.data(), entry.chunk(), entry.lastSeen(), true);
                entries.put(entry.uuid(), entry);
                result.set(index, entry);
                changed = true;
            }
        }
        if (entries.isEmpty()) {
            worlds.remove(worldId);
        }
        return result;
    }

    /** Returns whether an entry became unloaded or was dropped since the last call. */
    boolean takeChanged() {
        boolean result = changed;
        changed = false;
        return result;
    }

    void forEach(BiConsumer<String, Entry<T>> action) {
        worlds.forEach((worldId, entries) ->
            entries.values().forEach(entry -> action.accept(worldId, entry))
        );
    }

    void clear() {
        worlds.clear();
        changed = false;
    }

    record Entry<T>(UUID uuid, T data, long chunk, long lastSeen, boolean unloaded) {}
}
