# Plan: Generate with AI

Status: the screens, prompts, saved history and approvals are built, with sample responses. The local helper (`helper/`) gives real text answers from Claude, with sessions. ChatGPT and Grok text are written but untried; real images and videos, and generated files are not built.

## 1. Read this first: which model can do which step

| Step | You chose | Can it do it? |
|---|---|---|
| Text | ChatGPT (Codex CLI) | Yes. Claude and Grok can do text too. |
| Image | Claude (Claude Code) | **No.** Claude does not generate photos or illustrations. It can only write SVG or HTML designs. |
| Video | Grok (Grok Build CLI) | **Not confirmed.** `/imagine-video` is documented for the interactive screen, not for the scripted mode a helper would use. It needs a SuperGrok plan. |

Codex CLI can generate images on a ChatGPT login, according to community sources.

**Decided:** each step has a model dropdown with a default (text: ChatGPT, image: Claude, video: Grok) that the user can change. The defaults will be revisited after testing. They are kept in one place in the code so they are easy to change.

## 2. The list page: "Generate with AI"

- New menu item under **Daily work**.
- Employees see the work assigned to them. The owner sees all open work with who has it. Done and Cancelled work is left out.
- The button reads **Continue** once anything has been sent for that work.
- A 1-2-3 stepper on each card turns green when a step is approved or completed on the board.
- One full-width card per work: title, client phone, business details (read-only, shortened with "Show more"), image previews (read-only), and **Proceed** at the right.
- A work with no text, image or video service shows no Proceed button.

## 3. The work page

A vertical stepper, built from the services on the work:

- `TEXT` service: **Generate text**
- `IMAGE` service: **Generate image**
- `VIDEO` service: **Generate video**

Only the steps that are in the plan appear. If a plan has two image services, there are two image steps. Other service types (website, campaign, general) stay on the work board.

Every step uses the same frame. The model dropdown (icon and name: ChatGPT, Claude, Grok) is at the top right.

| Part | Content |
|---|---|
| 1. Response | Live progress, then the text, image or video. Earlier attempts stay listed. |
| 2. Input | Buttons that add blocks, and a read-only box showing what has been added. Each block can be removed. |
| 3. Your text | A free text box for extra instructions and follow-up changes. |
| Buttons | **Generate**, **Approve** (green, with an icon), **Next** |

Buttons in part 2:

| Step | Buttons | Default model |
|---|---|---|
| Text | Import client details, Add client images, Add prompt | ChatGPT |
| Image | Import approved text, then the three above | Claude (see section 1) |
| Video | Import approved text, Import approved image, then the three above | Grok |

A button is hidden when there is nothing to import.

### Look of each step

The step looks like the selected model's own desktop app, and restyles when the model changes.

| Model | Feel |
|---|---|
| Claude | Warm cream background, terracotta accent, serif response text |
| ChatGPT | White, neutral grays, rounded message bubbles, black send button |
| Grok | Dark, high contrast, minimal |

- Chat layout: the conversation scrolls, with the input box pinned at the bottom.
- Imported blocks show as removable, read-only attachment chips in the input area.
- **Approve** stays green, and **Approve** and **Next** stay in the same place in all three themes.
- Only the step is themed. The menu and the rest of the app keep their own look.

### Sessions and follow-ups

- The first **Generate** on a step starts a new session with that model.
- Later ones continue it, so "make it shorter" works. Only the new text is sent, plus any newly added blocks.
- Changing the model starts a new session and sends all the blocks again.
- The session id is saved, so reopening the page continues it. This only works on the same computer.
- A session is resumed only if the last exchange on the work was by the same person with the same model. Otherwise (work handed to someone else and perhaps back, or the model changed) a new session is sent the saved text conversation of all steps, up to the last 20,000 characters. Earlier images are not sent again.

### Approve

- One approved result per step. Approving another replaces it.
- **Next** is enabled once the step is approved.
- Approving the last step does not move the card. You still complete the service on the board.

## 4. Admin: prompts

- New **Prompts** tab under Setup, owner only.
- Each prompt has a name (for example "Text generation prompt"), the step it is for (text, image, video or any), and the prompt itself.
- **Add prompt** lists the prompts for the current step.
- The placeholders `{business_details}` and `{language}` keep working, as on the Services page today.

## 5. Where things are stored

| What | Where |
|---|---|
| Prompts | New table `prompt_template` |
| Messages and the approved one | Table `ai_message` |
| Tool session ids | Table `ai_session` (to add): work, model and user give the tool's session id |
| Files | `C:\devtriq\businessOs\leads\lead-details\<phone>\<work id>\claude-image\<uid>.<ext>` and `...\groak-video\<same uid>.<ext>` |

- The video takes the uid of the approved image it was made from. With no image, it gets a new uid.
- Only approved files are kept there. Other attempts stay in a temporary folder.
- The browser uploads approved files to the backend, which writes them. Today that is your own PC. If the backend moves to a server, the files are on the server, so the whole team can still see them.
- Videos need a higher upload limit than the current 5 MB.

