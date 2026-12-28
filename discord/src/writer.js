// The role Shakespeare, for people with good ideas. Who wears the tag of this server for a full day can apply with a form.
// The AI gives the team a first opinion, the team decides. Whoever takes the tag off loses the role.
// The live connection sees who wears the tag, and remembers since when.
import { COLORS, GOLD, GREY, WRITER, button, line, message, row, text } from './layout.js';
import { judge } from './ask.js';
import { INVITE, answersOf, isTeam } from './forms.js';
import { Discord, ownerOf } from './discord.js';
import { findChannels, sameName } from './setup.js';

const DAY = 86_400_000;
export const COOLDOWN = 5 * DAY; // after taking the tag off with the role on, and after a no
const when = (time, how = 'R') => `<t:${Math.ceil(time / 1000)}:${how}>`;

/** Does this person wear the tag of this server? Null when Discord does not say. */
export function wears({ primary_guild: tag }, guildId) {
  if (tag === undefined || tag?.identity_enabled === null) return null; // null: Discord took it away itself
  return Boolean(tag?.identity_enabled && tag.identity_guild_id === guildId);
}

/** The part in the live connection. `live` has the facts and the place. */
export class Tags {
  constructor(live) { this.live = live; }

  /** Called for everyone that Discord tells something about. */
  see(user, roles) {
    const { live } = this;
    const { guildId, writerId, tags } = live.place;
    const { id } = user;
    if (user.bot) return;
    const gave = live.fact(`writer ${id}`);
    // A person took the role away: then there is nothing left to lose. Not in the first minute, when Discord is still giving it
    if (gave && roles && writerId && !roles.includes(writerId) && Date.now() - gave > 60_000) live.forget(`writer ${id}`);
    const on = wears(user, guildId);
    if (on && !live.fact(`tag ${id}`)) live.setFact(`tag ${id}`, Date.now());
    // Without this the whole server has no tag any more, and that is nobody's fault
    if (on !== false || !tags) return;
    live.forget(`tag ${id}`);
    if (live.fact(`writer ${id}`)) this.lose(id).catch((error) => console.error(`${WRITER.name}: ${error.message}`));
  }

  async lose(id) {
    const { live } = this;
    const { guildId, writerId, logId } = live.place;
    const back = this.left(id);
    const discord = new Discord(live.env, { requests: 8, seconds: 25 });
    if (writerId) await discord.call('DELETE', `/guilds/${guildId}/members/${id}/roles/${writerId}`, undefined, 'Took the server tag off');
    await discord.dm(id, message(COLORS.gold, text(
      `**You took the tag ${WRITER.tag} off**\nSo the role ${WRITER.name} is gone too. You can apply again ${when(back)}, when you have worn the tag for a full day.`,
    )));
    if (logId) await discord.send(logId, message(COLORS.gold, text(`<@${id}> took the tag off, so the role ${WRITER.name} is gone.`)));
  }

  /** The role is lost, also for someone who leaves. Gives the moment they can come back. */
  left(id) {
    const had = this.live.fact(`writer ${id}`);
    for (const kind of ['tag', 'writer', 'apply']) this.live.forget(`${kind} ${id}`);
    if (had) this.live.setFact(`wait ${id}`, Date.now() + COOLDOWN);
    return Date.now() + COOLDOWN;
  }

  /** Goes over all members, for what changed while nobody was looking. */
  async readAll() {
    const discord = new Discord(this.live.env, { requests: 20, seconds: 50 });
    for (let after = '0'; ;) {
      const some = await discord.get(`/guilds/${this.live.place.guildId}/members?limit=1000&after=${after}`);
      for (const { user, roles } of some) this.see(user, roles);
      if (some.length < 1000) return;
      after = some.at(-1).user.id;
    }
  }

  state(id) {
    const [since, wait, asked, has] = ['tag', 'wait', 'apply', 'writer'].map((kind) => this.live.fact(`${kind} ${id}`));
    const from = Math.max((since ?? 0) + DAY, wait ?? 0);
    return { since, wait, from, asked: Boolean(asked), has: Boolean(has), ready: Boolean(since && !asked && !has && Date.now() >= from) };
  }

  /** One question of the Worker. What can only happen once, happens here. */
  answer({ user, action }) {
    const { live } = this;
    this.see(user);
    const { id } = user;
    const state = this.state(id);
    if (action === 'apply' && state.ready) live.setFact(`apply ${id}`, Date.now());
    if (action === 'take') live.forget(`apply ${id}`);
    if (action === 'back') {
      live.setFact(`apply ${id}`, Date.now());
      live.forget(`writer ${id}`);
    }
    if (action === 'yes') live.setFact(`writer ${id}`, Date.now());
    if (action === 'no') live.setFact(`wait ${id}`, Date.now() + COOLDOWN);
    return state;
  }

  count() {
    const amount = (kind) => this.live.sql.exec('SELECT COUNT(*) AS amount FROM facts WHERE name LIKE ?', `${kind} %`).toArray()[0].amount;
    return { tags: this.live.place?.tags, wearing: amount('tag'), writers: amount('writer'), applied: amount('apply') };
  }
}

/** Why someone can't apply now, or null when they can. */
export function notYet({ since, wait, from, asked, has, ready }) {
  if (ready) return null;
  if (has) return `You have the role ${WRITER.name}. Keep the tag on, or it goes away.`;
  if (asked) return 'The team is still looking at your application. You hear it in a DM.';
  const later = wait > Date.now() ? ` You can apply again ${when(wait)}.` : '';
  if (!since) return `First wear the tag **${WRITER.tag}** of this server for a full day.${later}\nGo to **User Settings > Profiles > Server Tag** and choose ${WRITER.tag}. On your phone: tap your picture, **Edit Profile**, then **Server Tags**.`;
  return `You wear the tag, nice. You can apply ${when(from)}. Keep it on until then.`;
}

