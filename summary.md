## Test results

**2206 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (853/952) | 76% |
| `core.analysis` | 97% (3061/3164) | 87% |
| `core.training` | 97% (422/437) | 78% |
| `data` | 92% (1784/1948) | 77% |
| **core and data** | **94%** (6120/6501) | **82%** |

Not counted: about 12799 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 32% of all app code.
