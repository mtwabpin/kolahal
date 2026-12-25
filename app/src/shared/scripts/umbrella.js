// umbrella.js: when it rains in the next 24 hours, and a word in the morning when you need an umbrella. From Open-Meteo (free, no API key).
// @command
// @desc When it rains in the next 24 hours: "Rain from 16:00 to 19:00", with the chance of each hour on a card and a page. A notification in the morning on days with rain
// @usage [<city>|city <city>]
// @title Umbrella
// @icon umbrella
// @author Kolahal
// @version 1.0
// @widget columns 4x2
// @page day
// @at 07:00
// @notify
// @modules place, rain
// @option chance 40 [number 10..90 %] From which chance of rain an hour counts
// @option until 21:00 [time] The morning's notification looks this far ahead
// @tags rain, snow, umbrella, weather, forecast
// @requires 1.18.0
// @uses internet
// @connects geocoding-api.open-meteo.com api.open-meteo.com
// @service Open-Meteo
// @terms https://open-meteo.com/en/terms
// @content data
//
// Usage:
//   umbrella                   when it rains next, for your city
//   umbrella city Lyon         your city from now on; for one of several: umbrella city Springfield, Illinois
//   umbrella Oslo              the same for another city, once
//   gui umbrella               the page
//
// The widget says when rain begins or ends, over the coming hours side by side: the chance of rain as a bar, and how
// much falls in millimeters. A tap opens the page with all 24 hours. City there sets where you are.
//
// Each morning at 7:00 it looks at the day. When it is going to rain before 21:00 a notification says from when; on a
// dry day it says nothing. Switch the plugin's notifications on for that. Its sheet changes the time.
//
// It asks Open-Meteo for the city's coordinates once, and for its forecast at most every 15 minutes while a card or the
// page shows. Without internet it shows the last forecast for up to 6 hours, and says from when it is. The hours are
// those of the city's own clock.
//
// For authors: this is an example of a plugin in JavaScript with its code in three files. This one decides what a run
// does and what it shows, modules/place.js finds a city, and modules/rain.js reads the forecast. A module's functions
// can be async; the module itself can't await.

const { findPlace, placeName } = require("place");
const { forecast, describe } = require("rain");

const started = event && event.name;
const values = event && event.values;
const now = Math.floor(Date.now() / 1000);

const words = (argline || "").trim();
const setting = words.match(/^city(?:\s+(.*))?$/i);
const typed = setting || words === "day" ? "" : words;

const cityForm = (place) => ({
  title: "City",
  button: "Save",
  fields: [{ name: "city", kind: "text", label: "City", hint: "Lyon", max: 80, value: place ? place.asked : undefined }],
});

let place = null;
try {
  place = JSON.parse(store.get("place") || "null");
} catch (e) {
  // Not readable: as if none was set.
}

// ---- a new city, or one asked for once -------------------------------------------------------------------

let once = null;
const wanted = values ? String(values.city || "").trim() : setting ? (setting[1] || "").trim() : typed;
if (values && !wanted) return form.error("Required", "city");
if (setting && !values && !wanted) return log("Usage: umbrella city <city>", "Such as umbrella city Lyon");
if (wanted) {
  let found;
  try {
    found = await findPlace(wanted);
  } catch (e) {
    const why = String(e.message || e);
    return values ? form.error(why.slice(0, 120), "city") : log(fmt.color("bad", "Couldn't look up the city"), why);
  }
  if (!found) {
    return values ? form.error("No city of that name", "city") : log(`No city called ${wanted}`, "Check the spelling, or name a larger one near it");
  }
  if (setting) {
    place = found;
    store.set("place", JSON.stringify(place));
    store.set("last", null);
  } else {
    once = found;
  }
}

// ---- without a city ---------------------------------------------------------------------------------------

const where = once || place;
if (!where) {
  if (widget) {
    widget.show({
      kind: "text", title: "Umbrella", icon: "umbrella", text: "Which city? Tap to set it",
      tap: { args: "city", label: "Set the city", form: cityForm() },
    });
  }
  if (started === "page" || words === "day") {
    const ask = {
      title: "Umbrella",
      cards: [{ kind: "text", text: "It says when it rains in the next 24 hours. City sets where you are." }],
      buttons: [{ label: "City", icon: "location_on", args: "city", form: cityForm() }],
    };
    if (page.show(ask)) return;
  }
  // The morning's run and the card's have nothing to say yet.
  if (started) return;
  return log("Which city?", "To set it: umbrella city Lyon", { copy: "umbrella city Lyon" });
}

// ---- the forecast -----------------------------------------------------------------------------------------

