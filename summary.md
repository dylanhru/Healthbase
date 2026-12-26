## Test results

**2124 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (853/952) | 76% |
| `core.analysis` | 97% (2801/2900) | 87% |
| `core.training` | 96% (367/382) | 77% |
| `data` | 92% (1784/1948) | 77% |
| **core and data** | **94%** (5805/6182) | **82%** |

Not counted: about 11166 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 33% of all app code.
