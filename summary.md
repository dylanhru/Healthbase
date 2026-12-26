## Test results

**2311 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (857/956) | 76% |
| `core.analysis` | 96% (3592/3731) | 84% |
| `core.training` | 96% (426/442) | 77% |
| `data` | 91% (1796/1970) | 77% |
| **core and data** | **94%** (6671/7099) | **81%** |

Not counted: about 14232 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 31% of all app code.
