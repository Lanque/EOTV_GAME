package ee.eotv.echoes.server.room.state;

import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.net.NetMessages;
import org.junit.Test;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RoomItemTrackerTest {
    @Test
    public void snapshotIncludesItemsRegisteredAfterInitialization() {
        ArrayList<Item> items = new ArrayList<>();
        items.add(new Item(Item.Type.SLINGSHOT, 3f, 4f));

        RoomItemTracker tracker = new RoomItemTracker(items);
        Item droppedStone = new Item(Item.Type.STONE, 7f, 8f);
        tracker.register(droppedStone);

        NetMessages.ItemState[] snapshot = tracker.snapshotActiveItems();

        assertNotNull(snapshot);
        assertEquals(2, snapshot.length);
    }

    @Test
    public void queueRemovalEmitsRemovalDeltaForRegisteredItem() {
        Item antidote = new Item(Item.Type.ANTIDOTE, 5f, 6f);
        ArrayList<Item> items = new ArrayList<>();
        items.add(antidote);

        RoomItemTracker tracker = new RoomItemTracker(items);
        tracker.queueRemoval(antidote);

        NetMessages.ItemDelta[] deltas = tracker.drainDeltas();

        assertNotNull(deltas);
        assertEquals(1, deltas.length);
        assertTrue(deltas[0].removed);
        assertEquals(NetMessages.ItemType.ANTIDOTE, deltas[0].type);
    }
}
