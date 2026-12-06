# Almanac (design and build contract)

Source: CoffiebagSupreme's End wish "Almanac Collections", ruled GRANT_WITH_DEAL by the council on
2026-10-21 (his original brief: `.for_bepy/council/coffiebag-end-wish.md`). This file is the contract
between build phases. A phase builder reads this whole file, builds only its own phase, and must not
change a contract item (section 2) without writing the change in section 9 "Contract changes" and
telling the orchestrator.

Not player-facing: design notes. Never put secrets or the council's deliberation here.

## 1. What it is

A new Paper plugin module `almanac` (package `dev.sirbepy.mc.almanac`). Players earn collectible
"pieces" from three activities (farming, fishing, breeding). Owning every piece of a set activates
that set's bonus. Finishing every set of an activity ("Archivist's Blessing") grants a title, an aura
and a cosmetic. Pieces live in a per-player virtual storage (records, not ItemStacks), browsed in a
GUI. Players can trade duplicates, one trade session per player pair per 24 h.

## 2. Contract (do not change without section 9)

### 2.1 Module, files, deps
- Gradle module `:almanac`, `plugins { id("mc.plugin-conventions") }`, like `guild/build.gradle.kts`
  (paper-api test dep, Vault compileOnly via jitpack). Add `"almanac"` to the include line in
  `settings.gradle.kts` and `":almanac"` to `ourPluginProjects` in
  `buildSrc/src/main/kotlin/ServerArtifacts.kt`. softdepend: `[Vault, VaultUnlocked, Names, DragonBalls, Towny]`.
- Brigadier commands via LifecycleEvents.COMMANDS (not plugin.yml). `/almanac` (open menu),
  `/almanac reload`, `/almanac trade <player>`, `/almanac claim` (pending rewards), `/almanac sell eggs`,
  plus admin `/almanac admin give <player> <pieceId>` and `/almanac admin reset <player>` (op only).
  A player whose client registers the `almanac:ui` plugin channel (the treemod) gets `/almanac` as a custom
  screen instead of the chest menu (payload: `gui/AlmanacSnapshot`; locked pieces carry only name, tier and hint,
  never a source or biome). Trading, rewards, titles and auras stay on the chest path.
- Data: `plugins/Almanac/players/<uuid>.yml`, `plugins/Almanac/trades.yml`, written through core
  `YamlFiles` with write-to-temp then atomic move. Config: `config.yml` (rates, caps, messages in
  MiniMessage), `sets.yml` (sets and pieces). Config is the only place balance numbers live.
- Reuse core: `gui.Menu`/`MenuListener`/`Icons`, `econ.VaultEconomy.find`, `YamlFiles`, `Messages`,
  `Players`, `Inventories`. Titles through `NamesApi.setPrefix` (pattern: `guild/.../NamesTitleSink.java`,
  re-set on join, not persisted by Names). Debt: any coin payout through Vault is paid to debt first
  automatically (DebtPaydownEconomy); purchases (none planned) must check `DebtService.isInDebt`.
- Public API for other plugins, registered in ServicesManager at enable:
  `AlmanacApi { boolean hasSet(UUID, String setId); double merchantBonus(UUID); }` in package
  `dev.sirbepy.mc.almanac.api`. Market consumes `merchantBonus` for Merchant's Eye (phase 2).

### 2.2 Valid acquisition events (the only triggers)
- Farming: `BlockBreakEvent` (ignoreCancelled) by a PLAYER on a fully grown `Ageable` crop
  (age == maxAge). Not immature crops, not pistons/dispensers/water/explosions.
- Fishing: `PlayerFishEvent` with state `CAUGHT_FISH` (or CAUGHT_ENTITY holding an item). Not empty casts.
- Breeding: `EntityBreedEvent` with a Player breeder and a successfully spawned baby. Per-player
  cooldown 30 s between breeding rolls (config `breeding.roll-cooldown-seconds`).
