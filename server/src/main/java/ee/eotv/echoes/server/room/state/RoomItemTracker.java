package ee.eotv.echoes.server.room.state;

import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.net.NetMessages;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Tracks room items for network replication.
 * Maintains stable item ids, periodic snapshots, and removal deltas.
 */
public final class RoomItemTracker {
    private final Map<Item, Integer> itemIds = new IdentityHashMap<>();
    private final Map<Integer, TrackedItem> trackedItems = new HashMap<>();
    private final Queue<NetMessages.ItemDelta> pendingItemDeltas = new ConcurrentLinkedQueue<>();
    private int nextItemId = 1;

    public RoomItemTracker(Iterable<Item> initialItems) {
        this(initialItems, null);
    }

    public RoomItemTracker(Iterable<Item> initialItems, boolean[] activeStates) {
        if (initialItems == null) {
            return;
        }
        int index = 0;
        for (Item item : initialItems) {
            boolean active = activeStates == null || index >= activeStates.length || activeStates[index];
            register(item, active);
            index++;
        }
    }

    /**
     * Registers an item if it has not been tracked yet.
     */
    public void register(Item item) {
        register(item, true);
    }

    public void register(Item item, boolean active) {
        if (item == null || itemIds.containsKey(item)) {
            return;
        }
        int id = nextItemId++;
        itemIds.put(item, id);

        TrackedItem tracked = new TrackedItem();
        tracked.id = id;
        tracked.type = item.getType();
        tracked.x = item.getPosition().x;
        tracked.y = item.getPosition().y;
        tracked.glowsInDarkness = item.glowsInDarkness();
        tracked.active = active;
        trackedItems.put(id, tracked);
    }

    /**
     * Queues a network delta that marks an item as removed.
     */
    public void queueRemoval(Item item) {
        if (item == null) {
            return;
        }
        Integer id = itemIds.get(item);
        if (id == null) {
            id = findTrackedIdByValue(item);
        }
        if (id == null) {
            return;
        }

        TrackedItem tracked = trackedItems.get(id);
        if (tracked == null || !tracked.active) {
            return;
        }
        tracked.active = false;

        NetMessages.ItemDelta delta = new NetMessages.ItemDelta();
        delta.id = tracked.id;
        delta.removed = true;
        delta.x = tracked.x;
        delta.y = tracked.y;
        delta.type = Item.toNetType(tracked.type);
        delta.glowsInDarkness = tracked.glowsInDarkness;
        pendingItemDeltas.add(delta);
    }

    /**
     * Builds a full snapshot containing currently active items.
     */
    public NetMessages.ItemState[] snapshotActiveItems() {
        ArrayList<NetMessages.ItemState> snapshot = new ArrayList<>();
        for (TrackedItem tracked : trackedItems.values()) {
            if (!tracked.active) {
                continue;
            }
            NetMessages.ItemState state = new NetMessages.ItemState();
            state.id = tracked.id;
            state.x = tracked.x;
            state.y = tracked.y;
            state.type = Item.toNetType(tracked.type);
            state.glowsInDarkness = tracked.glowsInDarkness;
            snapshot.add(state);
        }
        return snapshot.toArray(new NetMessages.ItemState[0]);
    }

    /**
     * Drains queued item deltas.
     */
    public NetMessages.ItemDelta[] drainDeltas() {
        ArrayList<NetMessages.ItemDelta> deltas = new ArrayList<>();
        NetMessages.ItemDelta delta;
        while ((delta = pendingItemDeltas.poll()) != null) {
            deltas.add(delta);
        }
        return deltas.isEmpty() ? null : deltas.toArray(new NetMessages.ItemDelta[0]);
    }

    private Integer findTrackedIdByValue(Item item) {
        for (TrackedItem tracked : trackedItems.values()) {
            if (tracked.active
                && tracked.type == item.getType()
                && Math.abs(tracked.x - item.getPosition().x) < 0.01f
                && Math.abs(tracked.y - item.getPosition().y) < 0.01f) {
                return tracked.id;
            }
        }
        return null;
    }

    private static final class TrackedItem {
        int id;
        Item.Type type;
        float x;
        float y;
        boolean glowsInDarkness;
        boolean active;
    }
}
