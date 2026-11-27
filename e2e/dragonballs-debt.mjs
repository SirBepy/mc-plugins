import { assert, createBot, quit, sleep, waitFor, waitForLine } from './lib.mjs';
import { openSuite } from './dragonballs-lib.mjs';

// Debt curses (docs/dragonballs.md "Nether and End dragons"): an unpaid wish cost puts a tiered
// potion curse on the debtor while they are online. The unit tests cover tier math, the creative
// skip and the pay-down lapse; this checks the real server wiring end to end: the repeating task,
// the ledger, and the status text.
//
// The debtor is its own throwaway bot, never DBHunter: debt makes every shop refuse, and the other
// dragonballs suites buy radars as the hunter. It can't pay the debt back (Essentials' `eco` and
// `/pay` skip the Vault decorator that pays debt down, and no admin command clears a ledger entry),
// so the debt only grows across runs. Each step therefore charges just the gap up to its tier (read
// from `dragonballs debt`), which keeps reruns on the same run-e2e world passing.
const DEBTOR = 'DBDebtor';
const { rcon, step, plain, finish } = await openSuite('DragonBalls debt curse');
let debtor;

// One effect per query: RCON cuts a long `active_effects` list off with "...", so a regex over the
// whole list misses effects past the first.
async function hasEffect(id) {
  const out = plain(await rcon.command(
    `minecraft:data get entity ${DEBTOR} active_effects[{id:"minecraft:${id}"}].id`));
  // A miss echoes the queried path back ("Found no elements matching ..."), so a plain substring
  // test on the id would always pass.
  return out.includes(`minecraft:${id}`) && !/no elements/i.test(out);
}

const debtLine = async () => plain(await rcon.command(`dragonballs debt ${DEBTOR}`));

async function owed() {
  const m = (await debtLine()).match(/owes (\d+(?:\.\d+)?)/);
  return m ? Number(m[1]) : 0;
}

/** Charges the debtor up to `target` coins owed; the debtor has no money, so all of it becomes debt. */
async function chargeUpTo(target) {
  const gap = target - await owed();
  if (gap > 0) await rcon.command(`dragonballs:shenron charge ${DEBTOR} ${gap}`);
}

try {
  debtor = await createBot(DEBTOR);
  await rcon.command(`minecraft:gamemode survival ${DEBTOR}`);
  await rcon.command(`eco set ${DEBTOR} 0`);

  await step('30,000 owed puts Slowness on the debtor and shows tier 1', async () => {
    if (await owed() >= 60000) return; // an earlier run already pushed past this tier
    await chargeUpTo(30000);
    await waitFor(() => hasEffect('slowness'), 'slowness applied', 15_000);
    assert(!await hasEffect('mining_fatigue'), 'no mining fatigue at tier 1');
    const line = await debtLine();
    assert(/curse tier 1 of 4/.test(line), `debt line names tier 1 (got ${line.trim()})`);
  });

  await step('60,000 owed adds Mining Fatigue', async () => {
    if (await owed() >= 90000) return;
    await chargeUpTo(60000);
    await waitFor(() => hasEffect('mining_fatigue'), 'mining fatigue applied', 15_000);
    assert(/curse tier 2 of 4/.test(await debtLine()), 'debt line names tier 2');
  });

  await step('120,000 owed adds Weakness and Hunger at the top tier', async () => {
    await chargeUpTo(120000);
    await waitFor(() => hasEffect('hunger'), 'hunger applied', 15_000);
    assert(await hasEffect('weakness'), 'weakness applied');
    assert(/curse tier 4 of 4/.test(await debtLine()), 'debt line names tier 4');
  });

  await step('/balance shows the debt after Essentials\' own line', async () => {
    // The e2e world's default group has no Essentials balance node; live players do.
    await rcon.command(`lp user ${DEBTOR} permission set essentials.balance true`);
    await sleep(3000); // LuckPerms applies it off-thread and RCON never sees its reply
    const since = debtor.lines.length;
    debtor.chat('/balance');
    const line = await waitForLine(debtor, /You owe Shenron \d/, 10_000, since);
    assert(/Slowness II, Mining Fatigue II, Weakness I, Hunger I/.test(line), `names the tier 4 curse (got ${line})`);
    const own = debtor.lines.slice(since).findIndex((l) => /Balance:/i.test(l));
    assert(own >= 0 && own < debtor.lines.slice(since).findIndex((l) => /You owe Shenron/.test(l)),
      'the debt line comes after Essentials\' balance line');
  });

  await quit(debtor);
  await finish();
} catch (error) {
  if (debtor) await quit(debtor).catch(() => {});
  await finish(error);
}
