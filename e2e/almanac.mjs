import fs from 'node:fs';
import path from 'node:path';
import { Vec3 } from 'vec3';
import {
  Rcon, assert, buildPlatform, createBot, nbtText, quit, randomOrigin, releasePlatform, runDir, sleep, teleport, waitFor,
  waitForLine,
} from './lib.mjs';

// Almanac (CoffiebagSupreme's End wish), phases 1 and 2: pieces drop from the three valid events and only
// those, land in the player's saved collection, /almanac browses them, Green Thumb adds an item to a
// harvest, and only ops can give or reset. The suite swaps in a test config where every roll hits
// (chances 1.0, no cap) so each valid event drops exactly one piece and each invalid one provably
// does not; the real rates and caps are covered by the unit tests. The original config is restored.
// Phase 2 adds: claiming the unique rewards (helmet, goose, monument), the goose laying and /almanac sell
// eggs, shiny babies (chance 1.0 here), the Keeper of the Herd wool bonus and the Master Breeder title.
// Phase 3 adds the Archivist's Blessing: the activity title and aura, the claimed headpiece, the
// title/aura menu, and the one-time pet skin on an owned wolf.
const PLATFORM_Y = 200;
const { bx: BX, bz: BZ } = randomOrigin();
const RUN = String(Math.floor(Math.random() * 10_000)).padStart(4, '0');
const NAME = `Almanac${RUN}`;
const OUTSIDER = `AlmOut${RUN}`;
const STRANGER = `AlmStr${RUN}`;

const configFile = path.join(runDir, 'plugins', 'Almanac', 'config.yml');
const playersDir = path.join(runDir, 'plugins', 'Almanac', 'players');
const originalConfig = fs.existsSync(configFile) ? fs.readFileSync(configFile, 'utf8') : null;

const TEST_CONFIG = `drops:
  farming: { common: 1.0, uncommon: 1.0, rare: 1.0, epic: 0, legendary: 0 }
  fishing: { common: 1.0, uncommon: 1.0, rare: 1.0, epic: 0, legendary: 0 }
  breeding: { common: 1.0, uncommon: 1.0, rare: 1.0, epic: 0, legendary: 0 }
  max-final-chance: 1.0
  # No 10 minute lock and no crop/time/weather fit, so every valid event drops exactly one piece.
  lock-minutes: 0
  ignore-restrictions: true
  missing-bias: 0.7
breeding:
  roll-cooldown-seconds: 30
bonuses:
  green-thumb-chance: 1.0
shiny:
  base: 1.0
  cap: 1.0
goose:
  # About two seconds, so the suite can watch an egg get laid.
  lay-interval-minutes: 0.03
`;
// Both bots connect from 127.0.0.1, so the same-IP rule is switched off for the trade itself.
const TRADE_CONFIG = `${TEST_CONFIG}trade:
  block-same-ip: false
`;
const tradesFile = path.join(runDir, 'plugins', 'Almanac', 'trades.yml');

const rcon = await Rcon.connect();
const bots = [];
const results = [];
async function step(name, fn) {
  await fn();
  results.push(name);
  console.log(`PASS ${name}`);
}

const titleOf = (window) => (typeof window?.title === 'string' ? window.title
  : `${nbtText(window?.title)} ${JSON.stringify(window?.title)}`);

function nextWindow(bot, timeoutMs = 5_000) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(`${bot.username}: no window opened`)), timeoutMs);
    bot.once('windowOpen', (window) => {
      clearTimeout(timer);
      resolve(window);
    });
  });
}

const foundCount = (bot) => bot.lines.filter((l) => /You found/.test(l)).length;

/** The player's saved file, parsed just enough: piece id to count. */
function savedPieces(bot) {
  const file = path.join(playersDir, `${bot.player.uuid}.yml`);
  if (!fs.existsSync(file)) return {};
  const pieces = {};
  let inPieces = false;
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    if (/^pieces:/.test(line)) inPieces = true;
    else if (/^\S/.test(line)) inPieces = false;
    else if (inPieces) {
      const m = line.match(/^\s+(\w+):\s*(\d+)/);
      if (m) pieces[m[1]] = Number(m[2]);
    }
  }
  return pieces;
}

async function reloadWith(text) {
  if (text === null) return;
  fs.writeFileSync(configFile, text);
  await rcon.command('almanac reload');
}

