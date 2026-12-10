// forecast.js — 3-day forecast from Open-Meteo (free, no API key).
// @command
// @desc 3-day forecast: forecast [city] (default: its city option)
// @connects api.open-meteo.com geocoding-api.open-meteo.com
// @usage [<city>]
// @title 3-day forecast
// @icon partly_cloudy_day
// @author Kolahal
// @version 1.2
// @requires 0.5.16
// @widget list 2x2
// @at 07:00
// @option city "" Default city; empty: London
//
// Usage:
//   forecast                  forecast for its city option (London if it's empty)
//   forecast Tokyo            forecast for Tokyo
//
// Its widget, once you placed it on the widgets page, lists the three days.

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";

// A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  return log(fmt.color("bad", what), why);
};

const line = (argline || "").trim();

// The default city was saved with --default before it was an option.
const setDefault = line.match(/^--default\s+(.+)$/);
if (setDefault) {
  return log(fmt.color("muted", `The default city is an option now: plugin set forecast city ${setDefault[1].trim()}`));
}

// A city saved with --default still counts until the option is set.
const city = line || (options.city || "").trim() || store.get("city") || "London";

// WMO weather codes -> short text.
function describe(code) {
  if (code === 0) return "clear";
  if (code <= 2) return "partly cloudy";
  if (code === 3) return "overcast";
  if (code <= 48) return "fog";
  if (code <= 57) return "drizzle";
  if (code <= 67) return "rain";
  if (code <= 77) return "snow";
  if (code <= 82) return "showers";
  if (code <= 86) return "snow showers";
  return "thunderstorm";
}

async function getJson(url) {
  const r = await http.get(url);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return JSON.parse(r.body);
}

let place, data;
try {
  const geo = await getJson(
    `https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${encodeURIComponent(city)}`
  );
  if (!geo.results || geo.results.length === 0) return fail("No forecast", `No place named '${city}'`);
  place = geo.results[0];
  data = await getJson(
    "https://api.open-meteo.com/v1/forecast" +
      `?latitude=${place.latitude}&longitude=${place.longitude}` +
      "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
      "&timezone=auto&forecast_days=3"
  );
} catch (e) {
  return fail("No forecast", `${e.message || e}`);
}

const d = data.daily;
if (!d || !d.time || d.time.length === 0) return fail("No forecast", "Open-Meteo sent no days");

const names = ["Today", "Tomorrow"];
const WEEKDAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const where = [place.name, place.country_code].filter(Boolean).join(", ");

// The place is the title; one row per day under it.
const rows = [];
for (let i = 0; i < d.time.length; i++) {
  const day = WEEKDAYS[new Date(d.time[i] + "T12:00:00Z").getUTCDay()];
  const hi = Math.round(d.temperature_2m_max[i]);
  const lo = Math.round(d.temperature_2m_min[i]);
  const rain = d.precipitation_probability_max ? d.precipitation_probability_max[i] : null;
  rows.push({ label: names[i] || day, day, code: d.weather_code[i], lo, hi, rain });
}

// WMO weather codes -> a symbol for the sky.
function icon(code) {
  if (code === 0) return "☀️";
  if (code <= 2) return "⛅";
  if (code === 3) return "☁️";
  if (code <= 48) return "🌫️";
  if (code <= 67) return "🌧️";
  if (code <= 77) return "❄️";
  if (code <= 82) return "🌦️";
  if (code <= 86) return "🌨️";
  return "⛈️";
}

// WMO weather codes -> the name of the widget's icon, which the card draws in its colour.
function skyIcon(code) {
  if (code === 0) return "sun";
  if (code <= 3) return "cloud";
  if (code <= 48) return "fog";
  if (code <= 67) return "rain";
  if (code <= 77) return "snow";
  if (code <= 82) return "rain";
  if (code <= 86) return "snow";
  return "storm";
}

// One bar a day, from its low to its high, all on one scale, so the days compare at a glance: the
// day and its sky, the low, the bar, the high, and a chance of rain from 30% (in the warning colour
// from 60%).
const days = rows.map((r) => {
  const rain = r.rain != null && r.rain >= 30 ? " " + fmt.color(r.rain >= 60 ? "warn" : "muted", `☂ ${r.rain}%`) : "";
  return [`${r.label} ${icon(r.code)}`, r.lo, r.hi, `${r.lo}°`, `${r.hi}°${rain}`];
});
if (!quiet) {
  log(where, fmt.ranges(days, { color: "warn" }), {
    url: `https://open-meteo.com/en/docs#latitude=${place.latitude}&longitude=${place.longitude}`,
  });
}

// Its widget, in the same runs: one row a day, with its sky, its low and high, and a bar from the
// one to the other, all on one scale. The days have their short names, so a 2×2 card has room for
// the bars. A tap runs forecast again and turns home to the log.
if (typeof widget !== "undefined" && !line) {
  widget.show({
    title: where,
    icon: rows.length ? skyIcon(rows[0].code) : "cloud",
    items: rows.map((r) => ({
      title: r.day,
      icon: skyIcon(r.code),
      detail: describe(r.code),
      trailing: `${r.lo}–${r.hi}°`,
      // A day the service sent without a low or a high has no bar, rather than failing the card.
      range: Number.isFinite(r.lo) && Number.isFinite(r.hi) && r.lo <= r.hi ? { low: r.lo, high: r.hi } : undefined,
    })),
    tap: { args: "", page: "log" },
  });
}
