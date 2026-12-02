// node --test server/market-prices/generate.test.mjs
// Checks the recipe pricing on small fixtures, and the committed prices.yml for gaps. Regenerating
// needs the 26.3 client jar, so this reads the committed output instead of running generate.mjs.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { FUEL, computePrices, resolveTags } from './pricing.mjs';
import { CURSES, enchantmentPrices } from './raw-prices.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const tags = resolveTags(new Map([
  ['logs', ['minecraft:oak_log', '#minecraft:birch_logs']],
  ['birch_logs', ['minecraft:birch_log']],
]));

test('tags resolve through nested tags', () => {
  assert.deepEqual([...tags.get('logs')].sort(), ['birch_log', 'oak_log']);
});

test('a recipe costs its inputs divided by what it makes, using the cheapest tag member', () => {
  const recipes = [
    { type: 'minecraft:crafting_shapeless', ingredients: ['#minecraft:logs'], result: { id: 'minecraft:planks', count: 4 } },
    { type: 'minecraft:crafting_shaped', pattern: ['#', '#'], key: { '#': 'minecraft:planks' }, result: { id: 'minecraft:stick', count: 4 } },
    { type: 'minecraft:smelting', ingredient: 'minecraft:raw', result: { id: 'minecraft:ingot' } },
  ];
  const prices = computePrices(recipes, tags, { oak_log: 2, birch_log: 1, raw: 1 });
  assert.equal(prices.get('planks'), 0.25); // the $1 birch log, not the $2 oak
  assert.equal(prices.get('stick'), 0.125);
  assert.equal(prices.get('ingot'), 1 + FUEL);
});

test('fixed prices win over recipes, and the cheaper of two recipes is used', () => {
  const recipes = [
    { type: 'minecraft:crafting_shapeless', ingredients: ['minecraft:a'], result: { id: 'minecraft:b' } },
    { type: 'minecraft:crafting_shapeless', ingredients: ['minecraft:c', 'minecraft:c'], result: { id: 'minecraft:b' } },
    { type: 'minecraft:crafting_shapeless', ingredients: ['minecraft:a'], result: { id: 'minecraft:fixed' } },
  ];
  const prices = computePrices(recipes, tags, { a: 5, c: 1, fixed: 9 });
  assert.equal(prices.get('b'), 2);
  assert.equal(prices.get('fixed'), 9);
});

test('special recipes that make no new item are ignored', () => {
  const recipes = [{ type: 'minecraft:crafting_special_repairitem' }];
  assert.equal(computePrices(recipes, tags, {}).size, 0);
});

const yml = readFileSync(join(here, '..', '..', 'market', 'src', 'main', 'resources', 'prices.yml'), 'utf8');
const section = (name) => Object.fromEntries([...yml.split(`\n${name}:\n`)[1].split(/\n[a-z]/)[0]
  .matchAll(/^ {2}([a-z0-9_]+): ([\d.]+)$/gm)].map((m) => [m[1], Number(m[2])]));
const items = section('items');

test('prices.yml prices every item with a positive number', () => {
  assert.ok(Object.keys(items).length > 1400, `only ${Object.keys(items).length} items`);
  for (const [id, price] of Object.entries(items)) assert.ok(price > 0, `${id} costs ${price}`);
});

test('market items are twice their stall base and hand-gathered items stay dearer than farm output', () => {
  assert.equal(items.diamond, 22);
  assert.equal(items.raw_iron, 1.375);
  assert.equal(items.raw_copper, 0.44);
  assert.equal(items.oak_log, 0.9);
  assert.equal(items.stripped_oak_log, items.oak_log);
  // Tall-tree logs pay half, Nether stems 20% over a log, and stripping keeps each one's price.
  for (const log of ['spruce_log', 'jungle_log', 'dark_oak_log', 'pale_oak_log']) {
    assert.equal(items[log], items.oak_log / 2, log);
    assert.equal(items[`stripped_${log}`], items[log], `stripped_${log}`);
  }
  for (const stem of ['crimson_stem', 'warped_stem']) {
    assert.ok(Math.abs(items[stem] - items.oak_log * 1.2) < 1e-4, stem);
    assert.equal(items[`stripped_${stem}`], items[stem], `stripped_${stem}`);
  }
  assert.ok(Math.abs(items.iron_ingot - (items.raw_iron + FUEL)) < 1e-4, 'an ingot costs its smelted raw ore');
  assert.ok(items.netherite_ingot > 200);
});

