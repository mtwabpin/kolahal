// forecast.js — the forecast from Open-Meteo (free, no API key): 3 days, and a page of 7 days.
// @command
// @desc Forecast for 3 days: forecast [city] (default: its city option). gui forecast opens a page of 7 days
// @usage [<city>|week [<city>]]
// @title Forecast
// @icon partly_cloudy_day
// @author Kolahal
// @version 1.11
// @requires 0.5.38
// @widget list 2x2
// @page week
// @at 07:00
// @option city "" Default city; empty: London
// @uses internet
// @connects geocoding-api.open-meteo.com api.open-meteo.com
// @service Open-Meteo
// @terms https://open-meteo.com/en/terms
// @content data
//
// Usage:
//   forecast                  forecast for its city option (London if it's empty)
//   forecast Tokyo            forecast for Tokyo
//   forecast week             7 days
//   forecast week Tokyo       7 days for Tokyo
//   gui forecast              a page of 7 days
//   gui forecast week Tokyo   the page for Tokyo
//
// Its widget, once you placed it on the widgets page, lists the three days. A tap on it opens the
// page of its city.
//
// The page shows 7 days: a row a day as on the card, with its sky, its chance of rain, and its low
// and high with a bar between them, all on one scale; then the chance of rain as bars, each named
// by its day (from 50% in the info color, from 80% in the warning color). City picks another city,
// and Refresh (or a drag down) fetches it again. It asks Open-Meteo for 7 days in place of 3, in the
// same one request, only when the page opens or refreshes. A typed command writes to the log:
// forecast week writes the 7 days there.

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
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

// forecast week [<city>]: the page of 7 days, or the 7 days in the log where none opens. Its City
// form gives the city in event.values.
const words = line.match(/^(\S+)\s*(.*)$/);
const weekly = !!words && words[1].toLowerCase() === "week";
const values = event && event.values;
const asked = weekly ? String((values && values.city) || words[2] || "").trim() : line;

// A city saved with --default still counts until the option is set.
const city = asked || (options.city || "").trim() || store.get("city") || "London";

// In the City form's run a failure is said under the field, so the sheet stays.
const refuse = (why) => (values ? form.error(why, "city") : fail("No forecast", why));

// WMO weather codes -> short text, with a capital: a row's detail shows as it is written.
function describe(code) {
  if (code === 0) return "Clear";
  if (code <= 2) return "Partly cloudy";
  if (code === 3) return "Overcast";
  if (code <= 48) return "Fog";
  if (code <= 57) return "Drizzle";
  if (code <= 67) return "Rain";
  if (code <= 77) return "Snow";
  if (code <= 82) return "Showers";
  if (code <= 86) return "Snow showers";
  return "Thunderstorm";
}

// [keep]: seconds a stored answer is good for.
async function getJson(url, keep) {
  const r = keep ? await http.cached(url, keep) : await http.get(url);
  if (!r.ok) throw new Error(`Open-Meteo answered HTTP ${r.status}`);
  try {
    return JSON.parse(r.body);
  } catch (e) {
    throw new Error("Open-Meteo sent something unexpected");
  }
}

let place, data;
try {
  // Where a city is doesn't change: asked once a month, not in every run.
  const geo = await getJson(
    `https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${encodeURIComponent(city)}`,
    30 * 86400
  );
  if (!geo.results || geo.results.length === 0) return refuse(`No place named '${city}'`);
  place = geo.results[0];
  data = await getJson(
    "https://api.open-meteo.com/v1/forecast" +
      `?latitude=${place.latitude}&longitude=${place.longitude}` +
      "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
      `&timezone=auto&forecast_days=${weekly ? 7 : 3}`
  );
} catch (e) {
  return refuse(`${e.message || e}`);
}

const d = data.daily;
if (!d || !d.time || d.time.length === 0) return refuse("Open-Meteo sent no days");

const names = ["Today", "Tomorrow"];
const WEEKDAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const where = [place.name, place.country_code].filter(Boolean).join(", ");

