# Release plan 2026-12-15: outdated plugins and pack mods

Prepared while the Shogun chestplate / tougher Guardians / Void Shove deploy ran. Nothing here touched the
live server: the update check only reads (panel file list, plus Modrinth), jars were downloaded to a local
staging folder, and the pack change lives on a branch. Source of the list: `node server/deploy/update-check.mjs`
at 2026-12-15 18:41 UTC (`docs/update-check.md`), 14 plugins and 17 pack mods outdated.

## What needs a jar deploy besides the update list

Nothing new. `git log ce979ee..main` was empty when this was written. The pending deploys named in the
recent commits (market jar for the Samurai Chestplate, minibosses jar for the Guardian balance and Void
Shove, the pack push for chestplate pack c47c0bb2, a tweaks changelog entry) belong to the deploy sub.

## Recommendation in one line

Ship the **10 safe plugin updates** (ViaVersion + ViaBackwards together, AuraSkills, HuskHomes, LuckPerms,
PvPManager, Towny, VaultUnlocked, PacketEvents, Chunky) and the **14 pack mods** in one restart. Hold
**Bolt, QuickShop-Hikari, Geyser** until they ran on a test server, skip **Simple Voice Chat** (plugin is
ahead of the client mod), and hold three pack mods (**Iris, Controlify, Dungeons and Taverns**). Paper itself
has a newer stable build too, see "Paper".

How compatibility was judged. 26.3 tag: the Modrinth version lists `26.3` in `game_versions` (re-read from
the API, not assumed). Jar check: every staged jar has a `plugin.yml` or `paper-plugin.yml` that parses, with
no new hard `depend` beyond ViaBackwards on ViaVersion. Nobody booted these jars on a server: the e2e server
hung on boot earlier today (decision D440), so "tagged 26.3" means upstream says so, not that we ran it.

## Server plugins

Jars are in `.for_bepy/release-staging/2026-12-15/plugins/` (gitignored, local to the dev PC), split into
`safe/` and `review/`, each verified against the publisher's sha512 (Modrinth) or sha256 (GeyserMC) on
download. `CHECKSUMS.txt` there has full sha256 and sha512 plus the source URL of each.

