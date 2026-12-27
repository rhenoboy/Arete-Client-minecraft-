# Microsoft sign-in

Playing needs a Microsoft account that owns Minecraft. For that, a launcher needs its own app id from Microsoft. The id of
OneClient belongs to Polyfrost, so Arete Client does not use it.

1. Register an app with [Microsoft's guide](https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app).
   Choose **Personal Microsoft accounts only**.
2. Under **Authentication**, add the platform **Mobile and desktop applications** with the redirect address
   `http://127.0.0.1`, and allow **public client flows**. A client secret is not needed.
3. Ask for access to the Minecraft API at <https://aka.ms/mce-reviewappid>. New apps need this approval, and a person
   reviews it. Until then signing in fails at the last step.
4. Copy the **Application (client) ID**. In this repository, go to **Settings > Secrets and variables > Actions >
   Variables** and add it as `ARETE_MICROSOFT_CLIENT_ID`. The next Windows build has sign-in.

The app id is public, not a password. Building on your own computer? Set the same name as an environment variable first.
