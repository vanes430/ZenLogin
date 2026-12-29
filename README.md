# ZenLogin

Custom Velocity login & authentication plugin for **NervasMP** (Java 25, Velocity API 4.4.1).

## Features

- **Native Configuration Dialog UI (1.21.6+)** via PacketEvents (`PlayerConfigurationEvent` hold, zero timeout, `DialogAction.CLOSE`, streaming password warning, double-confirm premium checkbox).
- **Offline UUID Consistency**: Always injects offline UUID (`OfflinePlayer:<username>`) even for premium auto-login.
- **Floodgate / Bedrock Detection**: Zero-dependency Netty attribute check (`floodgate-player`) for automatic Bedrock bypass.
- **Password Security**:
  - Selectable algorithms via **Spring Security Crypto**: `SHA-512`, `SHA-256`, `BCRYPT`, `ARGON2`.
  - Database `meta` table locks the initial `hash_algorithm` to prevent breaking existing hashes.
  - Common password blacklist (`bad-passwords.txt`) trimmed to `>= 6` characters, loaded atomically into a `volatile Set<String>`.
- **Brute-force Protection**: 3-level IP penalty (Lv1 kick, Lv2 1-minute ban, Lv3 1-hour ban) for both commands and Dialog UI.
- **IP Session Restore**: Auto-login within `ip-session-seconds` after disconnect.
- **JPremium-style Status Titles**: Sent via PacketEvents on the first `PLAY` keep-alive (500ms delay).
- **BoostedYAML Configs**: Commented `config.yml` and `messages.yml` with auto-update & sorting.

## Authentication Flow (All Branches)

```text
Player connects (PreLoginEvent)
├── IP banned (Lv2/Lv3)? ──► DENY connection with remaining ban time
├── Active accounts from same IP >= max-accounts-per-ip (default 2)?
│   └── YES ──► DENY connection (kick-max-ip)
├── Floodgate / Bedrock (Netty attr: floodgate-player)?
│   └── YES ──► Skip login & online-mode check
│               └─► Queue title "ʙᴇᴅʀᴏᴄᴋ"
│               └─► Route directly to lobby-server (PLAY)
├── Account has is_premium = 1 in SQLite?
│   ├── YES ──► forceOnlineMode() (Mojang session verification)
│   │           ├─► Mojang invalid ──► Client/Velocity rejects connection
│   │           └─► Mojang valid ──► GameProfileRequestEvent: inject Offline UUID
│   │                                └─► Queue title "ᴘʀᴇᴍɪᴜᴍ"
│   │                                └─► Route directly to lobby-server (PLAY)
│   └── NO  ──► forceOfflineMode()
│               └─► GameProfileRequestEvent: inject Offline UUID
│
PostLoginEvent (non-Bedrock, non-Premium)
├── Recent IP session (same IP within ip-session-seconds)?
│   └── YES ──► Auto-login
│               └─► Queue title "ʀᴇsᴛᴏʀᴇᴅ sᴇssɪᴏɴ"
│               └─► Route directly to lobby-server (PLAY)
└── NO ──► Client protocol check
    ├── >= 1.21.6 (protocol >= 771) AND dialog-enabled: true
    │   └── Hold inside PlayerConfigurationEvent (no timeout, no PLAY leak)
    │       ├── Registered = false ──► Register Dialog UI (password + confirm + is_premium + streaming warning)
    │       │   ├── is_premium = true ──► Premium Confirm Dialog (warning + 2nd checkbox confirm_premium)
    │       │   │   ├── Not checked ──► Back to Register Dialog with error
    │       │   │   ├── Kembali     ──► Back to Register Dialog
    │       │   │   └── Ya, Masuk   ──► Save is_premium = 1, kick to re-login via Mojang
    │       │   ├── Empty / < 6 chars / in bad-passwords.txt / == username / mismatch
    │       │   │   └── Re-show Register Dialog with error line
    │       │   ├── Keluar ──► WrapperConfigServerDisconnect(kick-disconnect)
    │       │   └── Valid  ──► Hash (locked DB algo), save account, release hold, queue "ᴄʀᴀᴄᴋᴇᴅ sᴇssɪᴏɴ"
    │       └── Registered = true  ──► Login Dialog UI (password + streaming warning)
    │           ├── Empty ──► Re-show Login Dialog with error
    │           ├── Wrong password ──► Increment IP failures (max-login-attempts)
    │           │   ├── < max  ──► Re-show Login Dialog ("Sisa X percobaan")
    │           │   └── >= max ──► Lv1: Kick | Lv2: Ban 1m | Lv3: Ban 1h
    │           ├── Keluar ──► WrapperConfigServerDisconnect(kick-disconnect)
    │           └── Valid  ──► Reset IP attempts, release hold, queue "ᴄʀᴀᴄᴋᴇᴅ sᴇssɪᴏɴ"
    └── < 1.21.6 (or dialog-enabled: false)
        └── Redirect to auth-server (limbo)
            ├── Block chat & commands except /login, /l, /register, /reg
            ├── 60s BossBar countdown + 2s chat prompt
            ├── Timeout ──► Kick (kick-timeout)
            └── Login/Register OK ──► Redirect to lobby-server, queue "ᴄʀᴀᴄᴋᴇᴅ sᴇssɪᴏɴ"

First PLAY KEEP_ALIVE from client
└── Wait 500ms ──► Send PacketEvents Title + Subtitle (Times, Subtitle, Text)
```

## Commands

- `/register <password> <confirm>` (`/reg`)
- `/login <password>` (`/l`)
- `/premium <password>` — Enable Mojang premium auto-login (with Mojang API check)
- `/cracked <newpassword>` — Disable premium mode and set a new password
- `/zenlogin reload | unregister <player>`

## Building

```bash
./gradlew spotlessApply build
```

Output jar: `build/libs/ZenLogin-1.0.0.jar` (runtime libraries downloaded automatically via Libby).
