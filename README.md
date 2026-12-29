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
