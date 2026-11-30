# DimLock (NeoForge 1.21.1)

A **100% server-side** dimension locking mod for Minecraft `1.21.1` (NeoForge). Lock or unlock any dimension permanently or for a set duration, with a live countdown HUD.

## Features
- **All Dimensions Supported:** Automatically detects all vanilla and modded dimensions on server startup (all unlocked by default).
- **Timed & Permanent Locks:** Lock a dimension forever or for a duration (`30d`, `12h`, `45m`, `1d12h`, `1w`) with automatic unlock + server-wide announcement when time expires.
- **Countdown HUD:** Displays remaining unlock time via **BossBar** (default) or **Scoreboard** sidebar.
- **Persistent Config:** Commands immediately save to `/config/dimlock.json` so locks persist across restarts.

## Installation
1. Place `dimlock-1.1.0.jar` into the server's `/mods` directory.
2. Start the server to generate `/config/dimlock.json`.

## Admin Commands (OP / Level 2+)
| Command | Description |
|---|---|
| `/dimlock list` | Lists all server dimensions and their lock status / remaining time. |
| `/dimlock lock <dimension>` | Permanently locks a dimension. |
| `/dimlock lock <dimension> <duration>` | Locks a dimension for a duration (e.g. `30d`, `12h`, `45m`). |
| `/dimlock unlock <dimension>` | Unlocks a dimension immediately. |
| `/dimlock display <bossbar\|scoreboard\|off>` | Switches the countdown HUD mode. |
| `/dimlock reload` | Reloads `/config/dimlock.json`. |

## Configuration (`/config/dimlock.json`)
```json
{
  "blockedMessage": "&c%dimension% hozircha yopiq! &7(%time%)",
  "displayMode": "bossbar",
  "dimensions": {
    "minecraft:overworld": { "locked": false, "unlockAt": 0, "totalMillis": 0 },
    "minecraft:the_nether": { "locked": false, "unlockAt": 0, "totalMillis": 0 },
    "minecraft:the_end": { "locked": true, "unlockAt": 0, "totalMillis": 0 }
  }
}
```

## Building
```bash
gradle build
```
Output JAR: `build/libs/dimlock-1.1.0.jar`
