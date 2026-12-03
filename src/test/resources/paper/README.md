# Real Paper test fixtures

- `legacy-6.3.0-inventory.b64`: UltiTools-API 6.3.0 `ItemStackUtils.serializeItems` output from Paper 1.21.11 build 132. Three slots: a named diamond sword with Sharpness III, lore, maximum damage and a persistent tag; an empty slot; and 17 diamonds.
- `legacy-1.21.11-worlds.zip.b64`: Paper 1.21.11 build 132 `WorldCreator` saves named `probe_normal` (`NORMAL`, UUID `70509d3f-ece8-4b8a-b50b-397002ff5a9b`) and `probe_nether` (`NETHER`, UUID `11d85e2b-afee-4ce1-9a4d-3eff026f9f64`). Each world was saved and unloaded after placing a diamond block at `(0, 90, 0)`. The archive retains each original `level.dat`, `uid.dat` and the original compressed payload for chunk `(0, 0)` in a minimal `r.0.0.mca` region (all other chunk locations omitted). The unencoded archive is 11,383 bytes.

The probe stages the old-layout saves before UltiWorlds starts on a fresh Paper 26.3 server. It configures `load_worlds_on_start` for `probe_normal` only, then checks that startup loaded it and that an explicit module load imports `probe_nether` on demand. Both checks verify the migrated path, the original UUID and block, and the recorded unload/reload path.