| Plugin | Current | Latest | Kind | 26.3 | Risk and notes | Recommend |
| --- | --- | --- | --- | --- | --- | --- |
| ViaVersion | 5.12.0 | 5.13.0 | minor | tagged | Adds 26.4 client support, small fixes, two new opt-in config options. | Apply, with ViaBackwards |
| ViaBackwards | 5.12.0 | 5.13.0 | minor | tagged | Requires ViaVersion (hard depend), so same restart as it. | Apply, with ViaVersion |
| AuraSkills | 2.4.0 | 2.4.1 | patch | tagged | Adds 26.4, `on_death.skill_loss_percent` (only matters when `on_death.reset_skills` is on), a commands config section, concurrency fix. Our classes/treecapitator behaviour is tuned to 2.4.0 (`docs/classes-revamp.md`, `e2e/treecapitator.mjs`), so re-run the treecapitator and a class e2e after. | Apply |
| HuskHomes | 4.11-9ed80cc | 4.11.2 | patch (current is a dev build) | tagged | 26.4 support, Redis target matching, vanished players hidden from cross-server list. No config change listed. | Apply |
| LuckPerms | 5.5.71 | 5.5.95 | 24 builds, patch | tagged | Changelog is only a pointer to luckperms.net/download. Holds all permissions, so copy `plugins/LuckPerms/` aside first. | Apply, after a backup |
| PvPManager | 4.0.22 | 4.0.30 | patch | tagged | New trident / spear lunge cooldown options, nametag fixes. Release notes say "existing configs need to add TRIDENT" for the new cooldown, so existing configs keep their old behaviour; default ender pearl cooldown 5 to 3 s is for new configs only (UNVERIFIED which applies to our config; diff `config.yml` after first boot). Jar keeps the name `PvPManager.jar`. | Apply |
| Towny | 0.103.2.0 | 0.103.3.0 | minor | tagged, and this release is the one that "adds support for 26.3" | Config is migrated by Towny on boot (our committed copy says `version: 0.103.2.0`). **Joe's rule, 2026-11-30: revert on unclaim stays off.** After boot check `revert_on_unclaim.enabled` is still `false` and `usingPlotManagementRevert` in the world file (`docs/server.md` "Towny never reverts an unclaim"). carry, dragonballs, merfolk compile against 0.103.3.0 on the rc branch and their tests pass. | Apply, then check the revert setting |
| VaultUnlocked | 2.20.3 | 2.21.0 | minor | tagged | Adds an experimental Protection / Claim API and deprecates location-free PvP and damage overloads. Additive per the notes, but every economy path (market, guild, almanac, dragonballs, minibosses) goes through it, so run a market sale and a balance command after. | Apply, then smoke the economy |
| PacketEvents | 2.14.0 | 2.15.1 | minor | tagged | Library our `names` plugin is built against. Release is wrapper and pre-Via packet fixes plus security fixes. `names` compiles and its tests pass against 2.15.1 on the rc branch. Re-check nameplates in game. | Apply |
| Chunky | 1.5.3 | 1.5.120 | patch (build numbers) | tagged | Only used for pregeneration, no changelog. The staged jar is the Bukkit build, same as live (`Chunky-Bukkit-*`); the update check's link points at the Paper build, do not use that one. | Apply (low value, low risk) |
| Bolt | 1.2.22 | 1.2.37 | 15 builds, behaviour changes | tagged | Ownership transfers now need the other player to accept (`/bolt requests`), action bar enabled by default, experimental redstone and piston support (off unless configured, UNVERIFIED), new damage options for protected entities. Our `carry` plugin calls `BoltAPI` / `Permission` (`carry/.../guard/BoltGuard.java`) and compiles against 1.2.22. | Hold: build carry against 1.2.37, run the carry e2e, then apply |
| QuickShop-Hikari | 6.3.0.3 | 6.3.0.5 | patch number, large release | tagged | Requires Java 25 (Paper 26.x already requires it, so should hold, UNVERIFIED on the host), GUI config version bumped to 8 (config migration), market browse menu reworked, shop snapshot changes. Player shops hold real data. | Hold: run it on a copy of the live shop data first |
| Geyser | 2.12.1 b1318 | 2.12.2 b1338 | 20 builds, upstream calls it a beta | tagged (Modrinth beta) | Build 1338 was published 2026-12-15 18:03 UTC, hours before this check. The only change GeyserMC lists for it is a leash fix. DragonBalls' Bedrock dragons use Geyser's API and the repo pins Geyser by hash (`docs/server.md`: bump only when Bedrock players get "Outdated Geyser proxy"). | Skip until a Bedrock client needs it, then run `e2e/bedrock.mjs` |
| Simple Voice Chat | 2.6.24 | 2.6.25 | patch | tagged | One fix (plugin entity sound packets). The Fabric client mod is still at 2.6.24 for 26.3 (the check reports it up to date), so a 2.6.25 server would run ahead of every client. Voice compatibility between patch versions is UNVERIFIED. | Skip until the client mod has 2.6.25 |

Up to date, nothing to do: EssentialsX 2.22.0 (newest release is not tagged 26.3, per the report) and
Floodgate 2.2.5 b141.

### How to apply the plugins (when Joe or a player request approves a restart)

Bukkit's `plugins/update/` folder only replaces a jar with the **same file name**. Every staged jar has a new
version in its name except `PvPManager.jar`, so for those: upload the new jar into `plugins/`, delete the old
jar (`kinetic.mjs` has no delete subcommand yet, per `server/deploy/KINETIC.md`; use the panel file manager or
the API), then restart. Leaving both would load the plugin twice and fail one of them. Back up
`plugins/LuckPerms/` and `plugins/Towny/` first. After boot, check the revert setting (Towny), a market
sale (VaultUnlocked), `lp user SirBepy info` (LuckPerms), and one Java plus one Bedrock join (ViaVersion,
Floodgate untouched).

