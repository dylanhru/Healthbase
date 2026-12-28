## Test results

**3653 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (955/1057) | 75% |
| `core.analysis` | 97% (3903/4036) | 86% |
| `core.training` | 96% (534/558) | 78% |
| `data` | 91% (1796/1974) | 77% |
| **core and data** | **94%** (7188/7625) | **82%** |

Not counted: about 16461 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 30% of all app code.
