# AI providers

Codex can run on the phone (Gemini Nano where Android offers it, or a downloaded model) or at an AI provider
with your own API key: Settings → Codex & AI model → AI provider.

## The main provider

Pick a preset (Google Gemini, OpenAI, Anthropic Claude, OpenRouter, Groq, Mistral and more, a model server on
your own computer, or any OpenAI-compatible address), paste the key and choose a model. **Choose model** lists
what the provider offers now; **Test connection** sends one tiny request.

- Keys are stored encrypted on the phone (Android Keystore) and sent only to that provider.
- A whole chapter is one request. Requests are spaced to the limit you set, and Codex waits whenever the provider
  asks it to slow down.
- A used-up daily quota or credit, or a long wait, pauses Codex until the provider's reset time; it carries on by
  itself then.

## Fallback providers

Up to ten more providers, tried in order when the one before can't answer. Each has its own preset, key and
model, and the same provider may appear more than once (say, a second Gemini key). Move them up and down, or
remove them.

- When a provider **reaches its limit**, **runs out of credit** or **fails** (a bad key, a server error), Codex
  moves to the next one and posts one notification for the switch, for example
  "Google Gemini hit its limit · Switching to Fallback 1 · OpenRouter".
- Codex **pauses only when every provider is resting**, and carries on when the first one comes back.
- No connection, and your own daily request limit (shared by every provider), don't switch: the next provider
  would say the same.
- Each provider shows how it's doing: **In use**, **OK**, **Limit reached, retry after 14:30**, **Out of
  credit**, or **Error** with the reason.
- Changing any provider's settings gives them all another go.

## Using the phone as a last resort

**Use the phone when no provider can** (on by default) lets Gemini Nano or a downloaded model carry on while
every provider is resting or there's no connection.