- Planting, feeding without offspring, etc. never roll. Cancelled/unclaimed-denied events never roll
  (Towny cancels those events itself, so `ignoreCancelled=true` is enough).

### 2.3 Drop engine
- One roll per valid event, in this order: (1) pick tier by independent chances, rarest first:
  legendary, epic, rare, uncommon, common; at most one piece drops per event. A tier is only rolled when
  some piece in it fits the event (see "Sources and conditions"). (2) choose a piece of that category
  and tier that fits; with `missing-bias` (default 0.7) pick among fitting pieces the player lacks.
- Base chances (config, `drops.<category>.<tier>`, tuned 2026-10-22 after Coffiebag cleared all 18 farming
  pieces in five minutes): farming common 0.004, uncommon 0.002, rare 0.0006, epic 0.00018, legendary 0.00006;
  fishing 0.024 / 0.012 / 0.004 / 0.0012 / 0.0004; breeding 0.03 / 0.02 / 0.005 / 0.0015 / 0.0005.
  Farming is lowest because one big farm makes hundreds of events a minute. Averaged over every crop, catch,
  baby, biome, time and weather (rough world shares: night 34%, rain 30%, thunder 10%), a roll drops a piece
  about once per 340 crops, 90 catches and 44 babies (2026-10-22 estimate from sets.yml and config.yml).
- Drop lock: after a drop of any kind a player gets no further drop in any category for
  `drops.lock-minutes` (5, was 10 until CoffiebagSupreme asked on 2026-12-06). A miss does not start it; it is in memory and survives a relog, not a restart.
- Sources and conditions: each piece in sets.yml may list `sources` (crop block, fish kind or `junk`, or
  baby entity type) and `when` (alternatives of time and weather, `a+b` means both at once). Times: dawn,
  day, dusk, night from the overworld clock (the Nether and End read the overworld's); rain is true in a
  thunderstorm too. Locked pieces show only the time/weather half as a hint. Every crop is a source of some
  piece and every time and weather appears in every category; every epic and legendary piece needs a
  thunderstorm or dusk rain. The datapack's tomatoes grow as beetroot blocks (UNVERIFIED on the live
  world), so beetroots covers them. `drops.ignore-restrictions: true` is for test servers only.
- Multiplier: `mult = 1 + (HarvestingArts ? 0.5 : 0) + (BountifulHarvest ? 1.0 : 0)` (additive, so
  both = 2.5x), applied to the base chance of every category. Final chance per tier is capped at
  `drops.max-final-chance` = 0.40. Bountiful Harvest and Harvesting Arts never touch shiny chance or
  bonus-harvest chance. There is no "0.5% rule": the council voided it. Every rate is in config.
- A piece has `id`, `name`, `description`, `category`, `set`, `tier`, `soulbound` (bool), `icon`
  (vanilla material for phase 1; custom model later). Pieces drop straight into the player's storage
  and show a chat/actionbar line; storage never touches the inventory so there is no full-inventory path.

### 2.4 Sets (sets.yml; names fixed by the wish, member piece names are the builder's flavor)
Farming: **Green Thumb** (4 pieces), **Master Botanist** (4), **Harvesting Arts** (4),
**Bountiful Harvest** (6: 3 epic, 3 legendary). Epic and legendary pieces were re-tiered from rare on
2026-10-22: Harvest Bell, Golden Sickle, Tideglass, Blessed Cradle and Egg Basket are epic; Pearl Abacus,
Golden Feather and Antler Crest are legendary.
Fishing: **Angler's Instinct** (4), **Merchant's Eye** (4), **Tidecaller's Hoard** (5) and **Hearthwater
Angler** (5), the last two added 2026-10-22 at Coffiebag's request so fishing matches farming (18 pieces) and
breeding (19). They carry no gameplay bonus, only count toward Master of the Deep (which now needs all four
fishing sets). Fishing pieces also name `biomes` (groups: deep_ocean, ocean, warm_ocean, cold, river, swamp,
jungle, caves, arid, inland; a datapack biome is grouped by name in `DropContext.biomeGroup`), matched against
the biome at the player's feet when the fish is caught.
Breeding: **Gentle Hand** (4), **Master Breeder** (5), **Keeper of the Flock** (5), **Keeper of the Herd** (5).
Archivist's Blessing is NOT a collectible set: it is the activity-completion meta reward (section 2.6).
A set is complete when the player owns >= 1 of every piece. Completed-set pieces are soulbound:
only duplicates (count beyond 1) are tradable; pieces flagged `soulbound: true` are never tradable.

