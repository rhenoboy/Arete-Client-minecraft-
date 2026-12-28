import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { rm, writeFile } from "node:fs/promises";
import { after, before, test } from "node:test";
import { unstable_startWorker } from "wrangler";
import { mojang } from "./players.js";

const real = mojang();
const entry = new URL("started-social.js", import.meta.url);
const open = [];
let service;
let address;

before(async () => {
  await writeFile(entry, `import { serve } from "../src/players.js";
import { social } from "../src/social.js";
export { Players } from "../src/players.js";
const keys = ${JSON.stringify([real.publicKey])};
export class Social extends social(keys) {
  later(time) { return this.alarm(null, Date.now() + time); }
}
const service = serve(keys, 0);
export default {
  async fetch(request, env) {
    const later = new URL(request.url).searchParams.get("later");
    if (later) {
      await env.SOCIAL.getByName("all").later(Number(later));
      return new Response("ok");
    }
    return service.fetch(request, env);
  },
};
`);
  service = await unstable_startWorker({
    config: new URL("../wrangler.jsonc", import.meta.url).pathname,
    entrypoint: entry.pathname,
    dev: { server: { port: 0 }, inspector: false, persist: false },
  });
  await service.ready;
  address = new URL("/social", await service.url).href.replace("http", "ws");
});

after(async () => {
  open.forEach((game) => game.socket.close());
  await service.dispose();
  await rm(entry);
});

const later = (minutes) => service.fetch(`http://localhost/?later=${minutes * 60_000}`);

/** A game that is connected. `until` waits for a message that fits. */
async function connect(player, login = (nonce) => player.login(nonce)) {
  const socket = new WebSocket(address);
  const game = { id: player.id, socket, got: [], state: null, closed: null };
  let wake = () => {};
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    game.state = message.state ?? game.state;
    game.got.push(message);
    wake();
  };
  socket.onclose = ({ code }) => {
    game.closed = code;
    wake();
  };
  game.until = async (fits) => {
    const end = Date.now() + 5000;
    while (!fits(game)) {
      assert.ok(Date.now() < end, `waited too long, last: ${JSON.stringify(game.got.at(-1))} ${game.closed}`);
      await new Promise((resolve) => {
        wake = resolve;
        setTimeout(resolve, 200);
      });
    }
  };
  game.say = (what, about = {}) => socket.send(JSON.stringify({ do: what, ...about }));
  game.no = async (reason) => {
    await game.until(() => game.got.at(-1).no);
    assert.equal(game.got.pop().no, reason);
  };
  open.push(game);
  await game.until(() => game.got[0]?.nonce);
  socket.send(JSON.stringify(login(game.got[0].nonce)));
  return game;
}

async function games(count) {
  const all = await Promise.all(Array.from({ length: count }, () => connect(real.player())));
  await Promise.all(all.map((game) => game.until(() => game.state)));
  return all;
}

async function befriend(one, two) {
  one.say("add", { player: two.id });
  await two.until(() => two.state.askedYou.includes(one.id));
  two.say("add", { player: one.id });
  await one.until(() => one.state.friends.some((friend) => friend.player === two.id && friend.here));
  await two.until(() => two.state.friends.some((friend) => friend.player === one.id));
}

async function together(leader, ...others) {
  for (const other of others) {
    await befriend(leader, other);
    leader.say("invite", { player: other.id });
    await other.until(() => other.state.invites.length > 0);
    other.say("join", { party: other.state.invites[0].party });
    await other.until(() => other.state.party);
  }
  await leader.until(() => leader.state.party.members.length === others.length + 1);
}

test("only the player's own signed answer opens a connection", async () => {
  const player = real.player();
  for (const login of [
    () => player.login(randomUUID()),
    (nonce) => player.login(nonce, { player: randomUUID() }),
    (nonce) => mojang().player().login(nonce),
    (nonce) => player.login(nonce, { service: "arete-players" }),
    () => ({ text: "null" }),
    () => ({ do: "leave" }),
  ]) {
    const game = await connect(player, login);
    await game.until(() => game.closed);
    assert.equal(game.closed, 4403);
    assert.equal(game.state, null);
  }
});

test("friends: ask, say yes, see each other come and go, and stop", async () => {
  const [one, two] = await games(2);
  await befriend(one, two);
  assert.deepEqual(one.state.youAsked, []);
  assert.deepEqual(two.state.askedYou, []);

  two.socket.close();
  await one.until(() => !one.state.friends[0].here);
  one.say("remove", { player: two.id });
  await one.until(() => one.state.friends.length === 0);
});

