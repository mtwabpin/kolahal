// sun.js — today's sunrise, sunset and day length (Open-Meteo, no key), and a page of the year.
// @command
// @desc Sunrise and sunset: sun | sun <city> | sun <lat> <lng> (city/coords are saved). gui sun opens a page with the year's day length
// @usage [<city>|<lat> <lng>|today [<city>|<lat> <lng>]]
// @title Sunrise and sunset
// @icon sun
// @author Kolahal
// @version 1.11
// @requires 0.5.38
// @widget sky 2x2
// @page today
// @at 05:00
// @uses internet
// @connects geocoding-api.open-meteo.com api.open-meteo.com
// @service Open-Meteo
// @terms https://open-meteo.com/en/terms
// @content data
//
// Usage:
//   sun                  use the saved location
//   sun Lisbon           look up a city and save it
//   sun 12.97 77.59      save coordinates directly
//   sun today            the same as sun
//   gui sun              a page of today and the year
//   gui sun today Lisbon the page for Lisbon, saved as the place
//
// Times are local to the location (timezone=auto), so no device timezone
// handling is needed.
//
// Its widget, once you placed it on the widgets page, is the sun on its path from sunrise to sunset
// at the saved location. Kolahal moves the sun as the day goes; the plugin gives the times once a
// day. A tap opens the page.
//
// The page shows how much longer or shorter the day is than yesterday, with its length; the sun's
// path; the week ahead, a row a day with its sunrise, sunset and daylight; and the day length in
// the middle of each month of the year, each bar named by its month, worked out on the phone
// (NOAA's formula for the sun's declination). In the polar night or under the midnight sun, a card
// says which in place of the change and the path, and the week shows only when the sun rises or
// sets in it. Times follow the phone's 12/24-hour setting. Place, its button, saves another place,
// as sun <city> does, and Refresh (or a drag down) asks again. Its request asks Open-Meteo for
// yesterday and the week too (past_days=1, forecast_days=7), in the same one request; the year
// needs no request. With its page switched off on its sheet, a tap writes what sun does. A typed
// command writes to the log; gui sun opens the page.

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
// In the page's Place form it is said under the field, so the sheet stays.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  if (values) return form.error(why, "place");
  return log(fmt.color("bad", what), why);
};

const line = (argline || "").trim();
// The page's button: a place to save, as sun <city> or sun <lat> <lng> does.
const placeButton = {
  label: "Place", icon: "location_on", args: "today",
  form: { title: "Place", fields: [{ name: "place", kind: "text", label: "City or lat lng", hint: "Lisbon", max: 80 }] },
};
// sun today [<city>|<lat> <lng>]: the page, from gui sun, a tap or the page's Place; typed, what sun
// writes. Its Place form gives the place in event.values.
const words = line.match(/^(\S+)\s*(.*)$/);
const paged = !!words && words[1].toLowerCase() === "today";
const values = event && event.values;
const asked = paged ? String((values && values.place) || words[2] || "").trim() : line;

async function getJson(url) {
  const r = await http.get(url);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return JSON.parse(r.body);
}