### 2.5 Set bonuses (all values in config under `bonuses.*`)
| Set | Effect | Where |
| --- | --- | --- |
| Angler's Instinct | fish hook min/max wait time x0.85 (real bite timer, via `FishHook.setMinWaitTime/MaxWaitTime` on the cast event) | phase 1 |
| Green Thumb | 10% chance of ONE extra item on a valid crop harvest, added to the drop list of that same break, never re-triggers | phase 1 |
| Master Botanist | +0.10 (percentage points) to the Green Thumb chance only (so 0.20 with both); inert without Green Thumb | phase 1 |
| Harvesting Arts | collectible multiplier +0.5 (section 2.3), all categories | phase 1 |
| Bountiful Harvest | collectible multiplier +1.0 (section 2.3), all categories | phase 1 |
| Merchant's Eye | +10% coins on market sales of fish (items the Fisher stall buys), via `AlmanacApi.merchantBonus`; Market applies it | phase 2 |
| Gentle Hand | shiny chance +0.10 pp-style bonus, final shiny chance capped at 0.25 | phase 2 |
| Master Breeder | placeable "Breeding Monument" item (section 2.7) + title "Master Breeder" | phase 2 |
| Keeper of the Flock | one Golden Goose (section 2.7) | phase 2 |
| Keeper of the Herd | antlered helmet (section 2.7) + shear wool bonus +50% (config) | phase 2 |
No permanent max-health, sprint or swim buffs anywhere (council ruling). AuraSkills stays the power ceiling.

### 2.6 Archivist's Blessing (phase 3)
Completing all sets of an activity grants once (flag stored per player, UUID-bound, idempotent):
- Farming: title **Verdant Sovereign**, a green-leaf/pollen/golden-crop particle aura, a wheat-and-vine wreath cosmetic.
- Fishing: title **Master of the Deep**, a water/bubble aura, a maritime hat cosmetic.
- Breeding: title **Shepherd of Legends**, a warm golden particle aura, a pastoral headpiece cosmetic;
  plus the one-time pet-skin pick (section 2.8).
Cosmetics follow the repo wiring: `custom_model_data` string `cosmetic_<id>` literal in the item
definition's select `when` (see memory note on cosmetic wiring), models under
`server/resourcepacks/claudesmp-items/`. Auras: check `endfight/.../reward/DragonAuraService.java` for a
reusable API; if it is not exposed, write a small standalone aura task in almanac and note it in 9.
One equipped aura/title per player, chosen in the GUI.

### 2.7 Unique rewards (phase 2)
- **Golden Goose**: a real `Chicken` with PDC `almanac:golden_goose` = owner UUID, scaled up (attribute
  `generic.scale` ~1.3), custom name, sparkle particles, invulnerable, `setBreed(false)`, no vanilla egg.
  It lays a "Golden Egg" item (egg item, custom model data) every `goose.lay-interval-minutes` (default
  120) into the world next to it. One per player, owner-only claim via `/almanac claim`; if lost it can
  be reclaimed no more than once per 7 days. Golden eggs are sold with `/almanac sell eggs`: 100 coins
  each initially, max 16 eggs per player per day (config), via Vault deposit. Goose look: vanilla
  chicken plus particles and scale for phase 2; a custom model is optional polish.