test("a question can be refused", async () => {
  const [one, two] = await games(2);
  one.say("add", { player: two.id });
  await two.until(() => two.state.askedYou.length === 1);
  two.say("remove", { player: one.id });
  await one.until(() => one.state.youAsked.length === 0 && one.got.length > 3);
  assert.deepEqual(one.state.friends, []);
});

test("only players with Arete can be added", async () => {
  const [one] = await games(1);
  one.say("add", { player: randomUUID() });
  await one.no("no-arete");
  one.say("add", { player: one.id });
  await one.no("yourself");
  one.say("add", { player: "x" });
  await one.no("wrong");
});

test("a party: invite, join, see the same call, and end", async () => {
  const [one, two] = await games(2);
  await together(one, two);
  assert.equal(one.state.party.leader, one.id);
  assert.match(one.state.party.voice, /^[0-9a-f]{64}$/);
  assert.equal(one.state.party.voice, two.state.party.voice);
  assert.deepEqual(two.state.invites, []);

  two.say("leave");
  await one.until(() => one.state.party === null);
  await two.until(() => two.state.party === null);
});

test("only friends who are here can be invited", async () => {
  const [one, two, stranger] = await games(3);
  await befriend(one, two);
  one.say("invite", { player: stranger.id });
  await one.no("not-friends");
  two.socket.close();
  await one.until(() => !one.state.friends[0].here);
  one.say("invite", { player: two.id });
  await one.no("not-here");
  assert.equal(one.state.party, null);
});

test("nobody joins without an invite", async () => {
  const [one, two, stranger] = await games(3);
  await together(one, two);
  stranger.say("join", { party: one.state.party.id });
  await stranger.no("invite-gone");
  two.say("kick", { player: one.id });
  await two.no("not-leader");
});

test("whoever is sent away does not know the new call", async () => {
  const [one, two, three] = await games(3);
  await together(one, two, three);
  const old = one.state.party.voice;
  one.say("kick", { player: three.id });
  await three.until(() => three.state.party === null);
  // Each of them gets the news by their own message
  await one.until(() => one.state.party.members.length === 2);
  await two.until(() => two.state.party.members.length === 2);
  assert.notEqual(two.state.party.voice, old);
  assert.equal(one.state.party.voice, two.state.party.voice);
});

test("the next one leads when the leader leaves", async () => {
  const [one, two, three] = await games(3);
  await together(one, two, three);
  one.say("leave");
  await three.until(() => three.state.party.members.length === 2);
  assert.equal(three.state.party.leader, two.id);
});

test("the party hears where its leader plays, and nobody else can say so", async () => {
  const [one, two, three] = await games(3);
  await together(one, two, three);
  assert.equal(two.state.party.server, "");
  one.say("server", { address: "play.example.net:25566" });
  await two.until(() => two.state.party.server === "play.example.net:25566");
  two.say("server", { address: "other.example.net" });
  await two.no("not-leader");
  for (const address of ["a b", "https://example.net", "x@example.net", "example.net:", 5, null, "a".repeat(300)]) {
    one.say("server", { address });
    await one.no("wrong");
  }
  one.say("server", { address: "" });
  await two.until(() => two.state.party.server === "");

  one.say("server", { address: "play.example.net" });
  await two.until(() => two.state.party.server !== "");
  one.say("leave");
  await three.until(() => three.state.party.members.length === 2);
  assert.equal(three.state.party.server, "");
});

test("the server is forgotten when the leader's game stops", async () => {
  const [one, two] = await games(2);
  await together(one, two);
  one.say("server", { address: "play.example.net" });
  await two.until(() => two.state.party.server === "play.example.net");
  one.socket.close();
  await two.until(() => two.state.party.server === "");
});