### Pins on the rc branch

`rc/2026-12-15` also bumps the repo's own pins for the ten safe plugins so the test server and the next
bundle assemble the same jars: `buildSrc/src/main/kotlin/ServerArtifacts.kt` (URLs, plus new filename and
sha256 for Chunky), `names` to PacketEvents 2.15.1, and `carry`, `dragonballs`, `merfolk` to the Towny
0.103.3.0 API. Bolt, QuickShop, Geyser and Simple Voice Chat pins are untouched. `gradlew :names:test
:carry:test :merfolk:test :dragonballs:test` passes there. The e2e suites were not run.

## Client pack mods

Applied on branch `rc/2026-12-15` through `client/mrpack/modrinth.index.json` (pack version 1.9.8 to 1.9.9),
then `python client/mrpack/build.py` with `MC_SITE_REPO` pointed at a non-existent folder so the updater
manifest and the site repo were not written. Results: every pinned file (sha1, sha512, size) verified OK
against the CDN, `python -m unittest discover -s client/mrpack` 8 of 8 pass, the `.mrpack` was rebuilt
(treemod 1.1.1 unchanged). `client/README.md` table updated to match.

| Mod | Current | Latest | Kind | Notes | Recommend |
| --- | --- | --- | --- | --- | --- |
| Fabric API | 0.161.0+26.3 | 0.169.4+26.3 | 8 minor builds | Needs loader >=0.19.3 and Java 25, pack has loader 0.19.5. Same module set plus one new module. | Apply |
| Sodium | 0.9.2 | 0.9.4 | patch | Bug fixes. Iris 1.11.7 asks for `sodium 0.9.x`, so it still loads. | Apply |
| Lithium | 0.26.2 | 0.26.6 | patch | Needs mixinextras >=0.5.5; Fabric Loader 0.19.5 bundles mixinextras 0.5.5 (read from the loader jar). | Apply |
| Entity Culling | 1.11.2 | 1.12.3 | minor | 26.4 support, unbound keybind fix, new API. | Apply |
| ImmediatelyFast | 1.17.1 | 1.17.2 | patch | | Apply |
| LambDynamicLights | 4.13.0 | 4.13.1 | patch | Its nested library jars are the same set as before. | Apply |
| Mod Menu | 21.0.0 | 21.0.3 | patch | | Apply |
| Fabric Language Kotlin | 1.14.1 | 1.14.4 (Kotlin 2.5.0) | patch | libIPN and IPN need FLK >=1.13.10, satisfied. | Apply |
| libIPN | 6.9.0 | 6.10.0 | minor | IPN 2.3.9 requires libIPN >=6.10.0 <6.11, so they move together. | Apply, with IPN |
| Inventory Profiles Next | 2.3.8 | 2.3.9 | patch | See libIPN. | Apply, with libIPN |
| Cloth Config API | 26.3.159 | 26.3.172 | patch | | Apply |
| Architectury API | 22.0.3 | 22.1.7 | minor | REI needs architectury >=22.0.0, and Architectury needs Fabric API >=0.160.5, both satisfied. | Apply |
| REI | 26.3.823 | 26.3.825 | patch | | Apply |
| YACL | 3.9.7 | 3.9.12 | patch | Controlify only needs any YACL. | Apply |
| Iris Shaders | 1.11.7 | 1.12.3 | minor, **large rewrite** | Changelog: "adds support for running shaders on top of Vulkan". The pack ships Complementary Reimagined, shaders off by default. Nobody here can run a shader pass to test it. | Hold until someone tests shaders |
| Controlify | 3.5.3 | 4.1.0 | **major** | Sneak and sprint become separate hold and toggle actions, replacing the Toggle Sneak and Toggle Sprint settings (existing binding is carried over per the notes). Needs a controller to test. | Hold |
| Dungeons and Taverns | 6.0.2 | 6.2.0 | minor | The client mod carries the textures for the server's D&T **datapack**, which is pinned at 6.0.2 (`ServerArtifacts.kt`). 6.2.0 reworks the Toxic Lair trial spawners and mobs, so update datapack and mod together, as a deliberate gameplay change. 42 MB. | Hold, pair with a datapack bump |

