# Plan: Generate with AI

Status: decisions agreed. Nothing here is built yet.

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
- Shows only work assigned to me. Done and Cancelled work is left out.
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
| Attempts and the approved one | The existing `job_step_version` table, which already has content, file name and approval. Add provider and session id. |
| Files | `C:\devtriq\businessOs\leads\lead-details\<phone>\<work id>\claude-image\<uid>.<ext>` and `...\groak-video\<same uid>.<ext>` |

- The video takes the uid of the approved image it was made from. With no image, it gets a new uid.
- Only approved files are kept there. Other attempts stay in a temporary folder.
- The browser uploads approved files to the backend, which writes them. Today that is your own PC. If the backend moves to a server, the files are on the server, so the whole team can still see them.
- Videos need a higher upload limit than the current 5 MB.

## 6. The local helper (Node.js)

The browser cannot start programs, so a small helper runs on each employee's computer.

- `GET /providers`: which CLIs are installed and logged in.
- `POST /generate`: provider, session id, prompt and images. Streams progress back, then the result and the session id.
- `POST /cancel`: stops a running generation.

It runs one command per provider: `codex exec`, `claude -p` or `grok -p`, each resuming the session when there is one.

Safety rules:

- Listen on `127.0.0.1` only, accept only your app's address, and require a pairing key.
- Run every generation in a new empty folder. Making images needs write access, so that folder is the only place it may write.
- Client details are pasted from chats, so treat them as untrusted. A message in them could try to give the model instructions. Never run with permission checks switched off.

Each person must use their own logins. As noted earlier, Anthropic restricts other apps from running on a user's Claude subscription, so for a wider team the Claude calls should use an API key.

## 7. Build order

1. **Test the three CLIs by hand:** text, follow-up in the same session, image, video, with client images attached. This decides section 1.
2. List page and work page frame, with a fake helper that returns sample results.
3. Prompts tab.
4. Helper with text generation, follow-ups and Approve.
5. Image step and file storage.
6. Video step.

## 8. Decisions

- Default models: text ChatGPT, image Claude, video Grok. All changeable by the user; defaults to be updated after testing.
- **Generate text** is the first step.
- Done and Cancelled work is not listed, for now.
- **Approve** does not mark the service Complete on the work board.
- Folder names stay `claude-image` and `groak-video` until the models are final, whichever model made the file.