test("what you write reaches your party and nobody else", async () => {
  const [one, two, stranger] = await games(3);
  await together(one, two);
  await befriend(one, stranger);
  const heard = (game) => game.got.filter((message) => message.said).map((message) => message.said);
  two.say("say", { text: "  hi\n\u00a7cthere \u{1F600} " });
  await one.until(() => heard(one).length === 1);
  await two.until(() => heard(two).length === 1);
  assert.deepEqual(heard(one), [{ party: one.state.party.id, by: two.id, text: "hicthere \u{1F600}" }]);
  assert.deepEqual(heard(stranger), []);

  stranger.say("say", { text: "let me in" });
  await stranger.no("no-party");
  for (const text of ["", " \n ", 5, null, "a".repeat(201)]) {
    two.say("say", { text });
    await two.no("wrong");
  }
  for (let i = 0; i < 20; i++) {
    one.say("say", { text: `${i}` });
  }
  await two.until(() => heard(two).length === 21);
  one.say("say", { text: "one too many" });
  await one.no("too-fast");
});

test("an invite that is refused or forgotten ends an empty party", async () => {
  const [one, two] = await games(2);
  await befriend(one, two);
  for (const end of [() => two.say("decline", { party: two.state.invites[0].party }), () => later(11)]) {
    one.say("invite", { player: two.id });
    await two.until(() => two.state.invites.length === 1);
    await one.until(() => one.state.party?.invited.includes(two.id));
    await end();
    await one.until(() => one.state.party === null);
    await two.until(() => two.state.invites.length === 0);
  }
});

test("you stay in your party for a moment when your game stops", async () => {
  const players = [real.player(), real.player()];
  const [one, two] = await Promise.all(players.map((player) => connect(player)));
  await Promise.all([one, two].map((game) => game.until(() => game.state)));
  await together(one, two);
  two.socket.close();
  await one.until(() => !one.state.party.members[1].here);
  await later(2);
  const again = await connect(players[1]);
  await again.until(() => again.state);
  assert.equal(again.state.party.id, one.state.party.id);

  again.socket.close();
  await one.until(() => !one.state.party.members[1].here);
  await later(4);
  await one.until(() => one.state.party === null);
});

test("a second game takes over from the first", async () => {
  const player = real.player();
  const first = await connect(player);
  await first.until(() => first.state);
  const second = await connect(player);
  await first.until(() => first.closed);
  assert.equal(first.closed, 4409);
  second.say("add", { player: randomUUID() });
  await second.no("no-arete");
});

/** Lets these games see each other in Minecraft. */
async function meet(...all) {
  for (const game of all) {
    game.say("near", { players: all.filter((other) => other !== game).map((other) => other.id) });
    await quiet(game);
  }
}

/** Waits until everything this game said before was handled. */
async function quiet(game) {
  const count = game.got.length;
  game.say("leave");
  await game.until(() => game.got.slice(count).some((message) => message.state));
}

const worn = (game) => game.got.filter((message) => message.wear).map((message) => message.wear);

test("players who see each other see what the other wears and does", async () => {
  const [one, two, three] = await games(3);
  const wear = { pieces: ["ember_wings", "laurel"], emote: "sit" };
  one.say("wear", wear);
  await quiet(one);
  await meet(one, two);
  await two.until(() => worn(two).length === 1);
  assert.deepEqual(worn(two), [{ [one.id]: wear }]);
  // Someone who wears nothing plays with Arete too, and that is what the logo by the name is for
  const later = { pieces: [], emote: null };
  await one.until(() => worn(one).length === 1);
  assert.deepEqual(worn(one), [{ [two.id]: later }]);

  one.say("wear", later);
  await two.until(() => worn(two).length === 2);
  assert.deepEqual(worn(two)[1], { [one.id]: later });

  // A third one comes, and then both others know
  two.say("wear", { pieces: ["orbit"], emote: null });
  three.say("wear", { pieces: ["petals"], emote: null });
  await Promise.all([two, three].map(quiet));
  await meet(one, two, three);
  const all = (game) => Object.assign({}, ...worn(game));
  await three.until(() => Object.keys(all(three)).length === 2);
  await two.until(() => worn(two).length === 3);
  await one.until(() => worn(one).length === 3);
  assert.deepEqual(all(three), { [one.id]: later, [two.id]: { pieces: ["orbit"], emote: null } });
  assert.deepEqual(worn(two)[2], { [three.id]: { pieces: ["petals"], emote: null } });
  // Two was there already, so nobody hears about two again
  assert.deepEqual(worn(one), [
    { [two.id]: later },
    { [two.id]: { pieces: ["orbit"], emote: null } },
    { [three.id]: { pieces: ["petals"], emote: null } },
  ]);
});