const field = (label, custom_id, min_length, max_length, placeholder) => ({ type: 18, label, component: { type: 4, custom_id, style: 2, min_length, max_length, placeholder, required: true } });
export const writerForm = {
  type: 9,
  data: {
    custom_id: 'writer-send', title: `Become ${WRITER.name}`,
    components: [
      field('Your best idea for Arete', 'idea', 100, 1200, 'What is it, and how does it work?'),
      field('Why is it good, and for who?', 'why', 60, 700, 'What is hard or missing now?'),
      field(`Why should you be ${WRITER.name}?`, 'you', 40, 600, 'What did you think of or make before?'),
    ],
  },
};

const VERDICTS = { yes: 'Looks serious', unsure: 'Not sure', no: 'Does not look serious' };
const OPINION = 80; // the number of the part with the buttons
const buttons = (id) => ({ ...row(button(`writer-yes:${id}`, 'Yes', null, 3), button(`writer-no:${id}`, 'No', null, GREY)), id: OPINION });

/** The card for the team. */
export const applicationCard = ({ userId, teamId, since, answers, opinion }) => message(
  GOLD,
  text(`### ${WRITER.name}?\n<@${userId}> wears the tag since ${when(since)}.${teamId ? ` <@&${teamId}>, what do you think?` : ''}`),
  line,
  text(`**The idea**\n${answers.idea}`), text(`**Why it is good**\n${answers.why}`), text(`**Why them**\n${answers.you}`),
  line,
  text(opinion ? `**The AI: ${VERDICTS[opinion.verdict].toLowerCase()}**\n${opinion.words}` : '**The AI**\nIt has no opinion now.'),
  text('-# The AI only gives an opinion. You decide.'),
  buttons(userId),
);

/** Someone sent the form. */
export async function apply(discord, { interaction, live, env, answer }) {
  const { user } = interaction.member;
  const answers = answersOf(interaction.data);
  if (INVITE.test(Object.values(answers).join(' '))) return answer('Please leave the server invite out of it.');
  const guild = await discord.get(`/guilds/${interaction.guild_id}`);
  const { team } = findChannels(await discord.get(`/guilds/${interaction.guild_id}/channels`));
  const state = team && await live('/writer', { user, action: 'apply' });
  if (!state) return answer('That did not work. Try again in a few minutes.');
  if (!state.ready) return answer(notYet(state));
  const teamId = guild.roles.find((r) => sameName(r.name, 'Team'))?.id;
  try {
    const opinion = await judge(env.AI, answers).catch((error) => console.error(`AI opinion: ${error.message}`));
    await discord.send(team.id, applicationCard({ userId: user.id, teamId, since: state.since, answers, opinion }), teamId ? { roles: [teamId] } : {});
  } catch (error) {
    await live('/writer', { user: { id: user.id }, action: 'take' });
    throw error;
  }
  return answer('**Sent**\nThe team looks at it, and you hear it in a DM. Keep the tag on.');
}

/** Someone of the team pressed yes or no. Gives a reason when they can't, and otherwise the work to do. */
export function decide(discord, { interaction, app, live, edit }) {
  const [action, userId] = interaction.data.custom_id.split(':');
  const { member, message: old, guild_id: guildId } = interaction;
  const me = member.user.id;
  if (!isTeam(member)) return { no: 'Only the team can use this.' };
  if (me === userId && me !== ownerOf(app)) return { no: 'Someone else of the team has to decide about you.' };
  const yes = action === 'writer-yes';
  const show = (words, again) => {
    const parts = old.components[0].components.filter((p) => p.id !== OPINION && !p.content?.startsWith('-# '));
    return edit({ flags: old.flags & ~64, components: [{ ...old.components[0], components: [...parts, text(words), ...(again ? [buttons(userId)] : [])] }], allowed_mentions: { parse: [] } });
  };
  return { work: async () => {
    // Only the first one who presses gets it
    const state = await live('/writer', { user: { id: userId }, action: 'take' });
    if (!state) return show('-# That did not work. Try again in a few minutes.', true);
    if (!state.asked) return show('-# Someone decided already, or this person left.');
    if (!yes) {
      await live('/writer', { user: { id: userId }, action: 'no' });
      await discord.dm(userId, message(COLORS.gold, text(`**Not this time**\nThe team read your application for ${WRITER.name} and said no. You can try again ${when(Date.now() + COOLDOWN)}. Thank you for thinking along.`)));
      return show(`**No**, says <@${me}>.`);
    }
    if (!state.since) return show('**Not possible**\nThis person took the tag off.');
    try {
      const role = (await discord.get(`/guilds/${guildId}/roles`)).find((r) => sameName(r.name, WRITER.name));
      if (!role) throw new Error('The role is not there');
      await live('/writer', { user: { id: userId }, action: 'yes' });
      await discord.put(`/guilds/${guildId}/members/${userId}/roles/${role.id}`, undefined, `Said yes: ${me}`);
    } catch (error) {
      console.error(`${WRITER.name}: ${error.message}`);
      await live('/writer', { user: { id: userId }, action: 'back' });
      return show(error.status === 403 ? '-# My role has to be above this one: **Server Settings > Roles**. Then press again.' : '-# That did not work. Try again in a moment.', true);
    }
    const told = await discord.dm(userId, message(GOLD, text(
      `### You are ${WRITER.name} now\nThe team likes how you think. The role is yours as long as you wear the tag ${WRITER.tag}. Take it off and the role is gone, and you have to wait 5 days.`,
    )));
    return show(`**Yes**, says <@${me}>.${told ? '' : ' Their DMs are closed, so tell them yourself.'}`);
  } };
}