/** Places a crop on fresh farmland two blocks east of the bot and digs it. */
async function harvest(bot, crop, age) {
  const x = BX + 2;
  const y = PLATFORM_Y + 1;
  await rcon.command(`minecraft:setblock ${x} ${PLATFORM_Y} ${BZ} minecraft:farmland`);
  await rcon.command(`minecraft:setblock ${x} ${y} ${BZ} minecraft:${crop}[age=${age}]`);
  // Drops land on the crop's block; the bot picks them up only from right beside it.
  await teleport(rcon, bot, BX + 1.5, y, BZ + 0.5);
  const block = bot.blockAt(new Vec3(x, y, BZ));
  assert(block && block.name === crop, `${crop} placed (got ${block?.name})`);
  await bot.dig(block, true);
  await sleep(600);
  // Drops can land a block off on a cold chunk; standing where the crop was sweeps them up.
  await teleport(rcon, bot, x + 0.5, y, BZ + 0.5);
  await sleep(900);
}

async function breedPair(bot, dx) {
  const z = BZ - 4;
  await rcon.command(`minecraft:summon minecraft:cow ${BX + dx} ${PLATFORM_Y + 1} ${z} {Tags:["almanac_e2e"],Age:0}`);
  await rcon.command(`minecraft:summon minecraft:cow ${BX + dx + 1} ${PLATFORM_Y + 1} ${z} {Tags:["almanac_e2e"],Age:0}`);
  await sleep(500);
  await teleport(rcon, bot, BX + dx, PLATFORM_Y + 1, z + 2);
  for (const cow of Object.values(bot.entities).filter((e) => e.name === 'cow' && e.position.distanceTo(bot.entity.position) < 6).slice(-2)) {
    await bot.lookAt(cow.position.offset(0, 0.7, 0), true);
    await bot.activateEntity(cow);
    await sleep(300);
  }
  // The baby is the only cow without the tag.
  await waitFor(async () => /Test passed/.test(await rcon.command(
    `minecraft:execute if entity @e[type=minecraft:cow,tag=!almanac_e2e,x=${BX + dx},y=${PLATFORM_Y + 1},z=${z},distance=..3]`)), 'a baby cow was born', 30_000);
}

