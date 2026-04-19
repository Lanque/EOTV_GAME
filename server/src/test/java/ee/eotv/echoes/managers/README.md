# Manager Tests

This folder contains small logic tests for standalone gameplay systems.

Current coverage:
- `SanitySystemTest` checks that passive darkness drains sanity slowly.
- It checks that active threat from enemies causes noticeably stronger sanity pressure.
- It checks that safe zones restore sanity even when the flashlight is off.

These tests are intended as balance-regression guards. If sanity tuning changes again, update the assertions here to match the new intended behavior.
