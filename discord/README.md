# Arete Discord bot

The bot of the Arete Client Discord server. It uses [discord.js](https://discord.js.org).

| What | How |
|---|---|
| Build the server | The owner types `/setup`. It adds the roles, channels, rules, pings and AutoMod from [`src/layout.js`](src/layout.js). It is safe to run again: it only adds what is missing and never deletes anything |
| Welcome | New members get a short message in `#general` |
| Pings | Buttons in `#start-here` turn the release and news pings on and off |
| Support | A button in `#help` opens a private ticket with the team |
| New versions | Looks at the GitHub releases every 10 minutes and posts new ones in `#releases` |
| `/download` | The newest public version |

## Run it

You need [Node.js](https://nodejs.org) 22 or newer.

```sh
npm ci
npm start
```

The first time it asks for the bot token. It is kept in `%APPDATA%\Arete\DiscordBot` (Linux: `~/.config/Arete/DiscordBot`),
together with what the bot remembers. Never put the token in this folder or on GitHub. `DISCORD_TOKEN` works too.

On the [Discord developer site](https://discord.com/developers/applications), turn on **Server Members Intent** under Bot.
Without it everything works except the bot's own welcome message; Discord then posts its own.

The bot asks for exactly the permissions in `BOT_PERMISSIONS`, not for Administrator. It works for as long as it runs.

## Change it

- `npm test` runs the bot against a small stand-in for Discord.
- `npm run bundle` makes `dist/`: the bot in a few files that only need Node.js, with a start file for Windows.