What was not tested: no client was launched, so none of the 14 mods was run in game. The check was
metadata only (Modrinth tag for 26.3, every new jar's `fabric.mod.json` `depends` against the pack set and
loader 0.19.5, hashes through `build.py`).

Release steps for the pack that this branch deliberately does not do: bump `latest-version` in
`tweaks/src/main/resources/config.yml` (and the pack-notice test that pins `1.9.8`) to `1.9.9` in the same
change that publishes the pack, otherwise players get a "newer pack" notice before it is downloadable;
publish through the site repo (`manifest.py`, `docs/modpack-update-notice.md`). If another pack version
ships first, renumber `versionId`.

## Paper

The repo pins Paper 26.3 build 156 (`ServerArtifacts.kt`; the live build is UNVERIFIED). The Paper API now
lists 26.3 builds up to 277, both 276 and 277 marked STABLE (2026-12-12), where the pin note says 26.3 was
beta. `paper-26.3-277.jar` is staged in `.for_bepy/release-staging/2026-12-15/paper/` (sha256
`7b1ede07ecd07adea3b6fa1f6438a4e05c9ad7884306f9f91529e702be66c425`, matches fill.papermc.io). 121 builds is a
large step for every plugin of ours (MockBukkit tests are pinned to the API too), so this is a separate,
e2e-tested release, not part of this one. Recommend: schedule it, do not bundle it.

## Staged files

Plugins that are safe (all `Apply`): `AuraSkills-2.4.1`, `Chunky-Bukkit-1.5.120`, `HuskHomes-Paper-4.11.2`,
`LuckPerms-Bukkit-5.5.95`, `PvPManager`, `Towny-0.103.3.0`, `VaultUnlocked-2.21.0`, `ViaBackwards-5.13.0`,
`ViaVersion-5.13.0`, `packetevents-spigot-2.15.1`. Held: `Bolt-1.2.37`, `QuickShop-Hikari-6.3.0.5`,
`Geyser-Spigot-2.12.2-b1338`, `voicechat-bukkit-2.6.25`. Full sha256 of each:

| File | sha256 |
| --- | --- |
| `safe/AuraSkills-2.4.1.jar` | `8d6d62ffd2927a0a602f028d5b0ad093d572492807c892bca746fa6f04ca9a41` |
| `review/Bolt-1.2.37.jar` | `a290973a093935df31626aff1841507ee488e90be52a51990f1ff3645aa495a6` |
| `safe/Chunky-Bukkit-1.5.120.jar` | `7eeef05235e61f3d9651d37fcbaf32406ce19dccff7447ec2dc5fce91ca199e2` |
| `review/Geyser-Spigot-2.12.2-b1338.jar` | `d9fc8d9a4af0e06727bead3e86cead1c4f9375e5ddfa022008e1bce2e0a55b5b` |
| `safe/HuskHomes-Paper-4.11.2.jar` | `61528149601e622b626e7e2b1b09b466df9450972617a53e37a003fc3814b7ca` |
| `safe/LuckPerms-Bukkit-5.5.95.jar` | `f559bad1effa0eaa00f44191d13512dcce962f271186043ed7ee1c10f39f36cf` |
| `safe/PvPManager.jar` | `37681ba31ef9f72609a74ae085f9b5d043efc1e8e18037c33611b08028932b94` |
| `review/QuickShop-Hikari-6.3.0.5.jar` | `71426669cb38edd7dda09c2a969ae8288fc29790e859d972b4cb79b7f61e4294` |
| `safe/Towny-0.103.3.0.jar` | `97d9e741ef8a967564125ad653f86740a4e67db69dc6575ef4c67d2e5b93c719` |
| `safe/VaultUnlocked-2.21.0.jar` | `4e9fcae67e4fc8253d8025fe82a31ae847b27fff680dcbb29c5af1f7ec9410d3` |
| `safe/ViaBackwards-5.13.0.jar` | `e4917afcbce7035c4fa8ae1e719ad1230f1827325f9fe2adc4aae1404092dc35` |
| `safe/ViaVersion-5.13.0.jar` | `f496d2323d89f16f00fd68cb2935ef7eb6971fd421b38155512bf5b02c7990dc` |
| `safe/packetevents-spigot-2.15.1.jar` | `7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53` |
| `review/voicechat-bukkit-2.6.25.jar` | `f39f2e840873aa08e0ccec733fdc824ed4c3b9282e027fd6f18a79006eebad20` |
| `paper/paper-26.3-277.jar` | `7b1ede07ecd07adea3b6fa1f6438a4e05c9ad7884306f9f91529e702be66c425` |

