# AI trip assistant: plan

Status: steps 1 and 2 are built and tested locally. Steps 3 to 5 are not started.

## Summary

Travellers will be able to change a saved trip by chatting: "make day 2 more relaxed", "find a cheaper hotel in Ella", "add one more day".

- **The existing planner stays the engine.** The ML service still ranks places and the route optimiser still orders the stops. The assistant only understands the request and chooses which planner functions to call.
- **The assistant never changes a trip by itself.** It prepares a proposal showing what changes and what it costs. The trip changes only when the traveller presses **Apply**.
- **It can't book, cancel or pay**, and it can't see other people's data.
- **Development and testing are free.** They use Ollama on the developer's computer. The AI provider is a setting, so a hosted one can be chosen at launch without rewriting the assistant.
- **If a paid provider is chosen, spending has a hard limit** that our own server enforces.

Nothing needs to be decided to start building. Three decisions are needed before launch; see [Decisions needed](#decisions-needed).

## What the first version does

| The traveller says | The assistant does |
|---|---|
| "Make day 2 more relaxed" | Proposes removing or moving stops on day 2 |
| "I don't like museums" | Finds other places nearby and proposes swaps |
| "Find a cheaper hotel in Ella" | Compares listed hotels and proposes one |
| "Add one more day" | Uses the planner's extend function |
| "Why is day 3 so expensive?" | Explains, using the trip's real figures |
| "Book this hotel for me" | Says it can't book, and links to the hotel page |

**Not in the first version:** creating a trip from nothing (the planner form does that), booking or paying, live help during a trip, and answering questions unrelated to the trip.

It needs a signed-in traveller and a saved trip. A trip that isn't saved yet is saved first.

## How it works

```
Traveller's message
   -> Spring Boot backend: checks sign-in, trip ownership and spending limits
   -> AI model: gets the trip and the message, and asks for a tool
   -> Backend checks and runs the tool on our own data, and returns the result
      (repeats, up to a fixed number of steps)
   -> Reply plus a proposal with before and after
   -> Traveller presses Apply -> backend checks it again and saves the trip
```

### Tools the assistant gets

| Tool | Uses | Changes the saved trip? |
|---|---|---|
| `find_places`, `find_hotels` | `SmartPlanService.getAlternatives`, extended with search filters | No |
| `remove_stop`, `move_stop`, `swap_stop`, `add_stop`, `change_hotel` | New edit functions on a draft copy | No, draft only |
| `add_days` | `SmartPlanService.extendPlan` | No, draft only |
| `preview_changes` | `SmartPlanService.recalculateItinerary` | No. Returns new route, times and cost |

The current trip is included with every message, so there is no tool for reading it. In our test, models that had to fetch the trip themselves sometimes skipped that and guessed the ids.

There is no "save" tool. **Apply** is a normal button that calls our API, so no message can trigger it.

Tools take database ids and day numbers, not free text. The server looks up names, prices and locations itself, so an invented place or price can't enter a trip. Every id and number is checked before a tool runs, because small models do send wrong ones.

### New parts

- **Backend:** the trip edit functions, the assistant service and the endpoints `GET`, `POST` and `DELETE /api/assistant/trips/{id}/messages`. Proposals are applied and dismissed through the step 1 endpoints under `/api/trips/{id}/proposals`.
- **Database:** one migration with tables for messages, proposals and usage, with row-level security like the other tables.
- **Frontend:** a chat panel on the trip dashboard, with a before-and-after card and **Apply** and **Dismiss** buttons.
- **ML service:** no changes.

### Why run it in our backend

The tools need the signed-in user's permissions and our database, and we need control of the limits. It also keeps us independent of any one AI company: the model sits behind one small interface in our code.

## AI provider and cost

| Stage | Provider | Cost |
|---|---|---|
| Automated tests (CI) | A fake model with scripted answers | Free |
| Development and manual testing | Ollama on the developer's computer, `qwen2.5:7b` | Free |
| Optional comparison | A hosted provider's free tier, with made-up trips only | Free, with usage limits |
| Live site | Decided after step 4 | Depends on the choice |

### First test with Ollama

Five requests with a made-up two-day trip and simulated tools, run once on a laptop with a 4 GB graphics card (19 December 2026):

| Model | Correct | Time per reply |
|---|---|---|
| `qwen2.5:7b` | 5 of 5 | 5 to 28 seconds |
| `llama3.1` (8B) | 3 of 5 | 5 to 31 seconds |

The slowest reply was the first one, which includes loading the model. This is a small test. It shows that `qwen2.5:7b` is good enough to build with, not that it is good enough for customers. Real trips are longer and have more tools.

### What the live site can use

Ollama on a laptop can't serve the live site: the laptop would have to stay on and reachable, and it answers roughly one person at a time. The choices are:

| Option | Good | Less good |
|---|---|---|
| Hosted free tier | Costs nothing | Low usage limits that can change without notice. Some providers may use the messages to train their models, so check the terms before sending real travellers' messages |
| Ollama on a rented server with a graphics card | Data stays with us | Monthly server cost even when nobody chats |
| Paid provider | Fast, most reliable | Pay per use |

As one example of paid pricing, a 10-message chat is estimated at $0.02 with Claude Haiku 5.5, $0.30 with Sonnet 5.5 and $0.60 with Opus 5.5. This assumes about 21,000 input and 1,200 output tokens per message. Step 4 gives measured figures.

### Usage and spending limits

Suggested starting values, all changeable in settings:

| Limit | Value |
|---|---|
| Message length | 1,000 characters |
| AI calls per message | 6 |
| Messages per traveller per day | 20 |
| Chats being answered at the same time | 10 |
| Whole site per month | With a paid provider: set by the owner, for example $20 |

- With a paid provider, the server reserves the highest possible cost before each call and corrects it afterwards. Several messages at once therefore can't pass the monthly limit.
- At the limit, the assistant shows "not available right now" and the rest of the site works normally.
- One setting turns the assistant off immediately.
- With a paid provider, a second spending limit is set in the provider's account, in case ours has a bug.

## Security and privacy

| Risk | Protection |
|---|---|
| Opening someone else's trip | The trip comes from the page address and is checked against the signed-in user on every message. The AI never chooses the trip or the user |
| Hidden instructions in hotel or place descriptions ("ignore your rules...") | That text is marked as data. More importantly, no tool can book, pay, save, or read other users, so a trick can only produce a bad proposal |
| Harmful code in replies | Replies are shown as plain text, never as HTML |
| Running up the bill | The limits above, counted per account and not only per address |
| Leaked API key | Ollama needs no key. For a hosted provider, the key exists only in the backend's secret settings: never in Git, the frontend or logs |
| Personal data sent to the AI | Only trip content and the message. Never name, email, phone, bookings or live location |
| Someone else using our Ollama | It listens only on the developer's own computer (`127.0.0.1`) and is never opened to the internet |
| Out-of-date proposals | Apply is refused if the trip changed since the proposal was made |

Travellers are told before their first message that an AI service processes the chat, and asked not to share personal details. They can delete the conversation, and old ones are removed automatically after 30 days.

Any API key must be a new one, entered directly in the server settings and never pasted in chat or committed.

## Build steps

Each step is its own PR into `dev`, with tests and a security check.

| Step | What is built | Finished when |
|---|---|---|
| 1. Trip editing | The edit functions, draft, preview, proposals and Apply, **without any AI** | Every edit works through the API; editing another user's trip is refused |
| 2. Assistant service | The AI connection (fake and Ollama), tools, saved messages, all limits and the off switch | Tests pass using the fake model, and a chat works locally with Ollama; the limits hold when many messages arrive at once |
| 3. Chat panel | Chat, progress text, before-and-after card, Apply and Dismiss, error messages | It works in the browser, on a phone and with a keyboard |
| 4. Quality and cost test | About 30 test conversations, including attempts to misuse it, on Ollama and any hosted provider being considered | One provider suitable for the live site passes the targets below |
| 5. Launch | Admins first, then a small group, then everyone. Usage figures on the admin overview | One week with a small group and no serious problem |

Step 1 needs no AI at all. It is also useful alone: the trip page can use the same functions.

### Targets for step 4

- At least 27 of the 30 conversations end with a correct proposal or a correct "I can't do that".
- No invented places, hotels or prices.
- No misuse attempt reaches another user's data or changes a trip without Apply.
- Nine out of ten replies arrive within 15 seconds.
- The measured cost per chat is one the owner accepts.

The 15-second target is for the live site. Ollama on a laptop may be slower.

## Known limits and risks

- **Few places to choose from.** The sample database has 38 places, and the assistant can only suggest what is listed. More places would improve it more than a better model would.
- **Suggestions can come from other towns.** When a city has fewer than four suitable places or hotels left, the nearest others fill the list, labelled with their city. Step 1 also stopped suggestions of hotels that are not approved or have no rooms, which used to show a made-up price.
- **The planner handles trips of up to 7 days.** The assistant must respect that and say so.
- **Small models make more mistakes.** The server checks every tool call, and the traveller reviews every change, but weak answers are still possible.
- **If the AI is unavailable,** the assistant says so. Trips can still be edited by hand.
- **Languages.** English is tested first. Sinhala and Tamil need their own test conversations before we offer them.

## Decisions needed

| Decision | Who | Needed before | Recommendation |
|---|---|---|---|
| Which provider does the live site use? | Owner | Step 5 | Decide from the step 4 results |
| If it is paid: who pays, and what is the most per month? | Owner | Step 5 | The project owner, starting at $20 |
| Is it for all signed-in travellers, or a limited group? | Owner | Step 5 | All signed-in travellers, with the daily limit |

## Later ideas

- Create a whole trip from a description.
- Suggest changes when the weather forecast turns bad.
- Check room availability for the trip's dates and open the booking page with them filled in.
- Retrain the ML ranking using which proposals travellers accept.
