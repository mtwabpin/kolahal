// @title OpenRouter
// @desc Ask any of OpenRouter's models a question with your own OpenRouter API key: openrouter <question>
// @author Kolahal
// @version 1.5
// @command
// @usage <question>
// @secret OPENROUTER_API_KEY openrouter.ai An OpenRouter API key: openrouter.ai → Keys
// @option model openai/gpt-6-luna The model, as openrouter.ai/models names it: openai/gpt-6-luna, anthropic/claude-haiku-5.5…
// @option system "" Instructions for every answer (empty: short answers in plain text)
// @tags ai, assistant
// @requires 0.5.23
// @uses internet
// @connects openrouter.ai
// @service OpenRouter
// @terms https://openrouter.ai/terms
// @content ai
//
// Talks to: openrouter.ai (its chat completions API), with your key. OpenRouter passes the question
// and the instructions on to the model's own company.
//
//   openrouter why is the sky blue     one question, one answer; nothing of it is kept
//
// One key and one balance for models of many companies. Set the key once:
// `plugin secret openrouter OPENROUTER_API_KEY`, or Plugins → openrouter → Secrets. It is kept
// encrypted, and Kolahal puts it in the request to openrouter.ai only: the plugin never sees it.
// A model: `plugin set openrouter model google/gemini-3.5-flash-lite`.
//
// claude, gpt, gemini and ollama ask models the same way, each with its company's own key.

const NAME = "OpenRouter";
const SYSTEM = "Answer briefly, in plain text without Markdown: the answer is read on a phone.";

// A failure: what went wrong, then a hint a line. Copy gives the command a hint suggests.
const fail = (what, hints = [], copy) => log(fmt.color("bad", what), hints.join("\n") || null, copy ? { copy } : {});

const question = (argline || "").trim();
const model = (options.model || "").trim() || "openai/gpt-6-luna";
if (!question) return log(fmt.color("muted", "Usage: openrouter <question>"), `Model: ${model}`);

const key = secrets.get("OPENROUTER_API_KEY");
if (!key) {
  const set = "plugin secret openrouter OPENROUTER_API_KEY";
  return fail("No OpenRouter API key", ["Get one at openrouter.ai → Keys", `Then: ${set}`], set);
}

const body = {
  model,
  messages: [
    { role: "system", content: (options.system || "").trim() || SYSTEM },
    { role: "user", content: question },
  ],
  // A request waits up to 60 seconds (timeout below): low reasoning effort keeps within it. Models that
  // don't reason leave it out.
  max_tokens: 8000,
  reasoning: { effort: "low" },
};

let r;
try {
  r = await http.request({
    url: "https://openrouter.ai/api/v1/chat/completions",
    method: "POST",
    body,
    headers: { Authorization: `Bearer ${key}` },
    timeout: 60,
  });
} catch (e) {
  if (/time.?out/i.test(String(e.message || e))) {
    const faster = "plugin set openrouter model openai/gpt-6-luna";
    // Already that model: only the first hint.
    if (faster.endsWith(` ${model}`)) return fail(`${model} took too long to answer`, ["Ask for a shorter answer"]);
    return fail(`${model} took too long to answer`, ["Ask for a shorter answer", `Or a faster model: ${faster}`], faster);
  }
  return fail(`Couldn't reach ${NAME}`, ["Check the connection and try again"]);
}

let json = null;
try { json = JSON.parse(r.body); } catch (e) { /* an error page: the status says enough */ }

// OpenRouter can also answer 200 with an error in place of the answer.
const error = (json && (json.error || (json.choices && json.choices[0] && json.choices[0].error))) || null;
if (!r.ok || error) {
  const httpStatus = r.ok ? Number(error.code) || 0 : r.status;
  const message = String((error && error.message) || "");
  if (httpStatus === 401) {
    const set = "plugin secret openrouter OPENROUTER_API_KEY";
    return fail("OpenRouter didn't accept the API key", [`Set it again: ${set}`], set);
  }
  if (httpStatus === 402) return fail("The OpenRouter account or key has no credit left", ["Add some at openrouter.ai, then try again"]);
  // The key's own limit, what the key may do, or a moderation or guardrail block: the message says which.
  if (httpStatus === 403) return fail(`${NAME} refused the question`, [message ? message.slice(0, 300) : "Check the key's limits at openrouter.ai → Keys"]);
  if (httpStatus === 429) return fail(`Too many questions to ${model} for now`, ["Try again in a moment, or choose another model"]);
  // The model is there, but the account's privacy settings or guardrails leave no company to ask.
  if (httpStatus === 404 && /data policy|privacy|guardrail/i.test(message)) return fail(`Your ${NAME} settings don't allow ${model}`, [message.slice(0, 300)]);
  if (httpStatus === 404 || /not a valid model|no endpoints found/i.test(message)) {
    return fail(`${NAME} has no model called ${model}`, ["Choose another: plugin set openrouter model <model>"], "plugin set openrouter model ");
  }
  if (httpStatus >= 500) return fail(`${model} is busy`, ["Try again in a moment, or choose another model"]);
  return fail(`${NAME} answered with an error${httpStatus ? ` (HTTP ${httpStatus})` : ""}`, message ? [message.slice(0, 300)] : []);
}
if (!json) return fail(`${NAME} sent something unexpected`, ["Try again"]);

const choice = (json.choices || [])[0];
if (!choice) return fail(`${model} gave an empty answer`, ["Try again"]);
if (choice.finish_reason === "length") return fail("The answer was too long and was cut off", ["Ask for a shorter one"]);
if (choice.finish_reason === "content_filter") return fail(`${model} declined to answer this`);
const message = choice.message || {};
const text = String(message.content || "").trim();
if (!text && message.refusal) return fail(`${model} declined to answer this`);
if (!text) return fail(`${model} gave an empty answer`, ["Try again"]);

// The answer, and the model that gave it muted under it. Copy text takes the whole answer.
log(text, json.model || model, { copy: text });
