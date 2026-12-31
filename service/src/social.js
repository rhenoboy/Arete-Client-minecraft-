import { DurableObject } from "cloudflare:workers";
import { isPlayer, prove, Refused } from "./message.js";

const MOST_FRIENDS = 100;
const MOST_ASKED = 30;
const MOST_IN_PARTY = 8;
const MAX_SIZE = 8 * 1024;
const MINUTE = 60 * 1000;
const INVITE_STAYS = 10 * MINUTE;
/** So long you stay in your party after your game stopped or your internet went away. */
const PARTY_WAITS = 3 * MINUTE;
const LOGIN_WAITS = MINUTE;
const MOST_ACTIONS = 40;
/** The address of a Minecraft server: a name or a number, maybe with a port. */
const SERVER = /^(?:[a-z0-9_-]+(?:\.[a-z0-9_-]+)*\.?|\[[0-9a-f:.]+\])(?::\d{1,5})?$/i;
const MAX_SERVER = 261;
const MOST_SAID = 20;
const MAX_SAID = 200;
const MOST_WEARS = 120;
const MOST_NEAR = 100;
const MOST_PIECES = 12;
/** The name of a piece or an emote. The game knows what it looks like, so nobody can send a picture. */
const NAME = /^[a-z_]{1,32}$/;
const NOTHING = { pieces: [], emote: null };

/** Something the player asked for that can't be done. The game shows a sentence for each reason. */
class No extends Error {}

/**
 * Friends and parties. Each game holds a WebSocket open. The service first sends `{ nonce }`, the game sends back
 * `{ text, signature }` with that nonce in the signed text, and from then on gets its whole `{ state }` after every change.
 *
 * What is kept: ids of players, who is friends with whom, and when someone was last here. No names and no addresses.
 *
 * The leader of a party also says on which Minecraft server they play, so that the party can come along. Only the party gets
 * to know, and it is kept with the leader's connection only: it is gone as soon as the game stops.
 *
 * What someone writes to the party is passed on to everybody who is in it at that moment, and kept nowhere.
 *
 * Each game names the players it sees around it. When two games name each other, they get what the other wears and which
 * emote they do. So nobody can ask from afar whether someone is here. All of this is kept with the connection only: it is
 * gone as soon as the game stops.
 */
