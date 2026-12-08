/**
 * Writes the OpenAPI 3.1 spec (generated from the Zod route schemas) to
 * shared/openapi/openapi.json. `--check` fails if the committed file is stale
 * (CI runs this so the contract in shared/ never drifts from the code).
 */
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import path from "node:path";
import { API_VERSION, createApp } from "../src/app";

const out = path.join(import.meta.dirname, "../../shared/openapi/openapi.json");
const doc = createApp().getOpenAPI31Document({
  openapi: "3.1.0",
  info: {
    title: "Rank Zero API",
    version: API_VERSION,
    description: "Backend for Rank Zero, the fitness RPG. Everyone starts at zero.",
  },
});
const json = JSON.stringify(doc, null, 2) + "\n";

if (process.argv.includes("--check")) {
  let current = "";
  try {
    current = readFileSync(out, "utf8");
  } catch {
    /* missing file counts as stale */
  }
  if (current !== json) {
    console.error("shared/openapi/openapi.json is out of date. Run `npm run openapi` and commit the result.");
    process.exit(1);
  }
  console.info("OpenAPI spec is up to date.");
} else {
  mkdirSync(path.dirname(out), { recursive: true });
  writeFileSync(out, json);
  console.info(`Wrote ${path.relative(process.cwd(), out)}`);
}
