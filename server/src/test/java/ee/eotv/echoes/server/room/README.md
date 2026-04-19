# Room Tests

This folder contains focused server-side tests for room and level-transition logic.

Current coverage:
- `GameRoomLevelCoordinatorTest` checks that level carryover keeps the intended player state.
- It verifies that `god mode` carries over to the next level.
- It verifies that `keycard` does not carry over to the next level.
- It verifies that a repaired generator creates a sanity comfort zone.

These tests are small and deterministic on purpose. They are meant to catch state-regression bugs without requiring two real players to manually reproduce them.
