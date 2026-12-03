# Real Paper test fixtures

- `legacy-6.3.0-inventory.b64`: UltiTools-API 6.3.0 `ItemStackUtils.serializeItems` output from Paper 1.21.11 build 132. Three slots: a named diamond sword with Sharpness III, lore, maximum damage and a persistent tag; an empty slot; and 17 diamonds.
- `legacy-1.21.11-worlds.zip.b64`: Paper 1.21.11 build 132 `WorldCreator` saves named `probe_normal` (`NORMAL`) and `probe_nether` (`NETHER`). Each world was saved and unloaded after placing a diamond block at `(0, 90, 0)`. The archive retains each original `level.dat`, `uid.dat` and the original compressed payload for chunk `(0, 0)` in a minimal `r.0.0.mca` region (all other chunk locations omitted). The unencoded archive is 11,383 bytes.

The probe uses these fixtures on a fresh Paper 26.3 server. It loads the old-layout saves through Paper only after checking that UltiWorlds refuses an unrecorded load, then verifies the same UUID and block before and after a module-managed unload and reload.