try {
  assert(originalConfig !== null, `Almanac loaded on the e2e server (no ${configFile})`);
  await reloadWith(TEST_CONFIG);
  await buildPlatform(rcon, BX, BZ, PLATFORM_Y);
  const bot = await createBot(NAME);
  bots.push(bot);
  await rcon.command(`minecraft:gamemode survival ${NAME}`);
  await rcon.command(`minecraft:clear ${NAME}`);
  await teleport(rcon, bot, BX, PLATFORM_Y + 1, BZ);
  await rcon.command(`almanac admin reset ${NAME}`);

  await step('admin give puts a piece in the collection, tells the player and saves it', async () => {
    const before = bot.lines.length;
    await rcon.command(`almanac admin give ${NAME} gt_trowel`);
    await waitForLine(bot, /Worn Trowel/, 5_000, before);
    await waitFor(() => savedPieces(bot).gt_trowel === 1, 'gt_trowel saved to disk');
  });

  await step('/almanac browses categories, sets and pieces and backs out', async () => {
    let opened = nextWindow(bot);
    bot.chat('/almanac');
    let window = await opened;
    assert(/Almanac/.test(titleOf(window)) && !/Almanac:/.test(titleOf(window)), `main page (got ${titleOf(window)})`);

    opened = nextWindow(bot);
    await bot.clickWindow(10, 0, 0);
    window = await opened;
    assert(/Almanac: Farming/.test(titleOf(window)), `farming page (got ${titleOf(window)})`);

    opened = nextWindow(bot);
    await bot.clickWindow(10, 0, 0);
    window = await opened;
    assert(/Almanac: Green Thumb/.test(titleOf(window)), `set page (got ${titleOf(window)})`);
    assert(window.slots[10]?.name === 'iron_shovel', `owned piece shows its icon (got ${window.slots[10]?.name})`);
    assert(window.slots[11]?.name === 'gray_stained_glass_pane', `missing piece is greyed (got ${window.slots[11]?.name})`);
    const locked = JSON.stringify(window.slots[11]);
    assert(/Hint: dawn, or dusk\./.test(locked), `a locked piece hints only its time (got ${locked.slice(0, 400)})`);
    assert(!/beetroot|wheat|torchflower/i.test(locked.replace(/"name":"gray_stained_glass_pane"/, '')), 'the hint never names a crop');

    opened = nextWindow(bot);
    await bot.clickWindow(22, 0, 0);
    window = await opened;
    assert(/Almanac: Farming/.test(titleOf(window)), `back to farming (got ${titleOf(window)})`);
    bot.closeWindow(window);
  });

  await step('a fully grown crop drops a piece into storage, an immature one never does', async () => {
    const before = foundCount(bot);
    await harvest(bot, 'wheat', 3);
    assert(foundCount(bot) === before, 'immature wheat rolled nothing');
    await harvest(bot, 'wheat', 7);
    await waitForLine(bot, /You found/, 5_000);
    assert(foundCount(bot) === before + 1, 'mature wheat rolled exactly one piece');
    const saved = savedPieces(bot);
    assert(Object.keys(saved).length === 2, `two pieces saved now (got ${JSON.stringify(saved)})`);
  });

  await step('Green Thumb adds one item to a harvest, and only with the whole set', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    await harvest(bot, 'wheat', 7);
    const single = bot.inventory.count(bot.registry.itemsByName.wheat.id);
    assert(single === 1, `one wheat without Green Thumb (got ${single})`);

    for (const id of ['gt_trowel', 'gt_seed_pouch', 'gt_watering_can', 'gt_sprout_charm']) {
      await rcon.command(`almanac admin give ${NAME} ${id}`);
    }
    await rcon.command(`minecraft:clear ${NAME}`);
    await harvest(bot, 'wheat', 7);
    const wheat = bot.inventory.count(bot.registry.itemsByName.wheat.id);
    assert(wheat === 2, `two wheat with Green Thumb (got ${wheat})`);
  });

  await step('a caught fish drops a fishing piece', async () => {
    await rcon.command(`minecraft:fill ${BX + 3} ${PLATFORM_Y} ${BZ + 3} ${BX + 6} ${PLATFORM_Y} ${BZ + 6} minecraft:water`);
    await rcon.command(`minecraft:give ${NAME} minecraft:fishing_rod`);
    await sleep(500);
    await bot.equip(bot.registry.itemsByName.fishing_rod.id, 'hand');
    await bot.lookAt(new Vec3(BX + 4.5, PLATFORM_Y + 1, BZ + 4.5), true);
    const before = foundCount(bot);
    await Promise.race([bot.fish(), sleep(100_000).then(() => { throw new Error('nothing bit within 100 s'); })]);
    await waitFor(() => foundCount(bot) === before + 1, 'one piece for the catch', 5_000);
  });

  await step('a baby bred by the player drops a breeding piece, and the cooldown stops an immediate second roll', async () => {
    await rcon.command(`minecraft:give ${NAME} minecraft:wheat 16`);
    await sleep(500);
    await bot.equip(bot.registry.itemsByName.wheat.id, 'hand');
    const before = foundCount(bot);
    await breedPair(bot, 0);
    await waitFor(() => foundCount(bot) === before + 1, 'the first baby rolled a piece', 20_000);

    await breedPair(bot, -5);
    await sleep(8_000);
    assert(foundCount(bot) === before + 1, 'a second baby inside the 30 s cooldown rolled nothing');
  });

  await step('pieces persist in the player file with their counts', async () => {
    const saved = savedPieces(bot);
    assert(saved.gt_trowel >= 1, `gt_trowel saved (got ${JSON.stringify(saved)})`);
    assert(Object.values(saved).every((n) => n >= 1), 'every saved count is positive');
  });

  await step('only ops can give or reset: a normal player is refused', async () => {
    const outsider = await createBot(OUTSIDER);
    bots.push(outsider);
    await rcon.command(`minecraft:gamemode survival ${OUTSIDER}`);
    outsider.chat(`/almanac admin give ${OUTSIDER} gt_trowel`);
    outsider.chat(`/almanac admin reset ${NAME}`);
    await sleep(1_500);
    assert(Object.keys(savedPieces(outsider)).length === 0, 'outsider got no piece');
    assert(Object.keys(savedPieces(bot)).length > 0, 'the farmer was not reset');
  });

  // ---- phase 2: unique rewards ----
  const giveSet = async (ids) => {
    for (const id of ids) await rcon.command(`almanac admin give ${NAME} ${id}`);
  };
  const KEEPER_HERD = ['kh_cowbell', 'kh_salt_lick', 'kh_horn_comb', 'kh_leather_halter', 'kh_antler_crest'];
  const KEEPER_FLOCK = ['kf_shepherds_crook', 'kf_wool_spindle', 'kf_feather_quill', 'kf_egg_basket', 'kf_golden_feather'];
  const MASTER_BREEDER = ['mbr_pedigree_scroll', 'mbr_breeding_ring', 'mbr_stud_book', 'mbr_champion_ribbon', 'mbr_blessed_cradle'];
  const hasItem = async (predicate) => /Test passed/.test(await rcon.command(`minecraft:execute if items entity ${NAME} container.* ${predicate}`));
  const helmetItem = 'minecraft:paper[minecraft:item_model="claudesmp:almanac/antler_helmet"]';
  const eggItem = 'minecraft:gold_nugget[minecraft:item_model="claudesmp:almanac/golden_egg"]';
  const monumentItem = 'minecraft:paper[minecraft:item_model="claudesmp:almanac/breeding_monument"]';

  await step('Keeper of the Herd: completing the set queues a helmet, /almanac claim delivers it once, and it wears on the head', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    const before = bot.lines.length;
    await giveSet(KEEPER_HERD);
    await waitForLine(bot, /A reward is waiting: Antlered Helmet/, 5_000, before);
    assert(!(await hasItem(helmetItem)), 'no helmet before claiming');

    const mark = bot.lines.length;
    bot.chat('/almanac claim');
    await waitForLine(bot, /You claimed Antlered Helmet/, 5_000, mark);
    await waitFor(() => hasItem(helmetItem), 'the helmet is in the inventory');

    const again = bot.lines.length;
    bot.chat('/almanac claim');
    await waitForLine(bot, /nothing to claim/, 5_000, again);
    const count = await rcon.command(`minecraft:clear ${NAME} ${helmetItem} 0`);
    assert(/Found 1 matching|1 item/.test(count), `exactly one helmet after two claims (got: ${count})`);

    const slot = bot.inventory.items().find((i) => i.name === 'paper');
    assert(slot, 'the helmet shows up as a paper item for the client');
    await bot.equip(slot, 'head');
    await waitFor(async () => /Test passed/.test(await rcon.command(`minecraft:execute if items entity ${NAME} armor.head ${helmetItem}`)),
      'the helmet equips to the head slot', 5_000);
  });

  // The fishing step turned the east corner of the platform into a pool, so the sheep stand west.
  await step('Keeper of the Herd: shearing a sheep with hand shears gives at least 2 wool each time (base 1-3 plus half again)', async () => {
    await rcon.command(`minecraft:give ${NAME} minecraft:shears`);
    await sleep(500);
    await bot.equip(bot.registry.itemsByName.shears.id, 'hand');
    for (let i = 0; i < 4; i++) {
      await rcon.command(`minecraft:clear ${NAME} #minecraft:wool`);
      await teleport(rcon, bot, BX - 3, PLATFORM_Y + 1, BZ + 3);
      await rcon.command(`minecraft:summon minecraft:sheep ${BX - 3} ${PLATFORM_Y + 1} ${BZ + 4} {Tags:["almanac_e2e"],NoAI:1b}`);
      await sleep(600);
      // The newest sheep: the client can still list the one killed last round.
      const sheep = Object.values(bot.entities).filter((e) => e.name === 'sheep').sort((a, b) => b.id - a.id)[0];
      await bot.lookAt(sheep.position.offset(0, 0.6, 0), true);
      await bot.activateEntity(sheep);
      await sleep(1_000);
      // Count what the shear dropped, picked up or not: pickup timing on a busy server is not what is tested.
      await sleep(1_000);
      const ground = await rcon.command(`minecraft:execute as @e[type=minecraft:item,x=${BX - 3},y=${PLATFORM_Y + 1},z=${BZ + 4},distance=..8] run data get entity @s Item`);
      const onGround = [...ground.matchAll(/_wool", count: (\d+)/g)].reduce((n, m) => n + Number(m[1]), 0);
      const held = bot.inventory.items().filter((it) => it.name.endsWith('_wool')).reduce((n, it) => n + it.count, 0);
      const wool = onGround + held;
      assert(wool >= 2, `sheep ${i + 1} gave ${wool} wool, a Keeper of the Herd gets at least 2 (ground ${ground})`);
      await rcon.command(`minecraft:kill @e[type=minecraft:item,x=${BX - 3},y=${PLATFORM_Y + 1},z=${BZ + 4},distance=..8]`);
      await rcon.command('minecraft:kill @e[type=minecraft:sheep,tag=almanac_e2e]');
    }
  });

  await step('Keeper of the Flock: /almanac claim spawns an owned invulnerable goose that lays a golden egg, and /almanac sell eggs pays 100 each', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    await teleport(rcon, bot, BX, PLATFORM_Y + 1, BZ);
    await giveSet(KEEPER_FLOCK);
    const mark = bot.lines.length;
    bot.chat('/almanac claim');
    await waitForLine(bot, /You claimed Golden Goose/, 5_000, mark);
    const near = `minecraft:execute at ${NAME} if entity @e[type=minecraft:chicken,distance=..8,nbt={Invulnerable:1b}]`;
    await waitFor(async () => /Test passed/.test(await rcon.command(near)), 'an invulnerable chicken beside the owner');
    const name = await rcon.command(`minecraft:execute at ${NAME} as @e[type=minecraft:chicken,distance=..8,limit=1] run data get entity @s CustomName`);
    assert(/Golden Goose/.test(name), `the goose is named (got ${name})`);

    const second = bot.lines.length;
    bot.chat('/almanac claim');
    await waitForLine(bot, /Golden Goose is alive/, 5_000, second);

    // The goose wanders off, so a laid egg may be out of the owner's reach: wait for it, then walk onto it.
    const laid = `@e[type=minecraft:item,x=${BX},y=${PLATFORM_Y + 1},z=${BZ},distance=..40,nbt={Item:{id:"minecraft:gold_nugget"}},limit=1,sort=nearest]`;
    await waitFor(async () => (await hasItem(eggItem)) || /Test passed/.test(await rcon.command(`minecraft:execute if entity ${laid}`)),
      'the goose laid a golden egg', 30_000);
    // The goose keeps wandering and laying, so walk onto the nearest egg until one is picked up.
    await waitFor(async () => {
      if (await hasItem(eggItem)) return true;
      await rcon.command(`minecraft:tp ${NAME} ${laid}`).catch(() => {});
      await sleep(1_200);
      return hasItem(eggItem);
    }, 'the owner picked the golden egg up', 30_000);
    await rcon.command(`essentials:eco set ${NAME} 0`);
    const sell = bot.lines.length;
    bot.chat('/almanac sell eggs');
    const line = await waitForLine(bot, /Sold (\d+) golden egg/, 5_000, sell);
    const sold = Number(line.match(/Sold (\d+) golden egg/)[1]);
    await sleep(500);
    const balance = await rcon.command(`essentials:balance ${NAME}`);
    const coins = Number(((balance.match(/\$([\d,]+(?:\.\d+)?)/) ?? [])[1] ?? '').replace(/,/g, ''));
    assert(coins === sold * 100, `${sold} eggs paid ${sold * 100} coins (balance said: ${balance})`);
    assert(!(await hasItem(eggItem)), 'the sold eggs left the inventory');
  });

  await step('a shiny roll marks the baby with a Shiny name and the PDC tag', async () => {
    // Fresh cows only: the bot breeds the two nearest, so the earlier steps' animals must be gone.
    await rcon.command(`minecraft:kill @e[type=minecraft:cow,x=${BX},y=${PLATFORM_Y + 1},z=${BZ},distance=..40]`);
    await rcon.command(`minecraft:give ${NAME} minecraft:wheat 8`);
    await sleep(500);
    await bot.equip(bot.registry.itemsByName.wheat.id, 'hand');
    await breedPair(bot, -7);
    const baby = `@e[type=minecraft:cow,tag=!almanac_e2e,x=${BX - 7},y=${PLATFORM_Y + 1},z=${BZ - 4},distance=..3,limit=1]`;
    const customName = await rcon.command(`minecraft:execute as ${baby} run data get entity @s CustomName`);
    assert(/Shiny/.test(customName), `the baby is named Shiny (got ${customName})`);
    assert(/Test passed/.test(await rcon.command(`minecraft:execute if entity @e[type=minecraft:cow,tag=!almanac_e2e,x=${BX - 7},y=${PLATFORM_Y + 1},z=${BZ - 4},distance=..3,nbt={BukkitValues:{"almanac:shiny":1b}}]`)),
      'the almanac:shiny tag is on the baby');
  });

  await step('Master Breeder: the set shows the title in chat and /almanac claim hands over the monument, which only its owner can take down', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    const before = bot.lines.length;
    await giveSet(MASTER_BREEDER);
    await waitForLine(bot, /A reward is waiting: Breeding Monument/, 5_000, before);
    const mark = bot.lines.length;
    bot.chat('title check');
    await waitForLine(bot, /Master Breeder.*title check/, 5_000, mark);

    bot.chat('/almanac claim');
    await waitFor(() => hasItem(monumentItem), 'the monument item arrived');

    const px = BX - 6;
    await rcon.command(`minecraft:setblock ${px} ${PLATFORM_Y + 1} ${BZ} minecraft:stone`);
    await teleport(rcon, bot, px + 2.5, PLATFORM_Y + 1, BZ + 0.5);
    await bot.equip(bot.inventory.items().find((i) => i.name === 'paper'), 'hand');
    const stone = bot.blockAt(new Vec3(px, PLATFORM_Y + 1, BZ));
    await bot.lookAt(stone.position.offset(0.5, 1, 0.5), true);
    await bot.activateBlock(stone, new Vec3(0, 1, 0));
    const hitbox = `@e[type=minecraft:interaction,x=${px},y=${PLATFORM_Y + 2},z=${BZ},distance=..3]`;
    const display = `@e[type=minecraft:item_display,x=${px},y=${PLATFORM_Y + 2},z=${BZ},distance=..3]`;
    const present = async (selector) => /Test passed/.test(await rcon.command(`minecraft:execute if entity ${selector}`));
    await waitFor(() => present(hitbox), 'a monument hitbox stands on the stone');
    assert(await present(display), 'its display too');
    assert(!(await hasItem(monumentItem)), 'placing used the item');

    const outsider = await createBot(STRANGER);
    bots.push(outsider);
    await rcon.command(`minecraft:gamemode survival ${STRANGER}`);
    await teleport(rcon, outsider, px + 1.5, PLATFORM_Y + 1, BZ + 0.5);
    const strangerHit = outsider.lines.length;
    const nearestInteraction = (b) => Object.values(b.entities).filter((e) => e.name === 'interaction')
      .sort((x, y) => x.position.distanceTo(b.entity.position) - y.position.distanceTo(b.entity.position))[0];
    const theirs = nearestInteraction(outsider);
    assert(theirs, 'the outsider sees the hitbox');
    await outsider.lookAt(theirs.position.offset(0, 0.7, 0), true);
    // A freshly joined bot can swing before the server accepts it; swing until the refusal arrives.
    await waitFor(async () => {
      outsider.attack(theirs);
      await sleep(700);
      return outsider.lines.slice(strangerHit).some((l) => /Only its owner/.test(l));
    }, `the stranger was told only the owner can take it down (stranger at ${outsider.entity.position}, hitbox at ${theirs.position}, lines ${outsider.lines.slice(-3)})`, 15_000);
    assert(await present(hitbox), 'the stranger could not take it down');

    const mine = nearestInteraction(bot);
    await bot.lookAt(mine.position.offset(0, 0.7, 0), true);
    bot.attack(mine);
    await waitFor(async () => !(await present(hitbox)), 'the owner took the monument down');
    await waitFor(() => hasItem(monumentItem), 'the owner got the item back');
    assert(!(await present(display)), 'the display left with it');
  });

  // ---- phase 3: Archivist's Blessing ----
  const ANGLERS = ['ai_cork_float', 'ai_tackle_box', 'ai_silver_lure', 'ai_tideglass'];
  const MERCHANTS = ['me_brass_scale', 'me_ledger_page', 'me_trade_seal', 'me_pearl_abacus'];
  const TIDECALLERS = ['tc_conch_shell', 'tc_driftwood_charm', 'tc_coral_comb', 'tc_sea_glass', 'tc_kraken_tooth'];
  const HEARTHWATER = ['hw_reed_basket', 'hw_cave_lantern', 'hw_frost_hook', 'hw_mangrove_idol', 'hw_moonlit_pearl'];
  const GENTLE_HAND = ['gh_soft_brush', 'gh_feed_bucket', 'gh_lullaby_whistle', 'gh_warm_blanket'];
  const headpiece = (name) => `minecraft:paper[minecraft:custom_model_data={strings:["cosmetic_almanac_${name}"]}]`;
  const savedFile = (b) => {
    const file = path.join(playersDir, `${b.player.uuid}.yml`);
    return fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '';
  };
  const prestigeSlots = { hideTitle: 15, noAura: 24, petSkin: 31 };

  await step('Fishing blessing: all four fishing sets grant the title and aura, and the headpiece is claimed once and worn on the head', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    const before = bot.lines.length;
    await giveSet(ANGLERS);
    await giveSet(MERCHANTS);
    await giveSet(TIDECALLERS);
    await sleep(1_500);
    assert(!/Archivist's Blessing: Master of the Deep/.test(bot.lines.slice(before).join(' ')), 'three sets are not enough for the blessing');
    await giveSet(HEARTHWATER);
    await waitForLine(bot, /Archivist's Blessing: Master of the Deep/, 5_000, before);
    await waitFor(() => /blessings:\s*\n\s*- fishing/.test(savedFile(bot)), 'the blessing flag is saved');
    assert(/aura: deep/.test(savedFile(bot)), 'the deep aura equipped itself');

    const mark = bot.lines.length;
    bot.chat('title check');
    await waitForLine(bot, /Master of the Deep.*title check/, 5_000, mark);

    bot.chat('/almanac claim');
    await waitFor(() => hasItem(headpiece('maritime_hat')), 'the maritime hat is in the inventory');
    const again = bot.lines.length;
    bot.chat('/almanac claim');
    // This player also owns Keeper of the Flock, so a repeat claim reports the goose instead of "nothing".
    await waitForLine(bot, /Golden Goose is alive/, 5_000, again);
    const count = await rcon.command(`minecraft:clear ${NAME} ${headpiece('maritime_hat')} 0`);
    assert(/Found 1 matching|1 item/.test(count), `exactly one hat after two claims (got: ${count})`);

    const hat = bot.inventory.items().find((i) => i.name === 'paper');
    await bot.equip(hat, 'head');
    await waitFor(async () => /Test passed/.test(await rcon.command(`minecraft:execute if items entity ${NAME} armor.head ${headpiece('maritime_hat')}`)),
      'the hat equips to the head slot', 5_000);
    const armor = await rcon.command(`minecraft:attribute ${NAME} minecraft:armor get`);
    assert(/is 0(\.0)?$/.test(armor.trim()), `the hat gives no armour (got ${armor})`);
  });

  await step('/almanac prestige picks the worn title and aura, and the choice is saved', async () => {
    const opened = nextWindow(bot);
    bot.chat('/almanac prestige');
    const window = await opened;
    assert(/Titles and Auras/.test(titleOf(window)), `prestige page (got ${titleOf(window)})`);

    // Slots 10 and 11 hold Master Breeder and Master of the Deep, in that order.
    await bot.clickWindow(prestigeSlots.hideTitle, 0, 0);
    await sleep(500);
    const mark = bot.lines.length;
    bot.chat('plain check');
    const plain = await waitForLine(bot, /plain check/, 5_000, mark);
    assert(!/Master of the Deep|Master Breeder/.test(plain), `no title after hiding it (got ${plain})`);
    await sleep(500);
    assert(/title: none/.test(savedFile(bot)), 'the hidden title is saved');

    await bot.clickWindow(11, 0, 0);
    await sleep(500);
    const next = bot.lines.length;
    bot.chat('worn check');
    await waitForLine(bot, /Master of the Deep.*worn check/, 5_000, next);

    // Let the server finish its atomic file replace before reading: on Windows a read that overlaps the move makes the save fail.
    await bot.clickWindow(prestigeSlots.noAura, 0, 0);
    await sleep(1_000);
    assert(/aura: none/.test(savedFile(bot)), 'turning the aura off is saved');
    await bot.clickWindow(19, 0, 0);
    await sleep(1_000);
    assert(/aura: deep/.test(savedFile(bot)), 'wearing the deep aura is saved');
    bot.closeWindow(window);
  });

  await step('Breeding blessing: Shepherd of Legends grants the pastoral headpiece, and the one-time pet skin recolours one owned wolf', async () => {
    await rcon.command(`minecraft:clear ${NAME}`);
    const before = bot.lines.length;
    await giveSet(GENTLE_HAND);
    await waitForLine(bot, /Archivist's Blessing: Shepherd of Legends/, 5_000, before);
    await waitForLine(bot, /give one pet a new coat/, 5_000, before);

    const claimed = bot.lines.length;
    bot.chat('/almanac claim');
    await waitForLine(bot, /You claimed Pastoral Headpiece/, 5_000, claimed);
    assert(await hasItem(headpiece('pastoral_headpiece')), 'the pastoral headpiece is in the inventory');

    const hex = bot.player.uuid.replace(/-/g, '');
    const ints = [0, 8, 16, 24].map((i) => Number(BigInt.asIntN(32, BigInt(`0x${hex.slice(i, i + 8)}`))));
    await teleport(rcon, bot, BX - 3, PLATFORM_Y + 1, BZ + 3);
    await rcon.command(`minecraft:summon minecraft:wolf ${BX - 3} ${PLATFORM_Y + 1} ${BZ + 4} {Tags:["almanac_e2e","almanac_pet"],NoAI:1b,Owner:[I;${ints.join(',')}]}`);
    await sleep(600);
    const pet = '@e[type=minecraft:wolf,tag=almanac_pet,limit=1]';
    const variantBefore = await rcon.command(`minecraft:data get entity ${pet} variant`);
    assert(!/snowy/.test(variantBefore), `the wolf starts un-snowy (got ${variantBefore})`);

    // Menu path: prestige -> Pet skin -> Wolf -> the sixth coat (Snowy).
    let opened = nextWindow(bot);
    bot.chat('/almanac prestige');
    let window = await opened;
    assert(window.slots[prestigeSlots.petSkin]?.name === 'bone', `the pet skin button shows (got ${window.slots[prestigeSlots.petSkin]?.name})`);
    opened = nextWindow(bot);
    await bot.clickWindow(prestigeSlots.petSkin, 0, 0);
    window = await opened;
    opened = nextWindow(bot);
    await bot.clickWindow(11, 0, 0);
    window = await opened;
    assert(/Pet Skin/.test(titleOf(window)), `skin list (got ${titleOf(window)})`);
    const armed = bot.lines.length;
    await bot.clickWindow(15, 0, 0);
    await waitForLine(bot, /Right-click one of your own tamed pets/, 5_000, armed);

    const wolf = Object.values(bot.entities).filter((e) => e.name === 'wolf').sort((a, b) => b.id - a.id)[0];
    assert(wolf, 'the bot sees the wolf');
    await bot.lookAt(wolf.position.offset(0, 0.5, 0), true);
    await bot.activateEntity(wolf);
    await waitForLine(bot, /Your pet now wears the Snowy Wolf coat/, 5_000, armed);
    const variantAfter = await rcon.command(`minecraft:data get entity ${pet} variant`);
    assert(/snowy/.test(variantAfter), `the wolf is snowy now (got ${variantAfter})`);
    assert(/pet-skin:\s*\n\s*variant: wolf_snowy/.test(savedFile(bot)), 'the spent pick is saved');

    // Spent: the button is gone and the menu offers no way to arm another pick.
    opened = nextWindow(bot);
    bot.chat('/almanac prestige');
    window = await opened;
    assert(window.slots[prestigeSlots.petSkin]?.name === 'black_stained_glass_pane', `no pet skin button once spent (got ${window.slots[prestigeSlots.petSkin]?.name})`);
    bot.closeWindow(window);
  });

  await step('trading: same-IP is refused, then a two-bot trade swaps spares, starts the 24 h wait and persists it', async () => {
    const partner = await createBot(OUTSIDER);
    bots.push(partner);
    await rcon.command(`minecraft:gamemode survival ${OUTSIDER}`);
    await teleport(rcon, partner, BX + 3.5, PLATFORM_Y + 1, BZ + 3.5);
    await rcon.command(`almanac admin reset ${NAME}`);
    await rcon.command(`almanac admin reset ${OUTSIDER}`);
    await rcon.command(`almanac admin give ${NAME} gt_trowel`);
    await rcon.command(`almanac admin give ${NAME} gt_trowel`);
    await rcon.command(`almanac admin give ${OUTSIDER} mb_field_notes`);
    await rcon.command(`almanac admin give ${OUTSIDER} mb_field_notes`);
    await sleep(500);

    // Both bots share 127.0.0.1, so the default rule blocks the request.
    let mark = bot.lines.length;
    bot.chat(`/almanac trade ${OUTSIDER}`);
    await waitForLine(bot, /same connection/, 5_000, mark);

    await reloadWith(TRADE_CONFIG);
    const slotOf = (window, itemName, from) => window.slots.findIndex((it, i) => i >= from && it && it.name === itemName);
    const mine = nextWindow(bot);
    const theirs = nextWindow(partner);
    bot.chat(`/almanac trade ${OUTSIDER}`);
    await waitForLine(partner, /wants to trade/, 5_000, 0);
    partner.chat(`/almanac trade ${NAME}`);
    const myWindow = await mine;
    const partnerWindow = await theirs;
    assert(/Almanac trade/.test(titleOf(myWindow)), `trade screen (got ${titleOf(myWindow)})`);

    await bot.clickWindow(slotOf(myWindow, 'iron_shovel', 36), 0, 0);
    await partner.clickWindow(slotOf(partnerWindow, 'writable_book', 36), 0, 0);
    await sleep(500);
    await bot.clickWindow(13, 0, 0);
    await sleep(500);
    assert(savedPieces(bot).gt_trowel === 2, 'one confirmation changes nothing');
    await partner.clickWindow(13, 0, 0);
    await waitFor(() => savedPieces(bot).mb_field_notes === 1 && savedPieces(bot).gt_trowel === 1, 'the pieces moved on disk');
    await waitFor(() => savedPieces(partner).gt_trowel === 1 && savedPieces(partner).mb_field_notes === 1, 'the partner file matches');
    await waitFor(() => fs.existsSync(tradesFile), 'the pair wait is saved in trades.yml');

    mark = bot.lines.length;
    bot.chat(`/almanac trade ${OUTSIDER}`);
    await waitForLine(bot, /already traded/, 5_000, mark);
    await reloadWith(TEST_CONFIG);
  });

  await step('admin reset empties the collection on disk', async () => {
    await rcon.command(`almanac admin reset ${NAME}`);
    await waitFor(() => Object.keys(savedPieces(bot)).length === 0, 'collection file emptied');
  });

  console.log(`\nAlmanac e2e: ${results.length} passed`);
} catch (error) {
  console.error(`FAIL after ${results.length} passed: ${error.message}`);
  process.exitCode = 1;
} finally {
  for (const type of ['chicken', 'sheep', 'wolf', 'interaction', 'item_display']) {
    await rcon.command(`minecraft:kill @e[type=minecraft:${type},x=${BX},y=${PLATFORM_Y + 1},z=${BZ},distance=..40]`).catch(() => {});
  }
  await rcon.command('minecraft:kill @e[type=minecraft:cow,x=' + BX + ',y=' + (PLATFORM_Y + 1) + ',z=' + BZ + ',distance=..40]').catch(() => {});
  await rcon.command('minecraft:kill @e[type=minecraft:item,x=' + BX + ',y=' + PLATFORM_Y + ',z=' + BZ + ',distance=..20]').catch(() => {});
  if (originalConfig !== null) {
    fs.writeFileSync(configFile, originalConfig);
    await rcon.command('almanac reload').catch(() => {});
  }
  await releasePlatform(rcon, BX, BZ);
  await quit(...bots);
  await sleep(200);
  rcon.close();
}
