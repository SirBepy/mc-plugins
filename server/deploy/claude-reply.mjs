#!/usr/bin/env node
// Sends one reply into chat as a tellraw, via the same Space-Node panel console API
// kinetic.mjs's own `cmd` subcommand uses (see cmdConsole, exported from kinetic.mjs for this).
// This script can only ever build and send that one tellraw; it takes no other console command.
//
// Usage: node server/deploy/claude-reply.mjs [--mode shenron|claude] <player> <message...>
//        node server/deploy/claude-reply.mjs [--mode shenron|claude] --all <message...>   (sends to @a)
//        node server/deploy/claude-reply.mjs [--mode ...] [--all] [--dry-run] <player|message...>
//   Flags (--mode, --all, --dry-run) go first; everything after the player is message text, even a "--all".
//   --mode       the persona the reply is shown as, copied from the inbox entry being answered:
//                  shenron (default, also for an entry with no mode)  "Shenron tells you: ..." in the dragon's greens
//                  claude                                              "Claude: ..." in plain white, no roleplay
//   <player>     a Java name or a Floodgate (Bedrock) name, which starts with '.'
//   <message...> 1-400 characters, joined with spaces; may contain quotes/backslashes/newlines
//   --all        broadcast to @a instead of a single player (no <player> argument then)
//   --dry-run    print the exact console command instead of sending it

import { cmdConsole } from "./kinetic.mjs";
import { buildTellrawCommand, parseArgs } from "./player-claude-reply-format.mjs";

async function main() {
  const { target, message, mode, dryRun } = parseArgs(process.argv.slice(2));
  const command = buildTellrawCommand(target, message, mode);
  if (dryRun) {
    console.log(command);
    return;
  }
  await cmdConsole(command);
}

try {
  await main();
} catch (err) {
  console.error(err.message);
  process.exit(1);
}
