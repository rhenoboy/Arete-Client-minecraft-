import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { rm, writeFile } from "node:fs/promises";
import { after, before, test } from "node:test";
import { unstable_startWorker } from "wrangler";
import { mojang } from "./players.js";

const real = mojang();
const entry = new URL("started.js", import.meta.url);
let service;

before(async () => {
  await writeFile(entry, `import { serve } from "../src/players.js";
import { social } from "../src/social.js";
export { Players } from "../src/players.js";
export const Social = social(${JSON.stringify([real.publicKey])});
export default serve(${JSON.stringify([real.publicKey])});
`);
  service = await unstable_startWorker({
    config: new URL("../wrangler.jsonc", import.meta.url).pathname,
    entrypoint: entry.pathname,
    dev: { server: { port: 0 }, inspector: false, persist: false },
  });
  await service.ready;
});

after(async () => {
  await service.dispose();
  await rm(entry);
});

async function hello(player, changes) {
  const { text, signature } = player.message(changes);
  const answer = await service.fetch("http://localhost/hello", {
    method: "POST", body: text, headers: { "x-signature": signature },
  });
  return { status: answer.status, ...(await answer.json()) };
}

test("players see each other until one leaves", async () => {
  const [one, two] = [real.player(), real.player()];
  assert.deepEqual(await hello(one, { ask: [two.id] }), { status: 200, here: [] });
  assert.deepEqual(await hello(two, { ask: [one.id, randomUUID()] }), { status: 200, here: [one.id] });
  assert.deepEqual(await hello(one, { here: false }), { status: 200, here: [] });
  assert.deepEqual(await hello(two, { ask: [one.id] }), { status: 200, here: [] });
});

test("a fake player is refused", async () => {
  assert.equal((await hello(mojang().player())).status, 403);
});

test("everything else is refused", async () => {
  assert.equal((await service.fetch("http://localhost/hello")).status, 404);
  assert.equal((await service.fetch("http://localhost/hello", { method: "POST", body: "x".repeat(40_000) })).status, 413);
});

test("the number of players is there for everybody", async () => {
  const answer = await service.fetch("http://localhost/count");
  assert.deepEqual([answer.status, await answer.json()], [200, { playing: 0 }]);
  assert.equal((await service.fetch("http://localhost/count", { method: "POST", body: "" })).status, 404);
});
