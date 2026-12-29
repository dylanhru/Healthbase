## Test results

**4156 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (957/1059) | 75% |
| `core.analysis` | 97% (3928/4061) | 86% |
| `core.training` | 96% (636/662) | 81% |
| `data` | 91% (1796/1976) | 77% |
| **core and data** | **94%** (7317/7758) | **82%** |

Not counted: about 17140 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 29% of all app code.