Pack mod jars (all fourteen, plus the three held ones) are in the sibling `mods/` folder with a `deps.json`
of each jar's declared dependencies. The `.mrpack` itself does not embed them; players download from the
CDN URLs in the index.

## Release 1.9.9: final scope and live deploy checklist

Joe approved shipping on 2026-12-15 ("Ship it, then watch the boot"). Nothing below has been run against
live; the branch work is finished and committed, nothing is pushed.

**In:** the 10 safe plugins, the 14 pack mods as pack 1.9.9, Paper 26.3 build 277, the `minibosses` jar
(Void Shove `ce979ee`, plus the Guardian balance `a66c23a` it already carried) and the `guild` jar (statue
click speaks once, `cb2a42d`). **Out (held, unchanged):** Bolt, QuickShop-Hikari, Geyser, Simple Voice Chat,
Iris, Controlify, Dungeons and Taverns.

State of the repos when this was written:

- `mc_plugins_tag`: `rc/2026-12-15` merged (pins and `client/mrpack/modrinth.index.json` at 1.9.9), plus a
  commit that moves the Tweaks default `modpack.latest-version` and its test to `1.9.9`. `gradlew
  :tweaks:test` and `python -m unittest discover -s client/mrpack` pass; `build.py` verified all 26 pinned
  files against the CDN. `server/config/server.properties` still offers server pack `c47c0bb2`; the
  client pack change does not alter it, nothing to update there.
- `sirbepys-minecraft-server` (site repo), commit `13cb2e03` on `main`, unpushed: `site/downloads/Claude-SMP-26.3.mrpack`
  (sha256 `78f9b0e76ae139e08465b997404436abaf80947963f6a922041d537f93d43d81`, identical to
  `client/Claude-SMP-26.3.mrpack`), `site/updater/manifest.json` (version 1.9.9, `classes-tree-1.1.1.jar`
  sha256 `4650c62eb1f61f048987cf5f94801d1e3e7c150ec6aae9071ece38a989f89688`), and the same-named
  `classes-tree-1.1.1.jar`, which `build.py` restamps with the pack version so its bytes changed.
  `manifest.py --check` and `npm test` (63) pass. No game client was launched against the new pack.
- The `.mrpack` bundles no third-party jar, so the 14 mods reach players from the Modrinth CDN pins; only
  the site push is needed to publish it.

### Where the files are