- **Antlered helmet**: an item with an equippable component in the head slot, no `asset_id` so it
  renders as a 3D head item (see memory note on armor look render facts), custom model with antlers,
  PDC `almanac:antler_helmet`, delivered once. Wool bonus: `PlayerShearEntityEvent` on sheep gives
  +50% extra wool (rounded, min +0), not applied to dispenser shears.
- **Breeding Monument** (Master Breeder): a placeable item. On place it spawns an `ItemDisplay` (+ an
  `Interaction` entity for hit-testing) tagged `almanac:monument` with owner UUID; only the owner (or
  an op) can remove it, which returns the item. Persistent because the entities are saved with the chunk.
- Delivery of every unique item goes through the pending-rewards list in the player file and
  `/almanac claim`, so a full inventory or relog never loses or duplicates it. Claim flags are per UUID.

### 2.8 Shiny animals (phase 2) and pet-skin pick (phase 3)
- Shiny is a separate system: PDC `almanac:shiny` on the baby at `EntityBreedEvent`, visual = name
  prefix "Shiny", a periodic sparkle particle, nothing else. Base chance `shiny.base` 0.02; Gentle Hand
  adds `shiny.gentle-hand-bonus` 0.10 absolute, final cap `shiny.cap` 0.25. If at least one parent is
  shiny the final chance is multiplied once by 1.10 (not once per shiny parent, so no runaway). A
  shiny never counts as a collectible drop and a collectible drop never makes a shiny.
- Pet-skin pick: no animal-skin system exists in the repo. Phase 3 builder investigates the vanilla
  variant mechanism (wolf/cat variants and similar) and delivers a one-time, UUID-bound choice that
  applies a chosen supported variant to one owned pet, persisted via PDC, cosmetic only. If vanilla
  variants cannot do it, fall back to a name-tag style "skin" label and write the limit in section 9.

### 2.9 Trading (phase 4)
`/almanac trade <player>` asks the other player (a clickable accept line); when they run `/almanac trade <you>` back, or
click it, a shared trade menu opens for both. Each side adds spare pieces from its own picker, both press Confirm, and
`AlmanacService.swap` applies both offers in one step or not at all. Only duplicates (count beyond 1) of non-soulbound
pieces are tradable, so a player's last copy of any piece, and with it every set bonus, stays theirs. One completed
session per player pair per 24 h, key = sorted UUID pair, stored in `trades.yml` (survives restarts and relogs). Alt
block: players sharing an IP cannot trade (config `trade.block-same-ip`). A cancelled, timed-out, disconnected or failed
trade does not start the wait. One-time rewards (titles, cosmetics, goose, helmet, monument, pet-skin) are never
tradable because they are flags, not pieces.

How it stays safe:
- The menu holds icons only and the core menu listener cancels every raw click and drag, so there is no item to take.
- A player is in at most one session; a player has one outgoing request, and a new one replaces the old; crossed
  requests (A asks B while B asks A) open a single session. Requests expire (`trade.request-seconds`), idle menus
  cancel (`trade.idle-seconds`).
- Any change to either offer clears both confirmations. Closing the menu, quitting, a reload or a timeout cancels.
- At the final step both offers are re-checked against what each player owns now; a failed check or a failed save
  (both collections are rolled back) cancels with no cooldown.
- A piece received can finish a set; the receiver gets that set's normal reward queue and message.

### 2.10 Persistence and safety rules for every phase
- All state is per UUID, written on change and on quit, atomic file replace.
- Idempotent grants: set bonuses are computed from owned pieces, one-time rewards from claim flags.
- No ItemStack ever represents a collectible piece. Unique items carry PDC ids and claim flags.
- Every behavior change ships with a unit test (MockBukkit, see `guild` tests) that fails without it.
  E2E suite `e2e/almanac.mjs` registered in `e2e/run-all.mjs` (Mineflayer), extended each phase.
- Builders do NOT deploy to live, restart, upload or change live config. Hub-only actions. A phase
  ends with: build green (`./gradlew :almanac:build`), tests green, e2e run on the builder's own
  e2e server (port 25567 or another free one, never stop a server you did not start), committed
  with `/commit`, then a report to the orchestrator.
