## Test results

**2318 tests passed, 0 failed** (JVM unit and pipeline tests).

## Coverage of the code the JVM tests can run

| Package | Lines covered | Branches covered |
| --- | ---: | ---: |
| `core` | 90% (856/955) | 76% |
| `core.analysis` | 96% (3527/3666) | 84% |
| `core.training` | 96% (426/442) | 77% |
| `data` | 91% (1792/1964) | 77% |
| **core and data** | **94%** (6601/7027) | **81%** |

Not counted: about 13719 lines in `ui/`, `ble/` and `sync/` need Android. The emulator test opens every
screen with demo data and fails on crashes; Bluetooth is tested with real rings. Counting those lines as
untested, the JVM tests reach about 32% of all app code.
