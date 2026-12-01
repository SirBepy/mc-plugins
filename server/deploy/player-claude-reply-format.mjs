// The pure half of claude-reply.mjs (argument parsing and the tellraw text), kept free of any panel
// access so player-claude-reply-format.test.mjs runs without server/secrets.properties.

const PLAYER_PATTERN = /^\.?[A-Za-z0-9_]{1,17}$/;
export const MAX_MESSAGE_LENGTH = 400;

// The same dark_green tag / green body the Dragon Balls dragon speaks in (DragonSpeech.java), so a
// /shenron answer reads like the dragon. /claude answers are deliberately plain: no persona.
const PERSONAS = {
  shenron: { tag: "Shenron tells you: ", tagColor: "dark_green", bodyColor: "green" },
  claude: { tag: "Claude: ", tagColor: "light_purple", bodyColor: "white" },
};

export const MODES = Object.keys(PERSONAS);

/** `mode` is the inbox entry's mode; anything else (an old entry without one) is Shenron. */
export function buildTellrawCommand(target, message, mode = "shenron") {
  const persona = PERSONAS[mode];
  if (!persona) throw new Error(`unknown mode "${mode}": use ${MODES.join(" or ")}`);
  const json = JSON.stringify([
    "",
    { text: persona.tag, color: persona.tagColor, bold: true },
    { text: message, color: persona.bodyColor },
  ]);
  return `tellraw ${target} ${json}`;
}

export function parseArgs(argv) {
  let all = false;
  let dryRun = false;
  let mode = "shenron";
  // Flags are read only up to the first non-flag word (the player, or the message with --all), so
  // a reply that happens to contain "--all" or "--mode" can never broadcast or switch persona.
  let i = 0;
  for (; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "--all") all = true;
    else if (arg === "--dry-run") dryRun = true;
    else if (arg === "--mode") mode = argv[++i];
    else break;
  }
  const rest = argv.slice(i);
  if (!MODES.includes(mode)) {
    throw new Error(`--mode must be ${MODES.join(" or ")}, got "${mode}"`);
  }

  let target;
  let messageWords;
  if (all) {
    target = "@a";
    messageWords = rest;
  } else {
    [target, ...messageWords] = rest;
  }

  if (!all) {
    if (!target) {
      throw new Error("missing <player> (or pass --all to broadcast)");
    }
    if (!PLAYER_PATTERN.test(target)) {
      throw new Error(`invalid player name "${target}": must match ${PLAYER_PATTERN}`);
    }
  }

  const message = messageWords.join(" ");
  if (message.length < 1 || message.length > MAX_MESSAGE_LENGTH) {
    throw new Error(`message must be 1-${MAX_MESSAGE_LENGTH} characters, got ${message.length}`);
  }

  return { target, message, mode, dryRun };
}