test('food from the Farmer and Fishmonger stalls pays double (cod and salmon excepted), and what is made from it follows', () => {
  // Farmer prices carry a further 25% (2026-12-02).
  assert.equal(items.wheat, 0.25);
  assert.equal(items.pumpkin, 0.5);
  assert.equal(items.melon_slice, 0.1);
  assert.equal(items.cod, 0.25, 'cod and salmon came back down to $8 a stack (2026-10-09)');
  assert.equal(items.pufferfish, 2);
  assert.equal(items.sugar_cane, 0.05, 'sugar cane is not food and was never doubled');
  assert.equal(items.ink_sac, 0.2, 'ink sacs are not food and keep their price');
  assert.ok(Math.abs(items.bread - 3 * items.wheat) < 1e-4, 'bread is three wheat');
  assert.ok(Math.abs(items.hay_block - 9 * items.wheat) < 1e-4, 'a hay bale is nine wheat');
  assert.equal(items.carved_pumpkin, items.pumpkin, 'carving is a shears click');
});

test('every spawn-market item is suggested at twice its current stall price (rerun generate.mjs after a stall change)', () => {
  const stalls = readFileSync(join(here, '..', '..', 'market', 'src', 'main', 'resources', 'stalls.yml'), 'utf8');
  const aliases = { membrane: 'phantom_membrane', withersskull: 'wither_skeleton_skull', torchseeds: 'torchflower_seeds' };
  for (const [, item, amount, price] of stalls.matchAll(/\{item: ([a-z_]+), amount: (\d+), price: ([\d.]+)\}/g)) {
    const id = aliases[item] ?? item;
    assert.ok(Math.abs(items[id] - (2 * Number(price)) / Number(amount)) < 1e-4, `${id}: ${items[id]} vs stall ${price}/${amount}`);
  }
});

test('creative-only items are untradeable, not priced', () => {
  const untradeable = yml.split('\nuntradeable:\n')[1];
  for (const id of ['cow_spawn_egg', 'command_block', 'bedrock', 'barrier']) {
    assert.ok(untradeable.includes(`  - ${id}\n`), id);
    assert.ok(!(id in items), id);
  }
});

test('an enchantment is priced at its max level by table rarity, treasure 1.5x, Mending by hand, curses skipped', () => {
  const defs = new Map([
    ['sharpness', { weight: 10, max_level: 5 }], ['unbreaking', { weight: 5, max_level: 3 }],
    ['fortune', { weight: 2, max_level: 3 }], ['silk_touch', { weight: 1, max_level: 1 }],
    ['swift_sneak', { weight: 1, max_level: 3 }], ['mending', { weight: 2, max_level: 1 }],
    ['vanishing_curse', { weight: 1, max_level: 1 }],
  ]);
  const prices = enchantmentPrices(defs, new Set(['swift_sneak', 'mending', 'vanishing_curse']), new Set(['vanishing_curse']));
  assert.deepEqual(prices, {
    fortune: { maxLevel: 3, price: 40 }, mending: { maxLevel: 1, price: 100 }, sharpness: { maxLevel: 5, price: 20 },
    silk_touch: { maxLevel: 1, price: 60 }, swift_sneak: { maxLevel: 3, price: 90 }, unbreaking: { maxLevel: 3, price: 30 },
  });
  assert.throws(() => enchantmentPrices(new Map([['new_curse', { weight: 1, max_level: 1 }]]), new Set(), new Set(['new_curse'])));
});

test('prices.yml prices every vanilla enchantment by max level, and only the curses multiply', () => {
  const enchants = Object.fromEntries([...yml.split('\nenchantments:\n')[1].split(/\n[a-z#]/)[0]
    .matchAll(/^ {2}([a-z_]+): \{max-level: (\d+), price: ([\d.]+)\}$/gm)].map((m) => [m[1], { max: Number(m[2]), price: Number(m[3]) }]));
  assert.ok(Object.keys(enchants).length >= 40, `only ${Object.keys(enchants).length} enchantments`);
  assert.deepEqual(enchants.mending, { max: 1, price: 100 });
  assert.deepEqual(enchants.sharpness, { max: 5, price: 20 });
  assert.deepEqual(enchants.protection, { max: 4, price: 20 });
  assert.deepEqual(enchants.silk_touch, { max: 1, price: 60 });
  for (const curse of Object.keys(CURSES)) assert.ok(!(curse in enchants), curse);
  assert.deepEqual(section('curses'), CURSES);
  // A max-level enchantment never costs less than the lowest tier, $20: a diamond's suggested price
  // when the tiers were set (2026-10-08). Diamonds rose 10% on 2026-10-09; the tiers stayed.
  for (const [id, { price }] of Object.entries(enchants)) assert.ok(price >= 20, `${id} ${price}`);
});
