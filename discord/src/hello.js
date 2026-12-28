// The card for everyone who comes in, in #new-members. Discord's own welcome messages are off (setup.js).
import {
  GOLD, GREY, button, message, row, text,
} from './layout.js';

export const PICTURES = 4; // hello-1.jpg and on, in public/
const WAVE = 72; // the number of the button in the message

const face = ({ id, avatar }) => `https://cdn.discordapp.com/${avatar ? `avatars/${id}/${avatar}.png?size=128` : `embed/avatars/${(BigInt(id) >> 22n) % 6n}.png`}`;
const waveButton = (amount, icon) => ({ ...button('wave', amount ? `Wave  ${amount}` : 'Wave', icon, GREY), id: WAVE });

/** `number` is how many people are in the server now, and `channels` are ids by name. */
export const helloCard = ({ user, number, channels, origin, icon }) => message(
  GOLD,
  ...(origin ? [{ type: 12, items: [{ media: { url: `${origin}/hello-${(number % PICTURES) + 1}.jpg` }, description: 'The word welcome in a Minecraft world' }] }] : []),
  {
    type: 9,
    components: [text(
      `### Hi <@${user.id}>, good to have you here\nYou are member **${number}**. Read the <#${channels.rules}>, pick your <#${channels.roles}> and say hi in <#${channels.general}>.`,
    )],
    accessory: { type: 11, media: { url: face(user) } },
  },
  row(waveButton(0, icon)),
);

/** The card with the new number of waves. */
export function changeWaves({ message: old }, amount) {
  const [card] = old.components;
  const wave = (part) => (part.id === WAVE ? waveButton(amount, part.emoji?.id) : part.components ? { ...part, components: part.components.map(wave) } : part);
  return { flags: old.flags, components: [wave(card)] };
}
