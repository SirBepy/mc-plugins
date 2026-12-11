#!/usr/bin/env node
// The listener's way back to the cosmetic brief page (docs/player-claude.md "Web requests").
//
//   node server/deploy/brief.mjs new-item <player> <name> [--spec JSON]
//       creates an item and prints its secret link
//   node server/deploy/brief.mjs show <k>
//   node server/deploy/brief.mjs version <k> --note "..." [--preview-url URL] [--spec JSON] [--building] [--request <id>] [--model <id>]
//       next version. The first one (v1) needs no request and is free; every later one needs --request
//       <id> of a picked request, counts a round (cap 8) and uses that request up. --spec is
//       {size 50..150 (percent), h -20..20, t -30..30, main "#rrggbb", trim "#rrggbb"}.
//       --model names the page's 3D model (samurai-kabuto, samurai-chestplate-shogun, samurai-chestplate-lacing)
//   node server/deploy/brief.mjs update-version <k> <n> [--note ..] [--preview-url ..] [--spec JSON] [--model <id>] [--building | --done-building]
//   node server/deploy/brief.mjs done <k> <requestId>
//   node server/deploy/brief.mjs approve <k>
//   node server/deploy/brief.mjs sync-players [<player>]
//       rebuilds the public per-player lists behind mc.sirbepy.dev/cosmetics/find/ (every write above
//       already does it for that player; this is for the first run and manual fixes). Holds no item key.
//
// Needs the Firebase service-account key (brief-firestore.mjs). Output is one JSON object.

import { parseArgs } from "node:util";
import { clientFromKeyFile } from "./brief-firestore.mjs";
import { BriefError, addVersion, approveItem, itemLink, markDone, newItem, showItem, syncAllPlayers, syncPlayer, updateVersion } from "./brief-ops.mjs";

const USAGE = "usage: node server/deploy/brief.mjs new-item|show|version|update-version|done|approve|sync-players ...";

function json(text, flag) {
  if (text === undefined) return undefined;
  try {
    const v = JSON.parse(text);
    if (v && typeof v === "object" && !Array.isArray(v)) return v;
  } catch {
    /* falls through */
  }
  throw new BriefError(`${flag} must be a JSON object`);
}

async function main(argv) {
  const { values, positionals } = parseArgs({
    args: argv,
    allowPositionals: true,
    options: {
      spec: { type: "string" }, note: { type: "string" }, "preview-url": { type: "string" },
      building: { type: "boolean" }, "done-building": { type: "boolean" }, request: { type: "string" }, model: { type: "string" },
    },
  });
  const [cmd, ...pos] = positionals;
  // --building sets the flag, --done-building clears it (update-version); neither leaves it alone.
  const buildingFlag = values.building ? true : values["done-building"] ? false : undefined;
  const client = clientFromKeyFile();
  switch (cmd) {
    case "new-item": {
      if (pos.length !== 2) throw new BriefError("new-item <player> <name> [--spec JSON]");
      return newItem(client, { player: pos[0], name: pos[1], spec: json(values.spec, "--spec") });
    }
    case "show":
      return showItem(client, pos[0]);
    case "version": {
      const r = await addVersion(client, pos[0], {
        note: values.note, previewUrl: values["preview-url"], spec: json(values.spec, "--spec"),
        building: buildingFlag ?? false, requestId: values.request ?? null, model: values.model,
      });
      return { ...r, link: itemLink(pos[0]) };
    }
    case "update-version":
      return updateVersion(client, pos[0], Number(pos[1]), {
        note: values.note, previewUrl: values["preview-url"], spec: json(values.spec, "--spec"), building: buildingFlag, model: values.model,
      });
    case "done":
      await markDone(client, pos[0], pos[1]);
      return { done: pos[1] };
    case "approve":
      await approveItem(client, pos[0]);
      return { approved: pos[0] };
    case "sync-players":
      return pos[0] ? syncPlayer(client, pos[0]) : syncAllPlayers(client);
    default:
      throw new BriefError(USAGE);
  }
}

try {
  console.log(JSON.stringify(await main(process.argv.slice(2))));
} catch (err) {
  console.error(err.message);
  process.exit(err instanceof BriefError ? 2 : 1);
}