const chance = Math.max(10, Math.min(90, Number(options.chance) || 40));
let sky;
try {
  sky = await forecast(where, { now, chance, keep: !once });
} catch (e) {
  const why = String(e.message || e);
  if (started === "page" || words === "day") {
    const failed = {
      title: "Umbrella",
      subtitle: placeName(where),
      cards: [{ kind: "text", text: `No forecast: ${why}`.slice(0, 300) }],
      buttons: [{ label: "City", icon: "location_on", args: "city", form: cityForm(place) }],
      refresh: { args: "day" },
    };
    if (page.show(failed)) return;
  }
  // The card keeps what it showed and says that it is old; the morning's run counts as failed.
  if (started) throw new Error(`No forecast: ${why}`);
  return log(fmt.color("bad", "No forecast"), why);
}

const said = describe(sky, now);
const old = sky.old ? `Forecast of ${fmt.clock(sky.at)}` : null;
if (!once) status(said.title);

// ---- the card ---------------------------------------------------------------------------------------------

const mm = (n) => (n >= 9.95 ? String(Math.round(n)) : n.toFixed(1));

if (widget && !once) {
  widget.show({
    title: said.title,
    icon: said.now ? (said.snow ? "snow" : "rain") : "umbrella",
    footer: [placeName(where), old].filter(Boolean).join(", ").slice(0, 60),
    items: sky.hours.slice(0, 12).map((h, i) => ({
      top: i === 0 ? "Now" : fmt.clock(h.from + sky.shift).slice(0, 12),
      level: h.chance / 100,
      value: `${h.chance}%`,
      detail: h.mm >= 0.05 ? mm(h.mm) : undefined,
      color: h.wet ? "info" : "muted",
      now: i === 0 || undefined,
    })),
    tap: { args: "day", page: "plugin", label: "Open the day" },
    staleAfter: 900,
  });
}

// ---- the morning ------------------------------------------------------------------------------------------

if (started === "at") {
  const m = /^(\d{1,2}):(\d\d)$/.exec(String(options.until || "").trim());
  const until = m && Number(m[1]) < 24 && Number(m[2]) < 60 ? Number(m[1]) * 60 + Number(m[2]) : 21 * 60;
  const spell = sky.spells[0];
  if (!spell) return;
  // The place's own clock: what begins tomorrow, or after that time, isn't for this morning.
  const clock = (t) => new Date((t + sky.offset) * 1000);
  const same = clock(spell.from).getUTCDate() === clock(now).getUTCDate();
  if (!said.now && !(same && clock(spell.from).getUTCHours() * 60 < until)) return;
  if (!notify(said.title, said.detail)) log(said.title, said.detail);
  return;
}
if (started === "widget") return;

// ---- the page and the log ---------------------------------------------------------------------------------

if (started === "page" || words === "day") {
  const hours = sky.hours;
  const cards = [
    { kind: "stat", size: "4x1", icon: said.now ? (said.snow ? "snow" : "rain") : "umbrella", value: said.short, label: said.detail, color: sky.spells.length ? "info" : undefined },
  ];
  // With no chance at all it would be an empty frame.
  if (hours.some((h) => h.chance > 0)) {
    cards.push({
      kind: "chart", size: "4x4", title: "Chance of rain", style: "bars", min: 0, max: 100, highlight: false, color: "muted",
      points: hours.map((h) => h.chance),
      labels: hours.map((h) => fmt.clock(h.from + sky.shift)),
      texts: hours.map((h) => (h.mm >= 0.05 ? `${h.chance}%, ${mm(h.mm)} mm` : `${h.chance}%`)),
      zones: [{ from: chance, color: "info" }],
      summary: `The chance of rain for each of the next ${hours.length} hours. ${said.title}`.slice(0, 200),
    });
  }
  if (sky.spells.length > 1) {
    cards.push({
      kind: "list", title: "Rain and snow",
      items: sky.spells.map((s) => ({
        title: sky.span(s), icon: s.snow ? "snow" : "rain", detail: `Up to ${s.chance}%`, trailing: s.mm >= 0.05 ? `${mm(s.mm)} mm` : undefined,
      })),
    });
  }
  const shown = {
    title: "Umbrella",
    subtitle: [placeName(where), old].filter(Boolean).join(", ").slice(0, 80),
    cards,
    buttons: [{ label: "City", icon: "location_on", args: "city", form: cityForm(place) }],
    refresh: { args: "day" },
    staleAfter: 900,
  };
  if (!page.show(shown)) page.log(shown);
  return;
}

// A tap on the card has filled the card.
if (event && event.widget) return;
log(said.title, [said.detail, [placeName(where), old].filter(Boolean).join(", ")].filter(Boolean).join("\n"));
