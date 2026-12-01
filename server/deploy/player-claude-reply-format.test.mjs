// node --test server/deploy/player-claude-reply-format.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { buildTellrawCommand, parseArgs } from "./player-claude-reply-format.mjs";

const tellraw = (command) => JSON.parse(command.slice(command.indexOf("[")));

test("a shenron reply reads 'Shenron tells you:' in the dragon's greens", () => {
  const command = buildTellrawCommand("Steve", "Your wish is heard.", "shenron");
  assert.ok(command.startsWith("tellraw Steve "));
  assert.deepEqual(tellraw(command), [
    "",
    { text: "Shenron tells you: ", color: "dark_green", bold: true },
    { text: "Your wish is heard.", color: "green" },
  ]);
});

test("a claude reply is plain 'Claude:' with no persona colours", () => {
  assert.deepEqual(tellraw(buildTellrawCommand("SirBepy", "Done.", "claude")), [
    "",
    { text: "Claude: ", color: "light_purple", bold: true },
    { text: "Done.", color: "white" },
  ]);
});

test("no mode means shenron, like an old inbox entry", () => {
  assert.equal(buildTellrawCommand("Steve", "hi"), buildTellrawCommand("Steve", "hi", "shenron"));
});

test("an unknown mode is refused instead of picking a persona", () => {
  assert.throws(() => buildTellrawCommand("Steve", "hi", "porunga"), /unknown mode/);
});

test("message text can't inject formatting: it only ever lands in a JSON string", () => {
  const command = buildTellrawCommand("Steve", 'a "quote" \\ and \n newline', "claude");
  assert.equal(tellraw(command)[2].text, 'a "quote" \\ and \n newline');
});

test("--mode is parsed out and the rest is player + message", () => {
  assert.deepEqual(parseArgs(["--mode", "claude", "SirBepy", "on", "it"]), {
    target: "SirBepy", message: "on it", mode: "claude", dryRun: false,
  });
});

test("the default mode is shenron and --all drops the player", () => {
  assert.deepEqual(parseArgs(["--all", "--dry-run", "hello", "all"]), {
    target: "@a", message: "hello all", mode: "shenron", dryRun: true,
  });
});

test("flag words inside the reply text are just text, never a broadcast or a persona switch", () => {
  assert.deepEqual(parseArgs(["Steve", "use", "--all", "and", "--mode", "claude", "--dry-run"]), {
    target: "Steve", message: "use --all and --mode claude --dry-run", mode: "shenron", dryRun: false,
  });
  assert.deepEqual(parseArgs(["--all", "say", "--mode", "x"]), {
    target: "@a", message: "say --mode x", mode: "shenron", dryRun: false,
  });
});

test("a bad --mode, bad player or empty message is rejected", () => {
  assert.throws(() => parseArgs(["--mode", "dragon", "Steve", "hi"]), /--mode must be/);
  assert.throws(() => parseArgs(["--mode"]), /--mode must be/);
  assert.throws(() => parseArgs(["bad name!", "hi"]), /invalid player name/);
  assert.throws(() => parseArgs(["Steve"]), /message must be 1-400/);
  assert.throws(() => parseArgs([]), /missing <player>/);
});
