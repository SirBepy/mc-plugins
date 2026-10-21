import fs from 'node:fs';
import path from 'node:path';
import { Vec3 } from 'vec3';
import {
  Rcon, assert, buildPlatform, createBot, nbtText, quit, randomOrigin, releasePlatform, runDir, sleep, teleport, waitFor,
  waitForLine,
} from './lib.mjs';

// Almanac (CoffiebagSupreme's End wish), phase 1: pieces drop from the three valid events and only
// those, land in the player's saved collection, /almanac browses them, Green Thumb adds an item to a
// harvest, and only ops can give or reset. The suite swaps in a test config where every roll hits
// (chances 1.0, no cap) so each valid event drops exactly one piece and each invalid one provably
// does not; the real rates and caps are covered by the unit tests. The original config is restored.
const PLATFORM_Y = 200;
const { bx: BX, bz: BZ } = randomOrigin();
const RUN = String(Math.floor(Math.random() * 10_000)).padStart(4, '0');
const NAME = `Almanac${RUN}`;
const OUTSIDER = `AlmOut${RUN}`;

const configFile = path.join(runDir, 'plugins', 'Almanac', 'config.yml');
const playersDir = path.join(runDir, 'plugins', 'Almanac', 'players');
const originalConfig = fs.existsSync(configFile) ? fs.readFileSync(configFile, 'utf8') : null;

const TEST_CONFIG = `drops:
  farming: { common: 1.0, uncommon: 1.0, rare: 1.0 }
  fishing: { common: 1.0, uncommon: 1.0, rare: 1.0 }
  breeding: { common: 1.0, uncommon: 1.0, rare: 1.0 }
  max-final-chance: 1.0
  missing-bias: 0.7
breeding:
  roll-cooldown-seconds: 30
bonuses:
  green-thumb-chance: 1.0
`;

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
  await sleep(1_500);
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
    const breedPair = async (dx) => {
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
    };
    const before = foundCount(bot);
    await breedPair(0);
    await waitFor(() => foundCount(bot) === before + 1, 'the first baby rolled a piece', 20_000);

    await breedPair(-5);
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

  await step('admin reset empties the collection on disk', async () => {
    await rcon.command(`almanac admin reset ${NAME}`);
    await waitFor(() => Object.keys(savedPieces(bot)).length === 0, 'collection file emptied');
  });

  console.log(`\nAlmanac e2e: ${results.length} passed`);
} catch (error) {
  console.error(`FAIL after ${results.length} passed: ${error.message}`);
  process.exitCode = 1;
} finally {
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