- Docs: keep this file true; add a root README plugin-table row and a `docs/almanac.md` section
  update when behavior changes; list player-safe changelog lines in the final report (the changelog
  itself is posted by the hub after a live restart).

## 3. Phases

**Phase 1 (core):** module scaffold and registration; sets.yml with all sets and pieces (names/flavor);
per-player store; drop engine for all three events (rare/uncommon/common, caps, multiplier, breeding
cooldown, missing-bias); Almanac GUI (`/almanac`: category page, set page with owned/missing pieces,
storage view, progress); set completion detection; `AlmanacApi`; bonuses Angler's Instinct, Green
Thumb, Master Botanist, Harvesting Arts, Bountiful Harvest; admin give/reset; tests + e2e. Pieces use
vanilla material icons.
**Phase 2 (unique rewards):** Merchant's Eye (small change in `market/` to call `AlmanacApi`, soft dep);
Gentle Hand and the shiny system; Golden Goose and golden egg selling; antlered helmet and wool bonus;
Breeding Monument; pending-rewards claim; resource-pack models/textures for the helmet, egg, monument;
Master Breeder title. Tests + e2e.
**Phase 3 (prestige):** titles, auras, cosmetics for the three activity completions; GUI for
choosing title/aura; Archivist's Blessing claims; the pet-skin pick. Tests + e2e.
**Phase 4 (trading and hardening, built 2026-10-22):** pair trading with persistent cooldown, same-IP block, atomicity;
exploit sweep (rapid events, relog/disconnect mid-trade, concurrent trade attempts, duplicate claims);
docs; README row. Tests + e2e.

Verify chats: after phase 1 (fresh-context review plus integration check; Joe also opens the GUI in
game before phase 2 starts) and after phase 4 (final). Builders self-test in between.

## 4. Price and ruling (for the record)
Council 3-0 GRANT_WITH_DEAL. Tribute ~100,000 coins (at least half paid upfront, rest as debt via
`shenron charge`). Conditions already folded into this contract: 40% drop cap, no "at least 50%"
breeding, golden-egg daily cap, no permanent stat buffs, 0.5% rule voided.

## 9. Contract changes

Phase 1 (2026-10-21). None of these change a rate, a set or a bonus value; they pin down what 2.2 and 2.5
left open.
- **"Fully grown crop" is an allowlist, not "any Ageable".** Wheat, carrots, potatoes, beetroots, nether
  wart, cocoa, sweet berry bush, torchflower and pitcher crops. Fire, bamboo, kelp and vines are Ageable
  too and reach max age without any farming, so they would be free rolls.
- **Creative and spectator players never roll or get Green Thumb** (creative breaks drop nothing, so it is a
  free roll otherwise). Survival and adventure only.
- **Green Thumb** hooks `BlockDropItemEvent` (same break, after the loot is rolled) and adds +1 to the
  first dropped stack; it never calls the drop engine, so it cannot re-trigger. On the e2e server mature
  wheat's first drop is the wheat itself.
- **Angler's Instinct** scales the hook's min/max wait on `PlayerFishEvent.State.FISHING` (the cast).
  `FishHook.setMinWaitTime/setMaxWaitTime` exist on the 26.2 Paper API (javap-checked). The unit test uses a
  fake hook; the real bite timing was NOT measured in game.
- **Breeding cooldown** starts on every roll, hit or miss, and is per player and in memory only (a restart
  clears it); `PlayerQuitEvent` forgets it.
- **`bonuses.merchants-eye-coin-bonus` (0.10)** is a new config key so `AlmanacApi.merchantBonus` has its
  number in config; the Market does not read it yet (phase 2).
- **Messages** live under `messages.*` in config.yml with a `<prefix>` placeholder; a key missing from an
  older on-disk config falls back to the jar's default.
