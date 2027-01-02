# Business OS helper

Runs the AI tools installed on this computer for the **Generate with AI** page. It needs Node 20 or
newer and has no dependencies, so there is nothing to install.

```
node helper/server.js
```

It prints a pairing key. Paste it into the app once. It listens on `127.0.0.1:9123` only and accepts
requests from `http://localhost:9121`.

| Setting | Default |
|---|---|
| `HELPER_APP_ORIGIN` | `http://localhost:9121` (comma-separated for more than one) |
| `HELPER_PORT` | `9123` (the app expects this) |
| `HELPER_HOME` | `~/.business-os-helper`: pairing key and session folders |

| Model | State |
|---|---|
| Claude | Text, with images as input. Tried against Claude Code 2.1. |
| ChatGPT | Text only. Written from the Codex documentation and not yet tried. |
| Grok | Text only. Written from xAI's Grok Build documentation and not yet tried. Sign in with `grok login`. |

Tests: `cd helper && npm test`
