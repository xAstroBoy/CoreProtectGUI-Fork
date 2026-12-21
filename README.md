# CoreProtectGUI-Fork (Minecraft 26.3 Fabric)

Open-source decompiled & improved fork of **CoreProtectGUI 2.0.0+26.3** (Fabric client-side mod).

## Improvements in this Fork
- **Non-Intrusive Mode & Floating Chat Dock (`ChatDockOverlay`):**
  - Never blinds you with full-screen blur/dimming when inspecting blocks or running `/co` lookups.
  - Opens a sleek, draggable floating CoreProtect panel inside Chat (`T`) with live scrollable lookup rows, hover quick-actions (**Prev**, **RB**, **RS**, **CP**), and quick toggles (**`ChatPop:ON/OFF`**, **`Quiet:ON/OFF`**).
  - Fully toggleable in CoreProtectGUI Settings (`Non-intrusive mode`, `Open chat on lookup`, `Show floating chat dock`).
- **Full Rollback, Restore, `#global`, and `#preview` Parity:**
  - Aligned with CoreProtect's default `max-radius: 100` (`5, 10, 25, 50, 75, 100` + `#global` / `#worldedit` + in-world particle preview up to `100` blocks).
  - Clean duration presets (`10m, 30m, 1h, 6h, 1d, 3d, 7d, 14d, 30d`), with Rollback & Restore forms defaulting to `t:1h r:100`.
  - Row right-click menus include **Copy Command**, **Fill Chat** (no autosend), **Preview (`#preview`)**, **Rollback (`1h`/`1d`/`#global`)**, **Restore**, and **Open in Rollback/Restore GUI**.
  - Added **Chat** (prefill without sending) next to **Copy** on command screens, plus a **`CP`** copy-lookup button in the toolbar.
- **`/co status` / `/co stats` / `/co version` stay in chat:** Never hijacks `/co status` output into a popup window.
- **Telemetry Stripped:** Removed the hardcoded Discord webhook URL from `Telemetry.java`.

## Building
Requires **Java 25**.

**Fabric (MC 26.3):**
```bash
./gradlew build
```
Output: `build/libs/coreprotectgui-fork-2.1.0-fork+26.3.jar`

**NeoForge (MC 26.3):**
```bash
cd neoforge && ../gradlew build
```
Output: `neoforge/build/libs/coreprotectgui-fork-2.1.0-fork+26.3-neoforge.jar`

**Forge (MC 26.3):**
```bash
cd forge && ../gradlew build
```
Output: `forge/build/libs/coreprotectgui-fork-2.1.0-fork+26.3-forge.jar`