- **`sets.yml` is copied out only when absent.** A later piece or set change in the jar does not reach an
  existing live `plugins/Almanac/sets.yml`; the hub must replace that file by hand (then `/almanac reload`).
- **Phase 1 commands:** `/almanac`, `/almanac reload`, `/almanac admin give|reset`. `trade` arrived in phase 4
  (`claim` and `sell eggs` in phase 2).
- **Admin permission** is `almanac.admin` (op default). The e2e suite swaps in a config where every chance
  is 1.0 and restores it afterwards.

Phase 2 (2026-10-22). No rate or bonus value changed.
- **Merchant's Eye** is applied by the Market's `MerchantsEye` listener to the **`fishmonger` stall** (stall id in the
  generated stalls.yml, which buys cod, salmon, pufferfish, tropical fish and ink sacs). Essentials pays the sign, so the
  Market reads the balance either side of the click and tops up `merchantBonus` of the difference (same trick as
  StarterBoost). It reads `AlmanacApi` through `AlmanacBonus` only when the Almanac is enabled (Almanac added to the
  Market's softdepend). A player in debt has the sale paid to the debt first, so the balance does not rise; the follow-up
  fix (below) measures balance minus debt instead. Merchant's Eye has no e2e (the e2e world has no spawn market); it is
  unit tested.
- **Shiny cap order:** the cap is applied last, so `min((base + Gentle Hand) * 1.10 if a parent is shiny, cap)`.
  A breed with no player breeder rolls the base chance. The shiny roll is independent of the 30 s collectible
  cooldown and of the drop engine's dice.
- **Pending rewards** live in the player file (`rewards.pending` / `rewards.delivered`, `goose.*`, `eggs.*`) and survive
  `admin reset`. Completing a set, joining, and `/almanac claim` all run an idempotent sync, so a set finished
  before phase 2 still gets its reward. `/almanac claim` delivers items only if a storage slot is free, otherwise
  the reward stays pending.
- **Item bases:** the helmet and monument are `PAPER` (the helmet has an explicit HEAD equippable with no asset id, so no
  armour value), the golden egg is a `GOLD_NUGGET` (an egg item would be throwable). All three use the
  `item_model` component (`claudesmp:almanac/<name>`) instead of a `custom_model_data` string, because they are
  not skins on a vanilla item the way cosmetic tokens are. Pack: `server/resourcepacks/almanac_items.py`.
- **Golden Goose:** one per player; the file records its entity UUID, and a goose that is not that UUID is removed when
  its chunk loads. `/almanac claim` with a live goose reports where it is; with none loaded it respawns it only 7
  days after the last claim. Only loaded geese lay (every `goose.lay-interval-minutes`); eggs have unlimited
  lifetime. The goose never gets the vanilla egg (lay timer set to the maximum).
- **Eggs:** `eggs.price` 100, `eggs.daily-cap` 16 per UTC day, deposit through Vault before the items are taken.
- **Monument:** place on the top face of a block with 2 free blocks above (a synthetic `BlockPlaceEvent` is the protection
  check, so Towny applies); hit it to take it down (owner or `almanac.admin`). No per-player monument limit.
- **Admin extra:** `/almanac admin regrant <player> <reward>` re-queues a delivered reward (lost helmet or monument), since
  one-time rewards are otherwise never given twice.
- **Title:** Master Breeder shows through Names (`almanac-title`, priority 9) while the player owns the set; it
  is re-applied on join and on every pieces change.
- **sets.yml:** the bonus lines changed from "Coming soon" to the real text; as in phase 1 a live `sets.yml` must be
  replaced by hand, then `/almanac reload`.

Phase 3 (2026-10-22). No rate, set or bonus value changed; no stat buff anywhere.
- **Archivist's Blessing** is a per-activity flag (`prestige.blessings` in the player file: `farming`, `fishing`, `breeding`),
  granted by the same idempotent sync as the pending rewards (set completion, join, `/almanac claim`), so an activity finished
  before phase 3 is blessed on the next join. A blessing means all sets of the activity in `sets.yml` (farming 4, fishing 2,
  breeding 4). Like the reward flags it survives `admin reset`, so a reset never takes a title or aura back and a re-finish never
  grants it twice. Granting it announces it and equips the title and aura if the player had chosen none yet.
- **Auras: no reuse.** `endfight/.../reward/DragonAuraService` is bound to endfight's own `DragonAura` enum and
  `RewardProgressStore`, and an `:almanac` dependency on `:endfight` would be wrong, so Almanac has its own `reward/AuraService`.
  It keeps a map of only the online players who wear an aura and one repeating task (`aura.interval-ticks`, default 10) visits
  just those, so cost scales with wearers, not with the server. Verdant: composter leaves, happy-villager sparkles and gold dust.
  Deep: bubble pops, falling water and blue dust. Legends: gold dust, hearts and notes. Spectators and invisible players emit nothing.
- **Titles:** Master Breeder is now one of the choices rather than always shown. A player who never chose still sees Master
  Breeder while they own the set (unchanged behaviour); a choice (including "no title") is stored in `prestige.title`.
  Titles go through the same `almanac-title` Names prefix, so only one shows at a time.
- **Menu and command:** `/almanac prestige` (and a Titles and Auras button on the main page once the player has anything to
  choose) opens a 5-row page: titles, auras, "no title", "no aura", and the pet-skin button while the pick is unspent.
- **Cosmetics** are `PAPER` head items (HEAD equippable, no asset id, so no armour value) stamped with the custom_model_data
  string `cosmetic_almanac_<reward id>` (`cosmetic_almanac_verdant_wreath`, `_maritime_hat`, `_pastoral_headpiece`). The pack
  selects on that literal string in a new `assets/minecraft/items/paper.json`, whose fallback is the vanilla paper model, so
  plain paper is unchanged. This differs from the phase 2 unique items (`item_model` component) because 2.6 asks for the
  cosmetic-token wiring; nothing else about paper changes. They are delivered by `/almanac claim` like the phase 2 items and are
  never tradable.
- **Pet skin = vanilla variants, no fallback needed.** The 26.2 API has real variant setters (javap-checked): `Wolf.setVariant`
  (9 variants), `Cat.setCatType` (11), `Parrot.setVariant` (5). The pick is armed in the menu (in memory only, dropped on quit)
  and spent by right-clicking one of the player's own tamed pets of that kind: the variant is applied, the pet gets PDC
  `almanac:pet_skin` = the player's UUID, and `prestige.pet-skin` records the spent pick in the player file. Spent forever:
  surviving relog, `admin reset` and finishing the sets again; the pet must be tamed and owned by the clicker, so a wild or
  someone else's animal never takes it. Limits: a pet that later dies or is traded keeps or loses the coat with the animal and the
  pick does not come back; horses, llamas and other animals without a tame owner are not offered; whether Bedrock clients (Geyser)
  show the variants was not checked.
- **Config:** new keys `aura.interval-ticks` and the `messages.*` for the blessing, the three titles and the pet-skin flow; a live
  `config.yml` that lacks them falls back to the jar defaults.
- **Unverified (no 26.3 client):** the three headpiece models and icons, the aura particles' look and the pack's paper.json on a
  real client. The pack test checks that every cosmetic key the plugin stamps is selected, every model and texture resolves, every
  element is inside the model bounds and no worn element overlaps the skin's hat layer.

Phase 4 (2026-10-22). No rate, set or bonus value changed.
- **Trading as built** is section 2.9. Choices the contract left open: a gift is allowed (one side may offer nothing, but at
  least one piece must be on the table); at most 16 distinct pieces per side (the menu's offer slots); the request is an
  answer-by-command handshake with a clickable accept line, `trade.request-seconds` 60 and `trade.idle-seconds` 120; no
  distance or world requirement. New config: `trade.cooldown-hours` 24, `trade.block-same-ip` true, `trade.request-seconds`,
  `trade.idle-seconds`, plus `trade-*` and `reload-failed` messages (a live config without them falls back to the jar).
- **Same-IP rule limit:** it compares the connecting address the server sees. Players behind a shared proxy or tunnel look
  identical, and an address Paper cannot read (null) is never treated as a match.
- **A completed swap writes `trades.yml` after the collections.** If that one write fails the wait still holds until restart
  and the failure is logged; the swap itself is not undone.
- **Reload is all or nothing.** `/almanac reload` reads config.yml and sets.yml together; an unreadable file, or a sets.yml
  with no usable set, leaves the previous catalog and settings running and reports why (`Reloader`). A good reload cancels
  open trades. The aura and sparkle task intervals are read at startup only.
- **Catalog layout warnings** at load: a set with more than 7 pieces, a category with more than 7 sets, or more categories
  than the main page has buttons (3) is logged, because the menus show no more than that. (Category is an enum of three,
  so the last case cannot happen from sets.yml.)
- **Admin edits of an offline player** (`give`, `reset`, `regrant`) are saved and then released from the cache, and no
  name tag or aura is updated for someone who is not on the server.
- **Change listeners:** `AlmanacService.onChange` now accepts several listeners (titles and open trades both need it).
- **Angler's Instinct** scales the wait at `HIGHEST` priority so a plugin that pins the hook's wait absolutely at an earlier
  priority is scaled rather than overwritten.
- **Monument:** a hit on an already-removed hitbox is ignored, so a second hit in the same tick cannot hand the item out twice.
- **Swept, no change needed:** farming and fishing rolls are one per vanilla event with no cooldown by design (breeding has
  its 30 s window); claims, egg sales and pet skins already pay or spend in the same step they record it.

Follow-up (2026-10-22, after the final verify). No rate, set or bonus value changed.
- **Golden Eggs cannot be used as a gold nugget.** `GoldenEggListener` clears the result of any workbench or 2x2 recipe
  (`PrepareItemCraftEvent`), cancels a Crafter block (`CrafterCraftEvent`), a smelt (`BlockCookEvent`) and a smithing
  result (`PrepareSmithingEvent`) whenever an ingredient carries the `almanac:golden_egg` tag. `/almanac sell eggs` is
  unchanged. Anvil renames and dropping, trading in chests and so on are not recipes and stay allowed.
- **Config numbers are range-checked** at startup and on reload (`AlmanacConfig`). A value that is not a finite number
  uses the jar default; one outside its range is clamped; each logs a warning naming the key. Chances, caps, the shiny
  numbers and `missing-bias` are 0..1; the two collectible multipliers and the wool bonus 0..10; `merchants-eye-coin-bonus`
  0..2; the Angler wait multiplier 0.05..2; the goose scale 0.1..4; the lay interval is at least 0.01 minutes (the e2e suite
  uses 0.03), trade request and idle seconds and the two tick intervals at least 1; prices, daily cap, cooldowns and the reclaim wait at least 0. A bad number never fails a
  reload; an unreadable file still does, and reload stays all or nothing.
- **Testability seams:** `MonumentListener` takes the "block is passable" test and `GooseKeeper` the "keep this entity from
  despawning" action as constructor arguments (the plugin passes the real Bukkit calls), because MockBukkit implements
  neither `BlockMock.isPassable`, `setRemoveWhenFarAway` nor `setUnlimitedLifetime`. The 13 tests that skipped now run: the
  monument placement, no-room, protection, owner-only removal and double-hit guards and the goose duplicate removal.
- **Merchant's Eye for debtors:** the Market now measures the sale as the change in balance minus debt
  (`MerchantsEye.netWorth`), which moves by the whole sale whether Essentials' payout went to the balance or to the debt.
  The top-up still goes through the normal Vault deposit, so the debt-first rule in `docs/dragonballs.md` applies to the
  bonus too: a debtor's bonus pays their debt down, it never bypasses it.
