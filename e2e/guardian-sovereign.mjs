import {
  Rcon, assert, buildPlatform, createBot, quit, randomOrigin, releasePlatform, sleep, teleport, waitFor,
} from './lib.mjs';

// The rebuilt Void Sovereign, fought by one bot inside a registered arena through
// /guardianadmin test: the body is the rig's item displays (14 parts on Normal, 20 on Mythic) on an
// invisible base Enderman, the Bedrock stand-in (a second Enderman) is hidden from a Java client, the
// Enderman never teleports on its own (it stays on the platform), the attack loop hurts the bot within
// seconds of the rise (not only after half health), killing the boss removes every fight entity and
// drops nothing because test fights pay out nothing, and in the last phase the false copies it raises stay
// within their cap and are gone with the fight.
const PLATFORM_Y = 200;
const { bx: BX, bz: BZ } = randomOrigin();
const BOT = `Sovereign${Math.floor(Math.random() * 1e6)}`;
// buildPlatform lays a 17x17 floor centered on (BX, BZ); the arena covers it.
const ARENA = { x1: BX - 8, z1: BZ - 8, x2: BX + 8, z2: BZ + 8 };
const NEAR = `x=${BX},y=${PLATFORM_Y + 1},z=${BZ},distance=..30`;

const rcon = await Rcon.connect();
const bots = [];
const results = [];
async function step(name, fn) {
  await fn();
  results.push(name);
  console.log(`PASS ${name}`);
}

const count = async (selector) => Number((await rcon.command(`minecraft:execute if entity ${selector}`))
  .match(/count: (\d+)/i)?.[1] ?? 0);
const displays = () => count(`@e[type=item_display,tag=minibosses.fight_temp,${NEAR}]`);
const boss = `@e[type=enderman,tag=!minibosses.fight_temp,${NEAR},limit=1]`;

/** The boss's position from its saved data: [x, y, z]. */
async function bossPos() {
  const reply = await rcon.command(`minecraft:data get entity ${boss} Pos`);
  const numbers = [...reply.matchAll(/(-?\d+(?:\.\d+)?)d/g)].map((m) => Number(m[1]));
  assert(numbers.length === 3, `a position in the reply: ${reply}`);
  return numbers;
}

async function rise(tier) {
  const reply = await rcon.command(`guardianadmin test void_sovereign ${tier}`);
  await waitFor(async () => (await count(boss)) === 1, `a ${tier} Sovereign rose (${reply})`);
}

async function slay() {
  await rcon.command(`minecraft:kill ${boss}`);
  await waitFor(async () => (await count(`@e[tag=minibosses.fight_temp,${NEAR}]`)) === 0,
    'every fight entity is gone', 10_000);
}

try {
  await buildPlatform(rcon, BX, BZ, PLATFORM_Y);
  const bot = await createBot(BOT);
  bots.push(bot);
  await rcon.command(`minecraft:gamemode survival ${BOT}`);
  await rcon.command(`minecraft:clear ${BOT}`);
  // The Sovereign's mark kills an unarmoured bot in a few hits; keep it alive (mild Resistance still lets
  // damage through for the attack-loop step) and out of the slowness it leaves.
  await rcon.command(`minecraft:effect give ${BOT} minecraft:resistance 600 1 true`);
  await rcon.command(`minecraft:effect give ${BOT} minecraft:regeneration 600 2 true`);
  await rcon.command(`guardianadmin arena set void_sovereign world ${ARENA.x1} ${PLATFORM_Y} ${ARENA.z1} ${ARENA.x2} ${PLATFORM_Y + 20} ${ARENA.z2}`);
  await teleport(rcon, bot, BX + 4, PLATFORM_Y + 1, BZ + 4);

  await step('a Normal test Sovereign rises with its 14-part body on an invisible base', async () => {
    await rise('normal');
    await waitFor(async () => (await displays()) === 14, 'the Normal rig has 14 item displays');
    const effects = await rcon.command(`minecraft:data get entity ${boss} active_effects`);
    assert(/invisibility/.test(effects), `the base Enderman is invisible: ${effects}`);
  });

  await step('the Bedrock stand-in exists on the server but a Java client never sees it', async () => {
    assert((await count(`@e[type=enderman,tag=minibosses.stand_in,${NEAR}]`)) === 1, 'one stand-in Enderman');
    await sleep(1_500);
    const seen = Object.values(bot.entities).filter((e) => e.name === 'enderman');
    assert(seen.length === 1, `the bot sees only the boss Enderman, not the stand-in (saw ${seen.length})`);
  });

  await step('the Enderman never teleports away on its own', async () => {
    let last = await bossPos();
    for (let second = 0; second < 8; second++) {
      await sleep(1_000);
      const now = await bossPos();
      const moved = Math.hypot(now[0] - last[0], now[2] - last[2]);
      assert(moved < 6, `the boss walked ${moved.toFixed(1)} blocks in a second, a teleport would be more`);
      assert(now[0] >= ARENA.x1 - 1 && now[0] <= ARENA.x2 + 2 && now[2] >= ARENA.z1 - 1 && now[2] <= ARENA.z2 + 2,
        `the boss is still on the platform: ${now}`);
      last = now;
    }
  });

  await step('the attack loop hurts the bot within seconds of the rise', async () => {
    let last = bot.health;
    let hurt = false;
    bot.on('health', () => {
      if (bot.health < last) hurt = true;
      last = bot.health;
    });
    await waitFor(() => hurt, `the bot took damage (health ${bot.health})`, 25_000);
  });

  await step('killing a test Sovereign removes the body and stand-in and drops nothing', async () => {
    await slay();
    await sleep(500);
    assert((await count(`@e[type=item,${NEAR}]`)) === 0, 'a test fight drops no loot');
  });

  await step('a Mythic test Sovereign wears its 20-part body', async () => {
    await teleport(rcon, bot, BX + 4, PLATFORM_Y + 1, BZ + 4);
    await rise('mythic');
    await waitFor(async () => (await displays()) === 20, 'the Mythic rig has 20 item displays');
  });

  await step('in its last phase the Mythic Sovereign keeps its false copies within the cap and leaves none behind', async () => {
    // Health 100 of 520 is the third phase, where the false copies, the wells and the fracture are all in play.
    // A copy is a fight entity of its own (an Enderman tagged rig_double with a full set of part displays), at
    // most four alive at once; whether one is raised in the time is chance, so the cap is the thing watched.
    const copies = `@e[type=enderman,tag=minibosses.rig_double,${NEAR}]`;
    await rcon.command(`minecraft:data merge entity ${boss} {Health:100f}`);
    for (let second = 0; second < 40; second++) {
      await sleep(1_000);
      assert((await count(copies)) <= 4, 'at most four false copies are alive at once');
      assert((await displays()) <= 20 * 5, 'the boss and four copies have at most 100 part displays between them');
    }
    await slay();
    assert((await count(copies)) === 0, 'no false copy outlives the fight');
  });

  console.log(`\nGuardian Sovereign e2e: ${results.length} passed`);
} catch (error) {
  console.error(`FAIL after ${results.length} passed: ${error.message}`);
  process.exitCode = 1;
} finally {
  await rcon.command(`minecraft:kill @e[type=enderman,${NEAR}]`).catch(() => {});
  await rcon.command(`minecraft:kill @e[tag=minibosses.fight_temp,${NEAR}]`).catch(() => {});
  await rcon.command('guardianadmin arena clear void_sovereign').catch(() => {});
  await releasePlatform(rcon, BX, BZ);
  await quit(...bots);
  rcon.close();
}