try {
  // Update the saved location if arguments were given.
  const coords = asked.match(/^(-?\d+(?:\.\d+)?)[\s,]+(-?\d+(?:\.\d+)?)$/);
  if (coords) {
    const lat = parseFloat(coords[1]);
    const lng = parseFloat(coords[2]);
    if (Math.abs(lat) > 90 || Math.abs(lng) > 180) return fail("No sun times", "Latitude goes to ±90 and longitude to ±180");
    store.set("lat", String(lat));
    store.set("lng", String(lng));
    store.set("place", `${lat}, ${lng}`);
  } else if (asked) {
    const geo = await getJson(
      `https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${encodeURIComponent(asked)}`
    );
    if (!geo.results || geo.results.length === 0) return fail("No sun times", `No place named '${asked}'`);
    const p = geo.results[0];
    store.set("lat", String(p.latitude));
    store.set("lng", String(p.longitude));
    store.set("place", [p.name, p.country_code].filter(Boolean).join(", "));
  }

  const lat = store.get("lat");
  const lng = store.get("lng");
  // Its daily run has no place to look up yet, and doesn't say so each morning.
  if ((!lat || !lng) && event && event.name === "at") return;
  if ((!lat || !lng) && quiet) throw new Error("No location yet: sun <city> or sun <lat> <lng>");
  // The page without a place: what to do, and its Place button.
  if ((!lat || !lng) && paged && page.show({
    title: "Sunrise and sunset",
    cards: [{ kind: "list", items: [], empty: "No place yet. Tap Place to pick one" }],
    buttons: [placeButton],
  })) return;
  if (!lat || !lng) return log(fmt.color("muted", "No location yet: sun <city> or sun <lat> <lng>"));

  const data = await getJson(
    `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lng}` +
      "&daily=sunrise,sunset,daylight_duration&timezone=auto" +
      // The page also asks for yesterday, for the change in the day's length, and the week ahead.
      (paged ? "&past_days=1&forecast_days=7" : "&forecast_days=1")
  );
  const d = data.daily;
  if (!d || !d.sunrise || d.sunrise.length === 0) return fail("No sun times", "Open-Meteo sent no times");

  // Today is the first day, or the second when the page asked for yesterday too.
  const t = paged && d.sunrise.length > 1 ? 1 : 0;
  // A time of the place's own ("2026-10-16T06:12") as seconds that fmt.clock and fmt.day write as
  // that same time and day; null without one.
  const wall = (iso) => {
    const m = String(iso || "").match(/^(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d)/);
    return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), Number(m[4]), Number(m[5])).getTime() / 1000 : null;
  };
  // "06:12", or "6:12 AM" with the 24-hour setting off.
  const clock = (iso) => (wall(iso) == null ? "–" : fmt.clock(wall(iso)));
  // A span as Kolahal writes one ("10h 52m", "11h"), rounded to the minute as a whole.
  const span = (s) => fmt.duration(Math.max(0, Math.round(s / 60)) * 60);
  const rise = clock(d.sunrise[t]);
  const set = clock(d.sunset[t]);
  const secs = d.daylight_duration ? d.daylight_duration[t] : null;

  // Big numbers: what matters now, large (the time to sunrise, the daylight left, or after sunset
  // the day's length), then sunrise and sunset; under them a bar of how much daylight has gone. The
  // times are the place's own, so they're read as UTC and compared with now moved by its offset.
  const at = (iso) => Date.parse(iso.length === 16 ? `${iso}:00Z` : `${iso}Z`);
  const from = d.sunrise[t] ? at(d.sunrise[t]) : NaN;
  const to = d.sunset[t] ? at(d.sunset[t]) : NaN;
  const now = Date.now() + (data.utc_offset_seconds || 0) * 1000;
  const day = secs != null ? span(secs) : null;
  let first;
  if (!(to > from)) first = day ? [day, "of daylight"] : null;
  else if (now < from) first = [span((from - now) / 1000), "to sunrise"];
  else if (now < to) first = [span((to - now) / 1000), "daylight left"];
  else first = day ? [day, "of daylight today"] : null;

  // Its widget: the sun's path from today's sunrise to sunset, as times in seconds (the place's
  // times moved back by its offset). Where the sun doesn't rise or set today, the day's length: in
  // the polar night both times are the same, and under the midnight sun they are a whole day apart
  // (00:00 to 00:00 the next day), which a sky card refuses.
  const place = store.get("place") || `${lat}, ${lng}`;
  const tap = { args: "today", page: "plugin", label: "Open the week and year" };
  const offset = (data.utc_offset_seconds || 0) * 1000;
  const sky = to > from && to - from < 86400000
    ? { kind: "sky", title: place, icon: "sun", color: "warn", rises: Math.floor((from - offset) / 1000), sets: Math.floor((to - offset) / 1000) }
    : { kind: "stat", title: place, icon: "sun", value: day || "–", label: "Of daylight" };
  // Old at the place's next midnight: a card kept for a whole day would show yesterday's sun, long set.
  const untilMidnight = Math.max(60, 86400 - (Math.floor(now / 1000) % 86400));
  widget.show({ ...sky, staleAfter: untilMidnight, tap });
  if (quiet) return;

  // A day without a sunrise or a sunset: which it is. Open-Meteo then sends 00:00 for both.
  const polar = secs === 0 || !(to > from) ? "night" : secs >= 86400 || to - from >= 86400000 ? "day" : null;
  const polarName = polar === "night" ? "Polar night" : "Midnight sun";
  const polarWhy = polar === "night" ? "The sun doesn't rise today" : "The sun doesn't set today";

  // The page: the change in the day's length on yesterday, the sun's path, the week's times, and
  // the year's day length.
  if (paged) {
    // The day's length at the place on a day of the year, in hours: the sun's declination by NOAA's
    // formula, and the hour angle at which its centre is 0.833° under the horizon (refraction and
    // its radius). 0 in the polar night, 24 under the midnight sun.
    const hoursOfDay = (year, month, dayOfMonth) => {
      const n = (Date.UTC(year, month, dayOfMonth) - Date.UTC(year, 0, 1)) / 86400000;
      const g = ((2 * Math.PI) / 365) * n;
      const decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) +
        0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
      const phi = (parseFloat(lat) * Math.PI) / 180;
      const cosH = (Math.sin((-0.833 * Math.PI) / 180) - Math.sin(phi) * Math.sin(decl)) / (Math.cos(phi) * Math.cos(decl));
      return (2 * ((Math.acos(Math.max(-1, Math.min(1, cosH))) * 180) / Math.PI)) / 15;
    };
    const today = new Date(now);
    const year = today.getUTCFullYear();
    const hours = [...Array(12)].map((_, m) => hoursOfDay(year, m, 15));
    const NAMES = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
    const cards = [];
    // The change on yesterday, large: "+2m 10s" longer, "−1m 5s" shorter, seconds and all, as it is
    // seconds a day near the solstices; the day's length beside it.
    const was = d.daylight_duration && t > 0 ? d.daylight_duration[t - 1] : null;
    // A polar day says which it is, once, in place of the change and the path.
    if (polar) {
      cards.push({ kind: "stat", icon: "sun", value: polarName, label: polarWhy });
    } else if (secs != null && was != null) {
      const diff = Math.round(secs - was);
      const a = Math.abs(diff);
      const amount = a >= 60 ? `${Math.floor(a / 60)}m ${a % 60}s` : `${a}s`;
      cards.push({
        kind: "stat", icon: "sun",
        value: diff === 0 ? "0s" : `${diff > 0 ? "+" : "−"}${amount}`,
        label: diff === 0 ? "As long as yesterday" : diff > 0 ? "Longer than yesterday" : "Shorter than yesterday",
        trend: diff === 0 ? "flat" : diff > 0 ? "up" : "down",
        more: [{ value: day, label: "today" }],
      });
    } else if (day) {
      cards.push({ kind: "stat", icon: "sun", value: day, label: "Of daylight today" });
    }
    // The place is the line under the page's title, so the path has no title of its own here.
    if (!polar) cards.push({ ...sky, title: undefined, size: "4x2" });
    // The week ahead, a row a day: its sunrise, sunset and length of daylight. The day is the answer's
    // own: near the poles a day's sunrise can come before its midnight. A day without them has "–".
    const week = [["Day", "Sunrise", "Sunset", "Daylight"]];
    for (let i = t; i < d.sunrise.length; i++) {
      const noon = wall(`${String((d.time && d.time[i]) || d.sunrise[i] || "").slice(0, 10)}T12:00`);
      const length = d.daylight_duration ? d.daylight_duration[i] : null;
      const turn = length == null || (length > 0 && length < 86400);
      week.push([noon == null ? "–" : fmt.day(noon), turn ? clock(d.sunrise[i]) : "–", turn ? clock(d.sunset[i]) : "–", length == null ? "–" : span(length)]);
    }
    // A week with no sunrise or sunset in it is left out: its rows would all be "00:00 00:00 0m".
    const turns = (d.daylight_duration || []).slice(t).some((s) => s > 0 && s < 86400);
    if (week.length > 2 && (!polar || turns)) cards.push({ kind: "table", title: "The week", rows: week, header: true, align: "lrrr" });
    cards.push({
      kind: "chart", style: "bars", color: "warn", points: hours.map((h) => Math.round(h * 10) / 10), min: 0,
      label: `Day length on the 15th of each month of ${year}`,
      labels: NAMES, texts: hours.map((h) => span(h * 3600)),
    });
    const shown = page.show({
      title: "Sunrise and sunset",
      subtitle: place,
      cards,
      buttons: [placeButton],
      refresh: { args: "today" },
      staleAfter: 3 * 3600,
    });
    if (shown) return;
  }

  if (polar) return log(place, `${fmt.stats([[polarName, day ? `${day} of daylight` : ""]])}\n${polarWhy}`);
  const numbers = fmt.stats([first, [rise, "sunrise"], [set, "sunset"]].filter(Boolean));
  const share = to > from ? Math.min(1, Math.max(0, (now - from) / (to - from))) : null;
  const under = [
    share == null ? null : fmt.bar(share, { color: "warn" }),
    day && first && first[1] !== "of daylight today" && first[1] !== "of daylight" ? `${day} of daylight today` : null,
  ].filter(Boolean);
  log(place, [numbers, ...under].join("\n"));
} catch (e) {
  // A run for the widget fails with the error as it is, so its card says why.
  if (quiet) throw e;
  return fail("No sun times", `${e.message || e}`);
}