Durable copy (the other sub's worktree is not): `C:\Users\tecno\Desktop\Projects\mc_plugins_tag\.for_bepy\release-staging\2026-12-15\`
(gitignored, dev PC only), with `plugins/safe/`, `plugins/review/` (held, do not upload), `paper/`, `mods/`
and `own/`. Every `plugins/safe` and `paper` sha256 in the "Staged files" table above was re-checked after
the copy and matches. Our own jars were built with `gradlew :minibosses:shadowJar :guild:shadowJar` on this
branch:

| File | sha256 |
| --- | --- |
| `own/minibosses-0.1.0.jar` | `0264d623be462047c30ac1b4d6ad3ead18ec42d0d6179a1fff5cc6a00e5a1934` |
| `own/guild-0.1.0.jar` | `e2fb8afb30250f1d02b5b30c35e91ba8ff3de2e2796b36cb106637eaeae3c39d` |

These two were built from a CRLF checkout (`core.autocrlf=true`), so a build of the same commit from LF files
differs by sha in bundled `.yml`/`.json` only. A `minibosses` jar with Void Shove is already staged on live in
`/plugins/update` (decision D448): do not judge it by sha, compare zip entries with `\r\n` normalised, or
simply overwrite it with the one above.

### Order of operations

Run `kinetic.mjs` from the main checkout (it reads the gitignored `server/secrets.properties`), with
`MSYS_NO_PATHCONV=1` under Git Bash. `KINETIC.md` still says there is no delete subcommand; there is one now,
`kinetic.mjs delete <path...>` (root `/`, paths relative to it).

1. **Gates and holds.** `read_messages`; honor a player hold (ImMijo's `/dont-restart` or a message). Joe runs
   the push gates for `mc_plugins_tag` (main) and the site repo (`main`, commit `13cb2e03`). Do not go on
   until the site push is live: `python client/mrpack/manifest.py --check --url https://mc.sirbepy.dev/updater/manifest.json`
   must print `manifest OK ... version 1.9.9` and the `.mrpack` must download from
   `https://mc.sirbepy.dev/downloads/Claude-SMP-26.3.mrpack` with the sha256 above. Tweaks starts nagging
   players the moment the step 6 config change boots, so this comes first.
2. **Backups (the rollback).**
   - Confirm a panel backup less than a few hours old with `kinetic.mjs backup-list`; if the newest is older
     than the 04:00/16:00 schedule, take one in the panel UI first (no subcommand does this).
   - `kinetic.mjs ls plugins` and `kinetic.mjs ls plugins/update`: write down the exact current jar names
     (the table's "Current" versions say which; the filenames themselves are UNVERIFIED here).
   - For every jar that step 5 deletes or overwrites, plus `minibosses-0.1.0.jar`, `guild-0.1.0.jar`,
     `PvPManager.jar` and the live Paper jar: `kinetic.mjs download-url <path>` then
     `curl -L -o D:/mc-restore/jar-backup-2026-12-15/<name>` (Windows curl needs `D:/`, not `/d/`). Keep them,
     never delete this folder until the release has been stable for a few days.
   - `plugins/LuckPerms/` and `plugins/Towny/`: copy aside through the panel file manager (compress, download)
     or confirm the panel backup above contains them. Towny migrates its config on first boot and LuckPerms
     holds every permission.
   - `kinetic.mjs var SERVER_JARFILE` shows the current Paper jar name; write it down.
3. **Tell the player.** Before the restart, say in game that it is coming now:
   `node server/deploy/claude-reply.mjs --mode claude --all "<message>"`, then wait out any hold. Never
   restart under a hold.
4. **Stop cleanly** (the proven recipe, `live-deploy-via-kinetic-mjs-space-node`, avoids swapping a jar under a
   running classloader): `kinetic.mjs cmd "save-all flush"`, `kinetic.mjs power stop`, poll `kinetic.mjs info`
   until offline. `kinetic.mjs restart` runs the 120 s Tweaks countdown but restarts on its own, so for a
   stop-upload-start sequence use the countdown as a warning (`cmd "restartcountdown start <token> <reason>"`
   is the plugin's own command) or just tell the players and stop.
5. **Upload, server stopped.**
   - New name, delete the old jar (a second copy of a plugin would load twice and one would fail). The old
     names come from step 2; the new files are all in `plugins/safe/`:
     `ViaVersion-5.13.0.jar`, `ViaBackwards-5.13.0.jar`, `AuraSkills-2.4.1.jar`, `HuskHomes-Paper-4.11.2.jar`,
     `LuckPerms-Bukkit-5.5.95.jar`, `Towny-0.103.3.0.jar`, `VaultUnlocked-2.21.0.jar`,
     `packetevents-spigot-2.15.1.jar`, `Chunky-Bukkit-1.5.120.jar` (the Bukkit build, never the Paper link the
     update check prints). For each: `kinetic.mjs upload <file> plugins`, then
     `kinetic.mjs delete plugins/<old jar name>`.
   - Same name, plain overwrite: `PvPManager.jar`, `minibosses-0.1.0.jar`, `guild-0.1.0.jar`
     (`kinetic.mjs upload <file> plugins`). With the server stopped no `plugins/update` staging is needed;
     if `plugins/update/minibosses-0.1.0.jar` is still sitting there from the earlier deploy, delete it so it
     does not replace the new one with an older build on boot.
   - Paper: `kinetic.mjs upload paper/paper-26.3-277.jar .` (use `.`, not `/`), then
     `kinetic.mjs var SERVER_JARFILE paper-26.3-277.jar`. Leave the old Paper jar in place for rollback.
   - Verify by sha256: `download-url` each uploaded file and compare against the tables above.
6. **Tweaks live config.** `kinetic.mjs cat plugins/Tweaks/config.yml` to see the live value, then
   `kinetic.mjs replace plugins/Tweaks/config.yml 'latest-version: "1.9.8"' 'latest-version: "1.9.9"'`
   (it refuses unless the text occurs exactly once; the committed default only seeds a fresh server). The
   Tweaks jar itself does not change for this release.
7. **Start and watch the boot.** `kinetic.mjs power start`, poll `kinetic.mjs log 400` for `]: Done (`. Look
   for: every plugin `Enabling`, no new `ERROR` or `Could not load` (Towny config migration, LuckPerms,
   ViaBackwards depending on ViaVersion). Known benign boot noise: `[Essentials] unsupported server version`,
   QuickShop display-item failures from packetevents 2.14.0 (whether 2.15.1 clears them is UNVERIFIED), and
   a `/claudebridge heartbeat` NPE right after Done. Any other stack trace is new.
8. **Post-boot checks.** Towny: `revert_on_unclaim.enabled` is still `false` and the town world file keeps
   `usingPlotManagementRevert` false (Joe's rule, 2026-11-30). LuckPerms: `lp user SirBepy info`. Economy
   (VaultUnlocked): `balance` plus one market sale. PvPManager: diff its `config.yml` against the old one. One
   Java and one Bedrock join (ViaVersion, Floodgate untouched). Nameplates (`names`). Treecapitator and one
   class spell (AuraSkills 2.4.1). A Guardian arena fight if a player is willing (Void Shove). A guild statue
   click should print once. `kinetic.mjs ls plugins` shows no duplicate plugin jar. Then ask the player to
   update the pack and join once: the modpack notice should be silent on 1.9.9 and stay for older packs.

### Rollback

- **Any single plugin misbehaves:** stop, delete its new jar, upload the old one back from
  `D:/mc-restore/jar-backup-2026-12-15/`, start. LuckPerms, Towny and Chunky have data, restore their folders
  from the step 2 copy as well (a downgraded LuckPerms or Towny against migrated data is not safe).
- **Paper 277 breaks something:** `kinetic.mjs var SERVER_JARFILE <old name from step 2>`, restart. The old
  Paper jar was never deleted. Everything else can stay.
- **Boot loops or the world looks wrong:** stop, restore the panel backup from step 2 (it holds plugins and
  world together), restore `SERVER_JARFILE`, start.
- **Pack 1.9.9 is bad on clients:** the old `.mrpack` is in the site repo history (`git log -- site/downloads/Claude-SMP-26.3.mrpack`,
  commit before `13cb2e03`); revert that commit, push, and set Tweaks `latest-version` back to `1.9.8` with
  the same `replace` command in reverse. Server mods are not affected by client packs.
- The held items (Bolt, QuickShop, Geyser, SVC) are never touched, so there is nothing to undo for them.
