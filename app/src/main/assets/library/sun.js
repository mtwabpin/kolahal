// sun.js — today's sunrise, sunset and day length (Open-Meteo, no key), and a page of the year.
// @command
// @desc Sunrise and sunset: sun | sun <city> | sun <lat> <lng> (city/coords are saved). gui sun opens a page with the year's day length
// @connects api.open-meteo.com geocoding-api.open-meteo.com
// @usage [<city>|<lat> <lng>|today [<city>|<lat> <lng>]]
// @title Sunrise and sunset
// @icon sun
// @author Kolahal
// @version 1.5
// @requires 0.5.38
// @widget sky 2x2
// @page today
// @at 05:00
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
// at the saved location. Kolahal moves the sun as the day goes; the script gives the times once a
// day. A tap opens the page.
//
// The page shows the sun's path, sunrise, sunset, the day's length and how much longer or shorter
// it is than yesterday's, and the day length in the middle of each month of the year, worked out
// on the phone (NOAA's formula for the sun's declination), with this month marked. Place, its
// button, saves another place, as sun <city> does. Its request asks Open-Meteo for yesterday too
// (past_days=1), for the change; the year needs no request. Pages are in Lab (Plugin pages on
// Settings' Lab page); without them, a tap writes what sun does. A typed command writes to the
// log; gui sun opens the page.

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";

// A failure: what didn't work, in the theme's bad colour, and why under it. In a run for the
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
  if ((!lat || !lng) && quiet) throw new Error("No location yet: sun <city> or sun <lat> <lng>");
  // The page without a place: what to do, and its Place button.
  if ((!lat || !lng) && paged && page.show({
    title: "Sunrise and sunset",
    cards: [{ kind: "text", size: "4x1", text: "No place yet: tap Place, or type sun <city>" }],
    buttons: [placeButton],
  })) return;
  if (!lat || !lng) return log(fmt.color("muted", "No location yet: sun <city> or sun <lat> <lng>"));

  const data = await getJson(
    `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lng}` +
      "&daily=sunrise,sunset,daylight_duration&timezone=auto&forecast_days=1" +
      // The page also asks for yesterday, for the change in the day's length.
      (paged ? "&past_days=1" : "")
  );
  const d = data.daily;
  if (!d || !d.sunrise || d.sunrise.length === 0) return fail("No sun times", "Open-Meteo sent no times");

  // Today is the last day (the first is yesterday when the page asked for it).
  const t = d.sunrise.length - 1;
  // "2026-10-16T06:12" -> "06:12"
  const hhmm = (iso) => (iso ? iso.slice(11, 16) : "--:--");
  const rise = hhmm(d.sunrise[t]);
  const set = hhmm(d.sunset[t]);
  const secs = d.daylight_duration ? d.daylight_duration[t] : null;
  // Rounded as a whole: the minutes alone could round up to "60m".
  const minutes = secs != null ? Math.round(secs / 60) : null;

  // Big numbers: what matters now, large (the time to sunrise, the daylight left, or after sunset
  // the day's length), then sunrise and sunset; under them a bar of how much daylight has gone. The
  // times are the place's own, so they're read as UTC and compared with now moved by its offset.
  const at = (iso) => Date.parse(iso.length === 16 ? `${iso}:00Z` : `${iso}Z`);
  const from = d.sunrise[t] ? at(d.sunrise[t]) : NaN;
  const to = d.sunset[t] ? at(d.sunset[t]) : NaN;
  const now = Date.now() + (data.utc_offset_seconds || 0) * 1000;
  const hm = (ms) => {
    const m = Math.max(0, Math.round(ms / 60000));
    return m >= 60 ? `${Math.floor(m / 60)}h ${m % 60}m` : `${m}m`;
  };
  const day = minutes != null ? `${Math.floor(minutes / 60)}h ${minutes % 60}m` : null;
  let first;
  if (!(to > from)) first = day ? [day, "of daylight"] : null;
  else if (now < from) first = [hm(from - now), "to sunrise"];
  else if (now < to) first = [hm(to - now), "daylight left"];
  else first = day ? [day, "of daylight today"] : null;

  // Its widget: the sun's path from today's sunrise to sunset, as times in seconds (the place's
  // times moved back by its offset). Where the sun doesn't rise or set today, the day's length: in
  // the polar night both times are the same, and under the midnight sun they are a whole day apart
  // (00:00 to 00:00 the next day), which a sky card refuses.
  const place = store.get("place") || `${lat}, ${lng}`;
  const tap = { args: "today", page: "plugin", label: "Open the year" };
  const offset = (data.utc_offset_seconds || 0) * 1000;
  const sky = to > from && to - from < 86400000
    ? { kind: "sky", title: place, icon: "sun", color: "warn", rises: Math.floor((from - offset) / 1000), sets: Math.floor((to - offset) / 1000) }
    : { kind: "stat", title: place, icon: "sun", value: day || "–", label: "Of daylight" };
  if (typeof widget !== "undefined") widget.show({ ...sky, staleAfter: 86400, tap });
  if (quiet) return;

  // The page: the sun's path, today's times with the change on yesterday, and the year's day length.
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
    const month = today.getUTCMonth();
    const points = [...Array(12)].map((_, m) => Math.round(hoursOfDay(year, m, 15) * 10) / 10);
    const NAMES = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
    // The change on yesterday: "+2m 10s", "−1m 5s".
    let change = null;
    const was = d.daylight_duration && t > 0 ? d.daylight_duration[t - 1] : null;
    if (secs != null && was != null) {
      const diff = Math.round(secs - was);
      const a = Math.abs(diff);
      const amount = a >= 60 ? `${Math.floor(a / 60)}m ${a % 60}s` : `${a}s`;
      change = diff === 0 ? "As long as yesterday" : `${diff > 0 ? "+" : "−"}${amount} on yesterday`;
    }
    const rows = [
      { title: "Sunrise", trailing: rise, icon: "sun", color: "warn" },
      { title: "Sunset", trailing: set, icon: "moon", color: "link" },
      ...(day ? [{ title: "Day length", detail: change || undefined, trailing: day, icon: "clock" }] : []),
    ];
    const inHours = (h) => { const m = Math.round(h * 60); return `${Math.floor(m / 60)}h ${m % 60}m`; };
    const shown = page.show({
      title: "Sunrise and sunset",
      subtitle: place,
      cards: [
        { ...sky, size: "4x2" },
        { kind: "list", size: "4x2", items: rows },
        {
          kind: "chart", size: "4x2", style: "bars", color: "warn", points, min: 0,
          value: day || inHours(points[month]), label: "Day length today, and by month",
          labels: ["Jan", "Dec"], marks: [{ at: month + 1, label: NAMES[month] }],
          summary: `Day length on the 15th of each month of ${year}, in hours: ${points.join(", ")}.`,
        },
      ],
      buttons: [placeButton],
    });
    if (shown) return;
  }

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