## 6. The local helper (Node.js)

The browser cannot start programs, so a small helper runs on each employee's computer.

There is **one** helper, with a small adapter inside it for each model.

### High-level design

```
┌──────────────── Employee's computer ────────────────┐
│                                                     │
│  Browser (React app) ──1. prompt + images──► Helper │
│        ▲  │          ◄─2. progress + result─  │     │
│        │  │                                   ▼     │
│        │  │                      codex / claude / grok ──► AI provider
└────────┼──┼─────────────────────────────────────────┘
         │  └──3. save messages and files──┐
         │                                 ▼
         └──── work, history ◄──── Backend (Spring Boot) ── DB + files
```

- **React app:** screens only. It takes work data from the backend and sends prompts to the helper.
- **Helper:** runs the AI tool on that computer. It has no database.
- **Backend:** the permanent record of history, approvals, session ids and files.
- The backend never calls the helper. The browser connects the two.

### Low-level design

```
helper/
  server.js       routes, origin and pairing-key checks
  runs.js         active runs, queue per session, cancel
  tool.js         starting and stopping the tools
  providers/      chatgpt.js  claude.js  grok.js
```

Each adapter has the same three functions:

```js
check()                                // installed and logged in?
build({ prompt, images, sessionId })   // command and arguments
parse(line)   // → { type: 'progress' | 'session' | 'text' | 'file' | 'error' }
```

The commands are `codex exec`, `claude -p` and `grok -p`, each resuming the session when there is one. The exact flags, especially for Grok, need testing before the adapters are written.

| Endpoint | Purpose |
|---|---|
| `GET /health` | Helper version and protocol number |
| `GET /providers` | Which models are ready |
| `POST /runs` | Start a run, returns `runId` |
| `GET /runs/:id/events` | Stream progress, also used to reconnect |
| `POST /runs/:id/cancel` | Stop it |
| `GET /runs/:id/files/:name` | Fetch a generated image or video |
| `DELETE /runs/:id` | The app has saved the result, so clean up |

### Where it lives, and versions

- The code is in this repo, in a top-level `helper/` folder with its own `package.json`. It is built and installed separately, and is not part of the backend or frontend Docker images.
- The pairing key and tool logins stay on each computer and are never committed.
- Installed helpers can fall behind the web app, so `GET /health` returns the helper's version and a protocol number. The protocol number goes up only when an endpoint or event changes in a way older copies cannot handle.
- The app holds the lowest protocol number it accepts. It checks when the work page opens:

| Result | What the page does |
|---|---|
| Helper not reachable | Says the helper is not running; history still shows |
| Protocol too old | Says to update the helper, and turns **Generate** off |
| Older version, same protocol | Works, with a small note that an update is available |

### One Generate, step by step

1. The app asks the backend for the session this user may resume with this model, and for the saved history.
2. It calls `POST /runs` with the model, prompt, images and that id (empty the first time).
3. The helper checks origin and key and starts the tool in that work and model's own folder (a tool only resumes a session from the folder it began in). The prompt goes in through standard input.
4. The adapter turns the tool's output into events, and the page shows them.
5. The app saves the session id, messages and any file to the backend.
6. It calls `DELETE /runs/:id`.

### Failure cases

| Case | What happens |
|---|---|
| Helper not running | The page says so, and history still shows |
| Tool logged out or out of quota | Its error is shown, and the typed text is kept |
| Page closed mid-run | The helper holds the result until the app collects it |
| Session missing (other computer) | A new one starts, with the saved history sent first |

### Changes needed in what is built

- Images are kept as text inside the message. Real images and videos need file upload.
- Saving has to accept a result that is collected later.

Safety rules:

- Listen on `127.0.0.1` only, accept only your app's address, and require a pairing key.
- Run every generation in a new empty folder. Making images needs write access, so that folder is the only place it may write.
- Client details are pasted from chats, so treat them as untrusted. A message in them could try to give the model instructions. Never run with permission checks switched off.

Each person must use their own logins. As noted earlier, Anthropic restricts other apps from running on a user's Claude subscription, so for a wider team the Claude calls should use an API key.

## 7. Build order

1. **Test the three CLIs by hand:** text, follow-up in the same session, image, video, with client images attached. This decides section 1.
2. **Done:** list page and work page, with sample responses, saved history and approvals.
3. **Done:** Prompts tab.
4. **Done for Claude:** helper with text generation and follow-ups.
5. Image step and file storage.
6. Video step.

## 8. Decisions

- Default models: text ChatGPT, image Claude, video Grok. All changeable by the user; defaults to be updated after testing.
- **Generate text** is the first step.
- Done and Cancelled work is not listed, for now.
- **Approve** does not mark the service Complete on the work board.
- Folder names stay `claude-image` and `groak-video` until the models are final, whichever model made the file.
