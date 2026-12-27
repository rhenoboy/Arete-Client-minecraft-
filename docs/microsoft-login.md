# Microsoft sign-in

Playing needs a Microsoft account that owns Minecraft. Every launcher signs in with its own app id from Microsoft. The one
of Arete Client is `MICROSOFT_CLIENT_ID` in
[constants.rs](../packages/oneclient_common/src/constants.rs). It is public, not a password.

> **Waiting for approval.** Mojang reviews every new launcher before players can sign in with it. We asked on 27 December
> 2026. Until they approve it, signing in stops at the last step and Arete Client says so.

## Making your own version

The app id belongs to Arete Client, so your own launcher needs its own:

1. Make a free [Azure account](https://azure.microsoft.com/free). Microsoft asks for a phone number and a bank card to check
   who you are. An app id costs nothing, also after the trial ends, so you do not need a paid plan.
2. Sign in at <https://entra.microsoft.com> and go to **Entra ID > App registrations > New registration**. Give it the name
   of your launcher and choose accounts in **any Entra ID tenant and personal Microsoft accounts**. With only your own
   organisation, nobody can sign in. [Microsoft's guide](https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app)
   shows every step.
3. Under **Authentication**, add the platform **Mobile and desktop applications** with the address `http://localhost`, and
   allow **public client flows**. A client secret is not needed.
4. Copy the **Application (client) ID** and ask for access to Minecraft with it at <https://aka.ms/mce-reviewappid>.
5. Put the id in `constants.rs`, or set it as `ARETE_MICROSOFT_CLIENT_ID` when you build. On GitHub that is a variable under
   **Settings > Secrets and variables > Actions > Variables**.

Did you pick the wrong accounts in step 2? Under **Manifest**, set `requestedAccessTokenVersion` to `2` and `signInAudience`
to `AzureADandPersonalMicrosoftAccount`. The id stays the same.
