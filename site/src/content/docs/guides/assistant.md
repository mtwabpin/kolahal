---
title: Assistant
description: A page beside home where you chat with Claude, Gemini or ChatGPT, with your own API key. Answers come as cards and lists, or as plain text.
---

The Assistant is a page beside the terminal where you ask Claude, Gemini or ChatGPT a question and read the answer.
It uses your own API key from the service you choose, and it's in the full build only.

## Turning it on

1. Open **Settings → Assistant** and turn on **Show the Assistant page**, or run `config set assistant.page on`.
2. Swipe sideways on the home screen to the Assistant. By default it is the outermost page, past the widgets pages.
   To put it elsewhere, use [Page order](/guides/widgets/#page-order).
3. Enter an API key for the service you want. The page asks for one when the service has none, with a link to the
   page where the service makes keys, and **Ask** waits until a key is saved.

You get an API key from the service's own developer console:

- **Claude**: an Anthropic API key, from the Claude Console
- **Gemini**: a Google API key, from Google AI Studio
- **ChatGPT**: an OpenAI API key, from the OpenAI Platform

Each service bills its own account for what you ask. Kolahal doesn't charge or count anything.

## Asking

Type in the **Ask** bar at the bottom and tap **Ask**, the round send button at its end, or Send on the keyboard. A long question wraps over up to four lines. Your question and the answer appear one under the other, as a thread.
Ask a follow-up and the whole conversation goes with it, so you can say "make it shorter" or "and for Saturday?".

A new answer shows from its start, with your question at the top. A conversation you open from the list starts at
its last question. While the end of the thread is out of view, the down arrow at the bottom right (**Scroll to the end**) takes you there.

While an answer is on its way, the page says **Waiting for Claude** (or the service you chose), and **Ask** becomes
**Stop**, a square. Tap **Stop** to stop waiting: the question is then treated as one that got no answer.

If a question gets no answer, for example without a connection or when the service is busy, the card under it says
why and the question says **Not sent**: it isn't part of the conversation. Tap **Try again** to send it again, with
the service and model chosen now.

With TalkBack, a question reads as "You asked" and an answer as "Answer from" the service, and a new answer is
announced when it arrives.

At the top of the page:

- **Earlier conversations** (the clock) lists the conversations kept on the phone.
- **New conversation** (+) starts an empty thread.
- The service and model in use, for example **Claude · Sonnet ▾** (only **Sonnet ▾** on a narrow screen), opens
  a card with a column for each service and its models under it, the one that answers filled. Picking a model of
  another service switches both. With a large font, where the columns don't fit, it opens a short menu instead:
  the services in a row at its top, then the models of one; tap a service to see its models, then a model to pick
  it. A conversation can go on with another service: an answer from another service or model than the one before
  it says which above it, for example **Gemini · Flash**. Each service's first model is its default: fast and
  inexpensive. A service without a key is listed too, and the page asks for its key once you pick it.
- **Assistant settings** (the gear) opens Settings → Assistant.

While you type a question, the row with the title and these buttons is hidden, so the thread has more room. It
comes back when the keyboard goes down.

## Rich answers and plain text

With **Rich answers** on (the default), the model answers with A2UI, a format that describes a screen, and the page
draws it: titles, cards, rows of figures, lists, icons. For example, ask "compare the train and the car for a day at
the coast" and the answer can come back as two cards side by side.

If you tap a button in an answer, the thread says so with the button's label, for example **You tapped Show three
more**. The tap goes back to the model, with what you filled in or chose in that answer and the time, and the model's
reply changes that answer where it is. While another question waits for its answer, a tap does nothing and says so: tap
again after the answer.
A follow-up that changes an earlier answer changes it there too.

With **Rich answers** off, the model writes an ordinary answer. It shows as text you can select and copy, with
**bold**, *italics*, lists and headings. A block of code shows in a box of its own in a monospace font, with
**Copy code** beside it, and a table shows as lined-up columns. Both scroll sideways when they are wide.

Under each answer, **Copy** copies it: a plain answer as its text, Markdown and all, and a rich answer as the words
in it, one line each. To copy a question, long-press it and tap **Copy**.

If an answer can't be drawn, the page says so and shows the answer as it came. **Try again** asks the question
again in its place. If you ask something else instead, the model is told what went wrong.

What an answer can do is limited:

- It can't run a command, open a link or an app, or reach anything on the phone.
- Pictures, video and sound in an answer are never loaded: they show as a line of text.
- A link shows as text.

## Reporting an answer

If an answer is offensive, harmful or wrong, tap **Report** (the flag) under it. Pick a reason, add a note if you
like, and tap **Report**. The answer then says **Reported**, and the report stays with it in the conversation, so it
still says so when you open the conversation again. You don't leave the app, and nothing leaves the phone.

To tell the developer too, turn on **Email it to the developer too** before you tap **Report**. Your mail app then
opens a draft with the reason and note, the question, the answer, the service and model, and the app version. Your
API key and other conversations are never included. You read the draft and send it yourself.

## History

Conversations are kept on the phone, the newest 50. Tap **Earlier conversations** to open one: it continues
with the service and model it used. Tap the bin beside one to delete it, and **Undo** to bring it back.

To keep nothing, turn off **Keep history** in Settings → Assistant. New conversations aren't kept then, and the
list is hidden. **Delete all conversations** removes the ones already kept.

Conversations stay on this phone. They aren't in Kolahal's backup file or in Android's cloud backup.

## Settings

**Settings → Assistant** has:

- **Show the Assistant page**
- **Service**, and **Model**: the service's models, or another of its models typed by name. A model that isn't in
  the list yet works this way without an update.
- **API keys**: one row for each service. It says whether a key is saved, and where it is sent. Tap a row to
  add or replace the key, or the bin to remove it. A key you saved is never shown again.
- **Rich answers**
- **Custom instructions**: a text added to every conversation, for example "answer in Spanish" or "use metric units".
- **Keep history**, and **Delete all conversations**

`config` changes the same settings: see [Configuration keys](/reference/config/#assistant).

## What is sent

Your questions, the conversation so far and your custom instructions go to the service you chose, with your own
API key. The conversation includes the buttons you tapped in an answer, with what you filled in or chose there. Nothing else from the phone is sent: not the log, notifications, apps, files or anything a plugin wrote.

Each key is kept sealed on the phone, the same way as plugins' secrets, and is sent only to its own service.
It is never in a backup. See [Privacy & permissions](/reference/privacy/#the-assistant).