// The place is the title; one row per day under it. The first day is the place's today, whatever
// the phone's date is.
const rows = [];
for (let i = 0; i < d.time.length; i++) {
  // A day sent without its temperatures is left out: it would read as 0°.
  if (d.temperature_2m_max[i] == null || d.temperature_2m_min[i] == null) continue;
  const day = WEEKDAYS[new Date(d.time[i] + "T12:00:00Z").getUTCDay()];
  const hi = Math.round(d.temperature_2m_max[i]);
  const lo = Math.round(d.temperature_2m_min[i]);
  const rain = d.precipitation_probability_max ? d.precipitation_probability_max[i] : null;
  rows.push({ label: names[i] || day, day, code: d.weather_code[i], lo, hi, rain });
}
if (rows.length === 0) return refuse("Open-Meteo sent no days");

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

// WMO weather codes -> the name of the widget's icon, which the card draws in its color.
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

// A temperature with a minus sign, not a hyphen, before it below zero: "−3–4°".
const deg = (n) => (n < 0 ? `−${-n}` : String(n));

// A day's bar from its low to its high, on the scale the list shares; none for a day the service
// sent without a low or a high, rather than failing the card.
const rangeOf = (r) => (Number.isFinite(r.lo) && Number.isFinite(r.hi) && r.lo <= r.hi ? { low: r.lo, high: r.hi } : undefined);

// The page: a row a day as on the card, its low and high with the bar between them, and the chance
// of rain as bars, each named by its day. Returns false where no page can open.
function showPage() {
  const cards = [{
    kind: "list", title: "Days",
    items: rows.map((r) => ({
      title: r.label,
      icon: skyIcon(r.code),
      detail: describe(r.code) + (r.rain != null ? `, ${r.rain}% chance of rain` : ""),
      trailing: `${deg(r.lo)}–${deg(r.hi)}°`,
      range: rangeOf(r),
    })),
  }];
  if (d.precipitation_probability_max) {
    const rains = rows.map((r) => (r.rain == null ? 0 : r.rain));
    cards.push({
      kind: "chart", style: "bars", color: "muted", points: rains, min: 0, max: 100,
      zones: [{ from: 50, color: "info" }, { from: 80, color: "warn" }],
      value: `${Math.max(0, ...rains)}%`, label: "Highest chance of rain",
      labels: rows.map((r) => r.label),
      texts: rains.map((n) => `${n}%`),
    });
  }
  return page.show({
    title: "Forecast",
    subtitle: `${where}, ${rows.length} days`,
    cards,
    buttons: [
      {
        label: "City", icon: "location_on", args: "week",
        form: {
          title: "City",
          fields: [{ name: "city", kind: "text", label: "City", value: asked || undefined, hint: "Tokyo", max: 80, optional: true }],
        },
      },
    ],
    refresh: { args: `week ${asked}`.trim() },
  });
}
if (weekly && showPage()) return;

// One bar a day, from its low to its high, all on one scale, so the days compare at a glance: the
// day and its sky, the low, the bar, the high, and a chance of rain from 30% (in the warning color
// from 60%).
const days = rows.map((r) => {
  const rain = r.rain != null && r.rain >= 30 ? " " + fmt.color(r.rain >= 60 ? "warn" : "muted", `☂ ${r.rain}%`) : "";
  return [`${r.label} ${icon(r.code)}`, r.lo, r.hi, `${deg(r.lo)}°`, `${deg(r.hi)}°${rain}`];
});
if (!quiet) {
  log(where, fmt.ranges(days, { color: "warn" }), {
    url: `https://open-meteo.com/en/docs#latitude=${place.latitude}&longitude=${place.longitude}`,
  });
}

// Its widget, in the same runs: one row a day, with its sky, its low and high, and a bar from the
// one to the other, all on one scale. The days have their short names, so a 2×2 card has room for
// the bars. A tap opens the page of the card's city.
if (!line) {
  widget.show({
    title: where,
    icon: rows.length ? skyIcon(rows[0].code) : "cloud",
    items: rows.map((r) => ({
      title: r.day,
      icon: skyIcon(r.code),
      detail: describe(r.code),
      trailing: `${deg(r.lo)}–${deg(r.hi)}°`,
      range: rangeOf(r),
    })),
    tap: { args: `week ${(options.city || "").trim()}`.trim(), page: "plugin", label: "Open 7 days" },
  });
}
