# Daily update check

Joe, 2026-12-14: he saw in game chat that ViaVersion and Skills had newer versions, and wants updates to
never go unnoticed. `server/deploy/update-check.mjs` looks, tells him once per new version, and does
nothing else: **it never installs, uploads, deletes or restarts anything.** Applying an update is Joe's
call (breaking a plugin on live is his to risk), or part of a player-request restart flow.

## What it checks

- **Server plugins**: every `.jar` in the live server's `/plugins` (read through the panel API in
  `kinetic.mjs`) except this repo's own modules (`<module>-0.1.0.jar`). Latest versions come from
  Modrinth, pinned to builds tagged for 26.3 and to the Paper/Spigot/Bukkit loaders (the newest release
  is used, with a note, when nothing is tagged 26.3). Floodgate comes from GeyserMC's download API
  (Modrinth lists it for fabric/neoforge only). Geyser and Floodgate publish only beta/snapshot builds,
  so those count as releases for them.
- **Installed version**: from the jar's file name; when the name carries none (Geyser, Floodgate,
  PvPManager) from the jar's own `plugin.yml`, which means downloading that jar once. It is cached by
  name and size in `state.json`, so only a changed jar is downloaded again.
- **Client modpack mods**: the hashes in `client/mrpack/modrinth.index.json` are looked up on Modrinth
  for the newest fabric release on 26.3. Mods that are not on Modrinth (our own) are skipped. This
  reports what the committed pack is behind on; it changes nothing in it.
- A third-party jar with no entry in `SOURCES` (top of `update-check.mjs`) is listed as "no update
  source configured", so a newly installed plugin is noticed rather than silently unchecked.

## How it runs

The hourly watchdog task (`player-claude-watchdog.mjs`, see `docs/player-claude.md` "Staying on") runs
`node server/deploy/update-check.mjs --notify --if-due` on every pass. `--if-due` makes it a no-op until
20 hours after the last notified run, so it checks about once a day; it needs `server/secrets.properties`
and is skipped without it. Pause it with `.for_bepy/player-claude/update-check.off`.

When something is outdated and was not announced at that latest version before, it appends one
`updates` event to the hub's `hub-events.jsonl`. The armed hub's `wait` prints it as an `UPDATES ...`
line, and the hub tells Joe in his feed. If no hub is armed the event waits in the file until one is, so
nothing is lost. Announced versions are remembered in `.for_bepy/update-check/state.json` (`notified`):
the same plugin at the same latest version is never repeated, a still newer version is announced again,
and a plugin that gets updated is forgotten.

## By hand

```
node server/deploy/update-check.mjs            # print the report; changes no memory, notifies nobody
node server/deploy/update-check.mjs --no-pack  # server plugins only
```

The report is also written to `.for_bepy/update-check/report.md` (and `report.json`). From a git
worktree, which has no secrets file, point `SPACENODE_SECRETS_FILE` at the main checkout's
`server/secrets.properties`. `UPDATE_CHECK_STATE` and `PLAYER_CLAUDE_STATE` redirect the state folders.

Tests: `node --test server/deploy/update-check.test.mjs`.