export function social(mojangKeys) {
  return class Social extends DurableObject {
    #actions = new Map();
    #said = new Map();
    #wears = new Map();

    constructor(state, env) {
      super(state, env);
      this.sql = state.storage.sql;
      this.sql.exec(`
        CREATE TABLE IF NOT EXISTS player (id TEXT PRIMARY KEY, seen INTEGER NOT NULL) WITHOUT ROWID;
        CREATE TABLE IF NOT EXISTS asked (by TEXT, player TEXT, PRIMARY KEY (by, player)) WITHOUT ROWID;
        CREATE INDEX IF NOT EXISTS asked_player ON asked (player);
        CREATE TABLE IF NOT EXISTS friend (player TEXT, friend TEXT, PRIMARY KEY (player, friend)) WITHOUT ROWID;
        CREATE TABLE IF NOT EXISTS party (id TEXT PRIMARY KEY, leader TEXT NOT NULL, voice TEXT NOT NULL) WITHOUT ROWID;
        CREATE TABLE IF NOT EXISTS member (player TEXT PRIMARY KEY, party TEXT NOT NULL, since INTEGER NOT NULL) WITHOUT ROWID;
        CREATE INDEX IF NOT EXISTS member_party ON member (party);
        CREATE TABLE IF NOT EXISTS invite (party TEXT, player TEXT, by TEXT NOT NULL, until INTEGER NOT NULL,
          PRIMARY KEY (party, player)) WITHOUT ROWID;
        CREATE INDEX IF NOT EXISTS invite_player ON invite (player);
      `);
      // Answered without waking this object up
      state.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    }

    all(query, ...values) {
      return this.sql.exec(query, ...values).toArray();
    }

    has(query, ...values) {
      return this.all(query, ...values).length > 0;
    }

    async fetch() {
      const { 0: theirs, 1: ours } = new WebSocketPair();
      const nonce = crypto.randomUUID();
      this.ctx.acceptWebSocket(ours);
      ours.serializeAttachment({ nonce, since: Date.now() });
      // `shares` says that this service passes on what players wear, so that a newer game can also talk to an older one
      ours.send(JSON.stringify({ nonce, shares: true }));
      await this.soon();
      return new Response(null, { status: 101, webSocket: theirs });
    }

    async webSocketMessage(socket, text) {
      const { player, nonce } = socket.deserializeAttachment();
      let message;
      try {
        if (typeof text !== "string" || text.length > MAX_SIZE) {
          throw new TypeError();
        }
        message = JSON.parse(text) ?? {};
      } catch {
        socket.close(4400, "wrong message");
        return;
      }
      if (!player) {
        await this.login(socket, nonce, message);
        return;
      }
      const touched = new Set([player]);
      try {
        if (message.do === "say") {
          if (!this.count(this.#said, player, MOST_SAID)) {
            throw new No("too-fast");
          }
          this.say(player, message.text);
          return;
        }
        if (message.do === "wear" || message.do === "near") {
          if (this.count(this.#wears, player, MOST_WEARS)) {
            this[message.do](socket, message);
          }
          return;
        }
        if (!this.count(this.#actions, player, MOST_ACTIONS)) {
          throw new No("too-fast");
        }
        this.ctx.storage.transactionSync(() => this.act(player, message, touched));
      } catch (e) {
        if (!(e instanceof No)) {
          throw e;
        }
        socket.send(JSON.stringify({ no: e.message, player: isPlayer(message.player) ? message.player : null }));
        return;
      }
      this.tell(touched);
      await this.soon();
    }

    async login(socket, nonce, { text, signature }) {
      let player;
      try {
        const message = JSON.parse(text) ?? {};
        if (message.service !== "arete-social" || message.nonce !== nonce) {
          throw new Refused(400, "wrong message");
        }
        await prove(message, text, signature, mojangKeys);
        player = message.player;
      } catch (e) {
        if (!(e instanceof Refused || e instanceof SyntaxError)) {
          throw e;
        }
        socket.close(4403, e instanceof Refused ? e.message : "wrong message");
        return;
      }
      for (const old of this.sockets(player)) {
        // The same player in a second game: the newest one counts
        old.serializeAttachment({ replaced: true, since: 0 });
        old.close(4409, "started somewhere else");
      }
      socket.serializeAttachment({ player, since: Date.now() });
      this.sql.exec("INSERT OR REPLACE INTO player VALUES (?, ?)", player, Date.now());
      this.tell(this.around(player));
    }

    async webSocketClose(socket) {
      await this.gone(socket);
    }

    async webSocketError(socket) {
      await this.gone(socket);
    }

    async gone(socket) {
      const { player } = socket.deserializeAttachment();
      if (!player) {
        return;
      }
      socket.serializeAttachment({ replaced: true, since: 0 });
      this.#actions.delete(player);
      this.#said.delete(player);
      this.#wears.delete(player);
      this.sql.exec("INSERT OR REPLACE INTO player VALUES (?, ?)", player, Date.now());
      this.tell(this.around(player));
      await this.soon();
    }

    sockets(player) {
      return this.ctx.getWebSockets().filter((socket) =>
        socket.readyState === WebSocket.OPEN && socket.deserializeAttachment()?.player === player);
    }

    /** Everyone who is here now, with their connection. */
    here() {
      const here = new Map();
      for (const socket of this.ctx.getWebSockets()) {
        const player = socket.deserializeAttachment()?.player;
        if (player && socket.readyState === WebSocket.OPEN) {
          here.set(player, socket);
        }
      }
      return here;
    }

    /** Whether the player may do one more thing this minute. */
    count(counts, player, most) {
      const now = Date.now();
      const counted = counts.get(player);
      if (!counted || now - counted.since > MINUTE) {
        counts.set(player, { since: now, times: 1 });
        return true;
      }
      return ++counted.times <= most;
    }

    /** Passes a line on to the whole party, also to the writer, who then knows that it arrived. */
    say(player, text) {
      // No line breaks, invisible signs or colors
      const line = typeof text === "string" ? text.replace(/[\p{C}\p{Zl}\p{Zp}\u00a7]/gu, "").trim() : "";
      if (line === "" || line.length > MAX_SAID) {
        throw new No("wrong");
      }
      const party = this.partyOf(player);
      if (!party) {
        throw new No("no-party");
      }
      const here = this.here();
      for (const member of this.members(party)) {
        here.get(member)?.send(JSON.stringify({ said: { party, by: player, text: line } }));
      }
    }

    /** Keeps what the player wears and does, and passes it on to the players around. */
    wear(socket, { pieces, emote }) {
      if (!Array.isArray(pieces) || pieces.length > MOST_PIECES || !pieces.every(isName) || emote !== null && !isName(emote)) {
        throw new No("wrong");
      }
      const self = { ...socket.deserializeAttachment(), wear: { pieces, emote } };
      socket.serializeAttachment(self);
      const text = JSON.stringify({ wear: { [self.player]: self.wear } });
      this.eachNear(self, this.here(), (other) => other.send(text));
    }

    /** Keeps who the player sees, and lets those who are new and see the player too know what the other wears. */
    near(socket, { players }) {
      if (!Array.isArray(players) || players.length > MOST_NEAR || !players.every(isPlayer)) {
        throw new No("wrong");
      }
      const before = socket.deserializeAttachment();
      const self = { ...before, near: [...new Set(players)].filter((other) => other !== before.player) };
      socket.serializeAttachment(self);
      const found = {};
      this.eachNear(self, this.here(), (other, { player, wear }) => {
        if (before.near?.includes(player)) {
          return;
        }
        // Also when they wear nothing: then the games know that the other one plays with Arete
        found[player] = wear ?? NOTHING;
        other.send(JSON.stringify({ wear: { [self.player]: self.wear ?? NOTHING } }));
      });
      if (Object.keys(found).length > 0) {
        socket.send(JSON.stringify({ wear: found }));
      }
    }

    /** Everyone that the player sees and who sees the player. */
    eachNear({ player, near = [] }, here, then) {
      for (const id of near) {
        const socket = here.get(id);
        const other = socket?.deserializeAttachment();
        if (other?.near?.includes(player)) {
          then(socket, other);
        }
      }
    }

    act(player, message, touched) {
      const other = message.player;
      if (["add", "remove", "invite", "kick"].includes(message.do)) {
        if (!isPlayer(other)) {
          throw new No("wrong");
        }
        if (other === player) {
          throw new No("yourself");
        }
        touched.add(other);
      }
      switch (message.do) {
        case "add": return this.add(player, other);
        case "remove": return this.remove(player, other, touched);
        case "invite": return this.invite(player, other, touched);
        case "join": return this.join(player, message.party, touched);
        case "decline": return this.decline(player, message.party, touched);
        case "leave": return this.leave(player, touched);
        case "kick": return this.kick(player, other, touched);
        case "server": return this.server(player, message.address, touched);
        default: throw new No("wrong");
      }
    }

    areFriends(player, other) {
      return this.has("SELECT 1 FROM friend WHERE player = ? AND friend = ?", player, other);
    }

    /** Asks someone to be friends, or says yes when they asked first. */
    add(player, other) {
      if (this.areFriends(player, other)) {
        throw new No("already-friends");
      }
      if (!this.has("SELECT 1 FROM player WHERE id = ?", other)) {
        throw new No("no-arete");
      }
      for (const one of [player, other]) {
        if (this.all("SELECT friend FROM friend WHERE player = ?", one).length >= MOST_FRIENDS) {
          throw new No("too-many-friends");
        }
      }
      if (this.has("SELECT 1 FROM asked WHERE by = ? AND player = ?", other, player)) {
        this.sql.exec("DELETE FROM asked WHERE by = ? AND player = ?", other, player);
        this.sql.exec("DELETE FROM asked WHERE by = ? AND player = ?", player, other);
        this.sql.exec("INSERT INTO friend VALUES (?, ?), (?, ?)", player, other, other, player);
        return;
      }
      if (this.all("SELECT player FROM asked WHERE by = ?", player).length >= MOST_ASKED) {
        throw new No("too-many-asked");
      }
      this.sql.exec("INSERT OR IGNORE INTO asked VALUES (?, ?)", player, other);
    }

    /** Ends a friendship, takes back your own question, or says no to theirs. */
    remove(player, other, touched) {
      const parties = [this.partyOf(player), this.partyOf(other)].filter(Boolean);
      parties.forEach((party) => this.touch(party, touched));
      for (const [one, two] of [[player, other], [other, player]]) {
        this.sql.exec("DELETE FROM friend WHERE player = ? AND friend = ?", one, two);
        this.sql.exec("DELETE FROM asked WHERE by = ? AND player = ?", one, two);
        this.sql.exec("DELETE FROM invite WHERE by = ? AND player = ?", one, two);
      }
      new Set(parties).forEach((party) => this.tidy(party));
    }

    partyOf(player) {
      return this.all("SELECT party FROM member WHERE player = ?", player)[0]?.party;
    }

    members(party) {
      return this.all("SELECT player FROM member WHERE party = ? ORDER BY since, player", party).map((row) => row.player);
    }

    touch(party, touched) {
      this.members(party).forEach((player) => touched.add(player));
      this.all("SELECT player FROM invite WHERE party = ?", party).forEach((row) => touched.add(row.player));
    }

    /** Only friends can be invited. The first invite starts the party. */
    invite(player, other, touched) {
      if (!this.areFriends(player, other)) {
        throw new No("not-friends");
      }
      if (!this.here().has(other)) {
        throw new No("not-here");
      }
      let party = this.partyOf(player);
      if (party && this.partyOf(other) === party) {
        throw new No("already-in");
      }
      if (!party) {
        party = crypto.randomUUID();
        this.sql.exec("INSERT INTO party VALUES (?, ?, ?)", party, player, secret());
        this.sql.exec("INSERT INTO member VALUES (?, ?, ?)", player, party, Date.now());
      }
      if (this.members(party).length >= MOST_IN_PARTY) {
        throw new No("party-full");
      }
      this.sql.exec("INSERT OR REPLACE INTO invite VALUES (?, ?, ?, ?)", party, other, player, Date.now() + INVITE_STAYS);
      this.touch(party, touched);
    }

    join(player, party, touched) {
      if (typeof party !== "string" ||
          !this.has("SELECT 1 FROM invite WHERE party = ? AND player = ? AND until > ?", party, player, Date.now())) {
        throw new No("invite-gone");
      }
      if (this.members(party).length >= MOST_IN_PARTY) {
        throw new No("party-full");
      }
      this.leave(player, touched);
      this.sql.exec("DELETE FROM invite WHERE party = ? AND player = ?", party, player);
      this.sql.exec("INSERT INTO member VALUES (?, ?, ?)", player, party, Date.now());
      this.touch(party, touched);
    }

    decline(player, party, touched) {
      if (typeof party === "string") {
        this.touch(party, touched);
        this.sql.exec("DELETE FROM invite WHERE party = ? AND player = ?", party, player);
        this.tidy(party);
      }
    }

    leave(player, touched) {
      const party = this.partyOf(player);
      if (party) {
        this.touch(party, touched);
        this.sql.exec("DELETE FROM member WHERE player = ?", player);
        this.tidy(party);
      }
    }

    kick(player, other, touched) {
      const party = this.partyOf(player);
      if (!party || !this.has("SELECT 1 FROM party WHERE id = ? AND leader = ?", party, player)) {
        throw new No("not-leader");
      }
      this.touch(party, touched);
      this.sql.exec("DELETE FROM invite WHERE party = ? AND player = ?", party, other);
      if (this.partyOf(other) === party) {
        this.sql.exec("DELETE FROM member WHERE player = ?", other);
        // Everybody else goes to a new call, so whoever was sent away can't listen along
        this.sql.exec("UPDATE party SET voice = ? WHERE id = ?", secret(), party);
      }
      this.tidy(party);
    }

    /** The leader plays on this server now, or on none when it is empty. */
    server(player, address, touched) {
      if (typeof address !== "string" || address.length > MAX_SERVER || address !== "" && !SERVER.test(address)) {
        throw new No("wrong");
      }
      const party = this.partyOf(player);
      if (!party || !this.has("SELECT 1 FROM party WHERE id = ? AND leader = ?", party, player)) {
        throw new No("not-leader");
      }
      const socket = this.here().get(player);
      socket?.serializeAttachment({ ...socket.deserializeAttachment(), plays: { party, address } });
      this.touch(party, touched);
    }

    /** Where the leader of a party plays, or empty. */
    serverOf(party, here) {
      const plays = here.get(party.leader)?.deserializeAttachment()?.plays;
      return plays?.party === party.id ? plays.address : "";
    }

    /** Ends a party that nobody else is in or on their way to, and finds a new leader when the old one left. */
    tidy(party) {
      const members = this.members(party);
      const waiting = this.has("SELECT 1 FROM invite WHERE party = ? AND until > ?", party, Date.now());
      if (members.length === 0 || members.length === 1 && !waiting) {
        this.sql.exec("DELETE FROM party WHERE id = ?", party);
        this.sql.exec("DELETE FROM member WHERE party = ?", party);
        this.sql.exec("DELETE FROM invite WHERE party = ?", party);
      } else if (!members.includes(this.all("SELECT leader FROM party WHERE id = ?", party)[0].leader)) {
        this.sql.exec("UPDATE party SET leader = ? WHERE id = ?", members[0], party);
      }
    }

    /** How many different players are here. Anybody may know that, so it never says who. */
    playing() {
      return this.here().size;
    }

    /** Everyone who sees whether this player is here, and the player. */
    around(player) {
      const around = new Set([player]);
      this.all("SELECT friend FROM friend WHERE player = ?", player).forEach((row) => around.add(row.friend));
      const party = this.partyOf(player);
      if (party) {
        this.touch(party, around);
      }
      return around;
    }

    tell(players) {
      const here = this.here();
      for (const player of players) {
        here.get(player)?.send(JSON.stringify({ state: this.stateOf(player, here) }));
      }
    }

    stateOf(player, here) {
      const now = Date.now();
      const party = this.all("SELECT party.* FROM party JOIN member ON member.party = party.id WHERE member.player = ?", player)[0];
      return {
        friends: this.all("SELECT friend FROM friend WHERE player = ?", player)
          .map(({ friend }) => ({ player: friend, here: here.has(friend) })),
        askedYou: this.all("SELECT by FROM asked WHERE player = ?", player).map((row) => row.by),
        youAsked: this.all("SELECT player FROM asked WHERE by = ?", player).map((row) => row.player),
        invites: this.all("SELECT party, by FROM invite WHERE player = ? AND until > ?", player, now),
        party: party ? {
          id: party.id,
          leader: party.leader,
          voice: party.voice,
          server: this.serverOf(party, here),
          chat: true,
          members: this.members(party.id).map((id) => ({ player: id, here: here.has(id) })),
          invited: this.all("SELECT player FROM invite WHERE party = ? AND until > ?", party.id, now).map((row) => row.player),
        } : null,
      };
    }

    /** Cleans up within a minute, as long as there is something that goes away by itself. */
    async soon() {
      if ((await this.ctx.storage.getAlarm()) !== null) {
        return;
      }
      const waiting = this.ctx.getWebSockets().some((socket) => socket.deserializeAttachment()?.nonce);
      const here = this.here();
      if (waiting || this.has("SELECT 1 FROM invite LIMIT 1") ||
          this.all("SELECT player FROM member").some((row) => !here.has(row.player))) {
        await this.ctx.storage.setAlarm(Date.now() + MINUTE);
      }
    }

    async alarm(info, now = Date.now()) {
      for (const socket of this.ctx.getWebSockets()) {
        const { nonce, since } = socket.deserializeAttachment() ?? {};
        if (nonce && now - since > LOGIN_WAITS) {
          socket.close(4408, "no answer");
        }
      }
      const here = this.here();
      const touched = new Set();
      this.ctx.storage.transactionSync(() => {
        for (const { party } of this.all("SELECT DISTINCT party FROM invite WHERE until <= ?", now)) {
          this.touch(party, touched);
          this.sql.exec("DELETE FROM invite WHERE party = ? AND until <= ?", party, now);
          this.tidy(party);
        }
        const away = this.all("SELECT member.player FROM member LEFT JOIN player ON player.id = member.player " +
          "WHERE coalesce(player.seen, 0) <= ?", now - PARTY_WAITS);
        for (const { player } of away.filter((row) => !here.has(row.player))) {
          this.leave(player, touched);
        }
      });
      this.tell(touched);
      await this.soon();
    }
  };
}

function isName(name) {
  return typeof name === "string" && NAME.test(name);
}

/** The word that opens the voice call of a party. Only its members get it. */
function secret() {
  return [...crypto.getRandomValues(new Uint8Array(32))].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}
