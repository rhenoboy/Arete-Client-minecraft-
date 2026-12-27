import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { test } from "node:test";
import { read } from "../src/message.js";
import { mojang } from "./players.js";

const real = mojang();
const keys = [mojang().publicKey, real.publicKey];
const refused = (sent, status, now) => assert.rejects(read(sent.text, sent.signature, keys, now), { status });

test("a player's own message is read", async () => {
  const player = real.player();
  const other = randomUUID();
  const { text, signature } = player.message({ ask: [other] });
  assert.deepEqual(await read(text, signature, keys), { player: player.id, here: true, ask: [other] });
});

test("nobody can speak for another player", async () => {
  await refused(real.player().message({ player: randomUUID() }), 403);
});

test("a key that Mojang did not sign is refused", async () => {
  await refused(mojang().player().message(), 403);
});

test("a changed message is refused", async () => {
  const { text, signature } = real.player().message();
  await refused({ text: text.replace('"here":true', '"here":false'), signature }, 403);
});

test("an old key or an old message is refused", async () => {
  await refused(real.player(randomUUID(), Date.now() - 1).message(), 403);
  await refused(real.player().message(), 409, Date.now() + 11 * 60_000);
});

test("nonsense is refused", async () => {
  const player = real.player();
  await refused({ text: "{", signature: "" }, 400);
  await refused({ text: "null", signature: "" }, 400);
  await refused(player.message({ ask: ["x"] }), 400);
  await refused(player.message({ ask: Array(251).fill(randomUUID()) }), 400);
  await refused(player.message({ key: "AAAA" }), 403);
  await refused({ text: player.message().text, signature: null }, 400);
});
