# Outdated-modpack notice

A player on an old modpack gets one chat line on join with a clickable link to the pack page
(`https://mc.sirbepy.dev/java/#mods`).

## How it works

1. `client/mrpack/build.py` passes the index's `versionId` to Gradle as `-PpackVersion=<id>` when it
   builds `treemod/`. Gradle expands it into `pack-version.txt` inside the jar, so the stamp always
   matches the pack the jar ships in. A jar built any other way is stamped `dev`.
2. The mod (`treemod/`, `PackInfo` / `TreeMod`) says `{"op":"hello","mod":"1.0.7","pack":"1.9.7"}` on
   the `tweaks:pack` plugin channel once per connection. A `dev` build sends an empty `pack`.
3. The Tweaks plugin (`tweaks/`, `packnotice/PackNotice`) compares `pack` with
   `modpack.latest-version` in its `config.yml` and, if older, sends `messages.modpack-outdated`
   (a MiniMessage line with a `open_url` click on `modpack.url`). One notice per session.

Silent by construction: a player with no mod, or on Bedrock (Geyser forwards no plugin channels),
never says hello. A dev build, a blank `latest-version` and any `pack` that is not a dotted number are
also silent (the number is spliced into a chat template, so anything else is dropped).

A mod too old to know the handshake still registers the talent tree channel `classes:tree`. A player
who registers it and stays silent for 10 s is told "old version", but only once `latest-version` is
`1.9.7` or newer (the first pack that says hello), so deploying the plugin first nags nobody.

## Releasing a new pack

1. Bump `versionId` in `client/mrpack/modrinth.index.json`, run `python client/mrpack/build.py`.
2. Set `modpack.latest-version` to the same id in the live `plugins/Tweaks/config.yml` and restart
   (the jar's default only seeds a fresh server, and live's file keeps its own value).

## Could the mod update the pack while the player is in game? No, not usefully

- Windows keeps every loaded mod jar open, so the running game cannot delete or overwrite its own
  `classes-tree-*.jar`. It could download the new jar beside it, but then the mods folder holds two
  copies of the mod and Fabric refuses to start until the old one is removed, which only something
  outside the game can do after it exits.
- A pack update is more than our jar: it changes Sodium, Iris and the rest (the index files) plus the
  overrides. The Modrinth App owns the instance and tracks it by version; a mod writing into the mods
  folder behind its back leaves the instance out of sync with what the launcher thinks is installed
  and the next launcher update can overwrite or conflict with it.
- Nothing Fabric loads can be swapped in a running game anyway; any update takes effect only on the
  next launch.

So the notice plus the Modrinth App's own Update button is the right size. Real auto-update would be
a launcher-side helper that runs before the game starts, not a feature of the mod.