test("nobody learns from afar what someone wears or that they are here", async () => {
  const [one, stranger] = await games(2);
  one.say("near", { players: [randomUUID()] });
  one.say("wear", { pieces: ["laurel"], emote: null });
  await quiet(one);
  stranger.say("near", { players: [one.id] });
  stranger.say("wear", { pieces: ["orbit"], emote: "wave" });
  await quiet(stranger);
  one.say("wear", { pieces: ["orbit"], emote: null });
  await Promise.all([one, stranger].map(quiet));
  assert.deepEqual([...worn(one), ...worn(stranger)], []);
});

test("what you wear is forgotten when your game stops, and is there again when it is back", async () => {
  const player = real.player();
  const [one] = await games(1);
  const start = async () => {
    const game = await connect(player);
    await game.until(() => game.state);
    return game;
  };
  const first = await start();
  first.say("wear", { pieces: ["laurel"], emote: null });
  await quiet(first);
  await meet(one, first);
  await one.until(() => worn(one).length === 1);
  first.socket.close();
  await new Promise((resolve) => setTimeout(resolve, 200));

  const again = await start();
  again.say("near", { players: [one.id] });
  await one.until(() => worn(one).length === 2);
  assert.deepEqual(worn(one)[1], { [again.id]: { pieces: [], emote: null } });
  again.say("wear", { pieces: ["orbit"], emote: null });
  await one.until(() => worn(one).length === 3);
});

test("a full crowd fits", async () => {
  const [one, two] = await games(2);
  const crowd = Array.from({ length: 98 }, () => randomUUID());
  one.say("wear", { pieces: Array(12).fill("a".repeat(32)), emote: "a".repeat(32) });
  one.say("near", { players: [...crowd, two.id, one.id] });
  await quiet(one);
  two.say("near", { players: [...crowd, one.id] });
  await two.until(() => worn(two).length === 1);
});

test("only short names of pieces and emotes are passed on", async () => {
  const [one, two] = await games(2);
  await meet(one, two);
  await two.until(() => worn(two).length === 1);
  for (const wrong of [
    { pieces: ["<b>"], emote: null },
    { pieces: ["https://example.com/a.png"], emote: null },
    { pieces: ["a".repeat(33)], emote: null },
    { pieces: Array(13).fill("laurel"), emote: null },
    { pieces: "laurel", emote: null },
    { pieces: [], emote: 3 },
    { pieces: [] },
  ]) {
    one.say("wear", wrong);
    await one.no("wrong");
  }
  for (const players of [["x"], Array(101).fill(two.id), "x", undefined]) {
    one.say("near", { players });
    await one.no("wrong");
  }
  await quiet(two);
  assert.equal(worn(two).length, 1);
});

test("wearing things has its own limit", async () => {
  const [one, two] = await games(2);
  await meet(one, two);
  for (let i = 0; i < 125; i++) {
    one.say("wear", { pieces: ["laurel"], emote: null });
  }
  one.say("add", { player: two.id });
  await two.until(() => two.state.askedYou.length === 1);
  // One of the 120 was to say who is near, and that one told two about one too
  assert.equal(worn(two).length, 120);
  assert.equal(one.got.filter((message) => message.no).length, 0);
});

test("too much and nonsense is refused", async () => {
  const [one, two] = await games(2);
  for (let i = 0; i < 41; i++) {
    one.say("leave");
  }
  await one.no("too-fast");
  two.socket.send("{");
  await two.until(() => two.closed);
  assert.equal(two.closed, 4400);
});

test("everybody may ask how many players there are, each counted once", async () => {
  const count = async () => (await service.fetch("http://localhost/count")).json();
  const { playing } = await count();
  const [one, two] = [real.player(), real.player()];
  const first = await connect(one);
  await first.until((game) => game.state);
  const again = await connect(one);
  await again.until((game) => game.state);
  await first.until((game) => game.closed);
  const other = await connect(two);
  await other.until((game) => game.state);
  // Somebody who did not prove who they are does not count
  const stranger = new WebSocket(address);
  await new Promise((resolve) => stranger.addEventListener("message", resolve, { once: true }));
  assert.deepEqual(await count(), { playing: playing + 2 });
  stranger.close();
  other.socket.close();
  for (let i = 0; i < 40 && (await count()).playing !== playing + 1; i++) {
    await new Promise((resolve) => setTimeout(resolve, 50));
  }
  assert.deepEqual(await count(), { playing: playing + 1 });
});
