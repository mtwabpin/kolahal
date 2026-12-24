// @title Air quality
// @icon air
// @desc Air quality: aqi [city], without one its city option (US, Indian or European index; the nearest station's with a WAQI token)
// @author Kolahal
// @version 1.19
// @command
// @usage [<city>|today [<city>]]
// @widget progress 2x1
// @page today
// @at 08:00
// @tags weather, air, health
// @requires 0.5.38
// @option city "" The city when you type none
// @option scale us|in|eu The index: us (US EPA), in (India's CPCB) or eu (European)
// @secret WAQI_TOKEN api.waqi.info Optional: your free token from aqicn.org/data-platform/token, for the nearest station's reading
// @uses internet
// @connects geocoding-api.open-meteo.com air-quality-api.open-meteo.com api.waqi.info
// @service Open-Meteo and the World Air Quality Index
// @terms https://open-meteo.com/en/terms
// @content data
//
// Talks to: geocoding-api.open-meteo.com and air-quality-api.open-meteo.com (free, no key), and
// api.waqi.info when you set a WAQI token. `aqi Delhi`, or `aqi` for its city option (`plugin set
// aqi city Tokyo`); `plugin set aqi scale in` for India's index. On a timer (no arguments) it keeps
// the latest figure as its status line: pin it (`plugin pin aqi`) to see it at the top of home.
// Its widget, once you placed it on the widgets page, shows that figure on a gauge, its arc colored
// by the scale's bands. A tap on it opens the page of its city.
//
// `gui aqi` (or `gui aqi today Delhi`) opens a page: the gauge; on the US and Indian
// scales the index hour by hour over the last 24 hours as bars in the bands' colors, each named by
// its hour, worked out from the same hourly readings, with the 24-hour figure over them; and a row
// per pollutant with its reading now and its own index as a bar in its band's color (on the
// European scale the readings alone), with where the numbers come from under them. With
// the nearest WAQI station, the gauge and the station, its time and WAQI's credit, and a button to
// the station's page. City picks another city, and Refresh (or a drag down) fetches it again. It
// asks nothing more than `aqi` does. A typed command writes to the log: `aqi today` writes what
// `aqi` does.
//
// Where the numbers come from:
// - Without a token, or with scale in or eu: Open-Meteo's model (CAMS, on a grid tens of km wide),
//   not a measurement. In a smog it can read far below the stations: Delhi one November morning
//   was 157 µg/m³ of PM2.5 in the model and 380–440 at the monitors.
// - us and in: two figures worked out here from Open-Meteo's hourly concentrations. "Last hour"
//   puts this hour's readings through the scale's table, as aqi.in, aqicn.org and IQAir do;
//   "24 hours" uses the scale's own averages (24-hour means of PM, 8-hour of CO and O₃, and NO₂
//   and SO₂ over 24 hours on India's scale, this hour on the US one). Past the top of a table the
//   count goes on at the top band's slope, with no stop at 500, as those sites do.
// - eu: Open-Meteo's European index, as it gives it.
// - With a WAQI token and scale us: the nearest station's latest reading on aqicn.org's US scale,
//   with its name, time and the credit WAQI asks for. WAQI has no measured 24-hour figure, so
//   there is none. A station more than 50 km away or 6 hours old, or an error, goes back to
//   Open-Meteo and says why. WAQI gives only the US scale, so in and eu stay on Open-Meteo.

// The widgets page asked for this run: it fills the widget and logs nothing.
const quiet = !!event && event.name === "widget";
// A run for a second or later widget (event.instance is "2", "3"…), which can have a city and a
// scale of its own: it fills that widget, and leaves the status line to the plugin's own options.
const further = !!event && !!event.instance;

// A failure: what didn't work, in the theme's bad color, and why under it. In a run for the
// widget it is an error instead, so the run counts as failed.
// In the page's City form it is said under the field, so the sheet stays.
const fail = (what, why) => {
  if (quiet) throw new Error(`${what}: ${why}`);
  if (event && event.values) return form.error(why, "city");
  return show(fmt.color("bad", what), why);
};

const line = (argline || "").trim();

// The default city was saved with --default before it was an option.
const setDefault = line.match(/^--default\s+(.+)$/);
if (setDefault) {
  return log(fmt.color("muted", `The default city is an option now: plugin set aqi city ${setDefault[1].trim()}`));
}

// aqi today [<city>]: the page. Its City form gives the city in event.values.
const words = line.match(/^(\S+)\s*(.*)$/);
const paged = !!words && words[1].toLowerCase() === "today";
const values = event && event.values;
const asked = paged ? String((values && values.city) || words[2] || "").trim() : line;

// A city saved with --default still counts until the option is set.
const city = asked || (options.city || "").trim() || store.get("city");
if (!city && quiet) throw new Error("No city yet: plugin set aqi city <city>");
if (!city) return log(fmt.color("muted", "No city yet: aqi <city>, or plugin set aqi city <city> to keep one"));

// "Fetching…" at once, which turns into the answer in place (log returns the line). The page's run
// has no such line: the page shows the answer, or the log gets it whole.
const pending = !quiet && !paged ? log(fmt.color("muted", `Fetching the air quality for ${city}…`)) : null;
function show(...a) {
  if (quiet) return undefined;
  return pending ? pending.set(...a) : log(...a);
}

// With [seconds], an answer younger than that is used again.
async function getJson(url, seconds) {
  const r = seconds ? await http.cached(url, seconds) : await http.get(url);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return JSON.parse(r.body);
}

// The same air reads far apart on the three scales: Delhi one November morning was 202 Very
// unhealthy on the US one, 307 Very poor on India's and 107 Extremely poor on Europe's.
// Each in bands: the band's top, its name and its color.
const BANDS = {
  us: [[50, "Good", "good"], [100, "Moderate", "warn"], [150, "Unhealthy for sensitive groups", "warn"],
    [200, "Unhealthy", "bad"], [300, "Very unhealthy", "bad"], [Infinity, "Hazardous", "bad"]],
  in: [[50, "Good", "good"], [100, "Satisfactory", "good"], [200, "Moderate", "warn"],
    [300, "Poor", "warn"], [400, "Very poor", "bad"], [Infinity, "Severe", "bad"]],
  eu: [[20, "Good", "good"], [40, "Fair", "good"], [60, "Moderate", "warn"],
    [80, "Poor", "warn"], [100, "Very poor", "bad"], [Infinity, "Extremely poor", "bad"]],
};
const scale = BANDS[options.scale] ? options.scale : "us";
const band = (aqi) => BANDS[scale].find(([top]) => aqi <= top).slice(1);

// The US (EPA, 2024) and Indian (CPCB) tables. Each pollutant: Open-Meteo's name, the hours its
// 24-hour figure averages, µg/m³ per the table's unit (ppm or ppb at 25 °C on the US one, mg/m³
// for CO on India's), the step readings are cut to, and the top of each band. India's scale ends
// with "and above"; its top band here is as wide as the one under it.
const TABLES = {
  us: {
    tops: [50, 100, 150, 200, 300, 500],
    rows: [
      ["pm2_5", 24, 1, 0.1, [9, 35.4, 55.4, 125.4, 225.4, 325.4]],
      ["pm10", 24, 1, 1, [54, 154, 254, 354, 424, 604]],
      ["ozone", 8, 1963, 0.001, [0.054, 0.07, 0.085, 0.105, 0.2]],
      ["carbon_monoxide", 8, 1145, 0.1, [4.4, 9.4, 12.4, 15.4, 30.4, 50.4]],
      ["nitrogen_dioxide", 1, 1.88, 1, [53, 100, 360, 649, 1249, 2049]],
      ["sulphur_dioxide", 1, 2.62, 1, [35, 75, 185, 304, 604, 1004]],
    ],
  },
  in: {
    tops: [50, 100, 200, 300, 400, 500],
    rows: [
      ["pm2_5", 24, 1, 1, [30, 60, 90, 120, 250, 380]],
      ["pm10", 24, 1, 1, [50, 100, 250, 350, 430, 510]],
      ["nitrogen_dioxide", 24, 1, 1, [40, 80, 180, 280, 400, 520]],
      ["sulphur_dioxide", 24, 1, 1, [40, 80, 380, 800, 1600, 2400]],
      ["carbon_monoxide", 8, 1000, 0.1, [1, 2, 10, 17, 34, 51]],
      ["ozone", 8, 1, 1, [50, 100, 168, 208, 748, 1288]],
    ],
  },
};

// One reading on a table: the band it falls in, by the scales' formula (a band runs from one step
// over the last band's top), and past the last band on at that band's slope.
function subIndex(c, step, highs, tops) {
  c = Math.floor(c / step + 1e-6) * step;
  let i = 0;
  while (i < highs.length - 1 && c > highs[i]) i++;
  const lo = i ? highs[i - 1] + step : 0;
  const from = i ? tops[i - 1] + 1 : 0;
  return from + ((c - lo) * (tops[i] - from)) / (highs[i] - lo);
}

// A figure from Open-Meteo's hourly readings (this hour last): each pollutant over its hours, or
// this hour alone, with at least three in four of them there; the highest counts.
function figure(hourly, thisHour) {
  const { tops, rows } = TABLES[scale];
  let top = null;
  for (const [name, hours, per, step, highs] of rows) {
    const n = thisHour ? 1 : hours;
    const values = (hourly[name] || []).slice(-n).filter((v) => v != null);
    if (values.length < Math.ceil(n * 0.75)) continue;
    const c = values.reduce((a, b) => a + b, 0) / values.length / per;
    top = Math.max(top ?? 0, subIndex(c, step, highs, tops));
  }
  return top == null ? null : Math.round(top);
}

// Kilometres between two points.
function km(lat1, lon1, lat2, lon2) {
  const r = Math.PI / 180;
  const a = Math.sin(((lat2 - lat1) * r) / 2) ** 2 +
    Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin(((lon2 - lon1) * r) / 2) ** 2;
  return 12742 * Math.asin(Math.sqrt(a));
}

const token = secrets.get("WAQI_TOKEN");
let place, station, away, why, current, hourly;
try {
  const geo = await getJson(
    `https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${encodeURIComponent(city)}`,
    86400 // A city stays where it is: its place is asked for once a day.
  );
  if (!geo.results || geo.results.length === 0) return fail("No air quality", `No place named '${city}'`);
  place = geo.results[0];
} catch (e) {
  return fail("No air quality", `${e.message || e}`);
}

// The nearest station, with a token on the US scale; anything amiss goes back to Open-Meteo.
if (token && scale === "us") {
  try {
    const w = await getJson(`https://api.waqi.info/feed/geo:${place.latitude};${place.longitude}/?token=${token}`);
    const d = w.data;
    if (w.status !== "ok") throw new Error(typeof d === "string" ? d : "no answer");
    const [lat, lon] = d.city?.geo || [];
    away = km(place.latitude, place.longitude, lat, lon);
    const age = (Date.now() - Date.parse(d.time?.iso)) / 3600000;
    if (typeof d.aqi !== "number") why = "the nearest station sent no reading";
    else if (!Number.isFinite(away)) why = "the nearest station doesn't say where it is";
    else if (!(away <= 50)) why = `the nearest station is ${Math.round(away)} km away`;
    else if (!(age < 6)) why = "the nearest station has nothing from the last 6 hours";
    else station = d;
  } catch (e) {
    why = `WAQI: ${e.message || e}`;
  }
}

if (!station) {
  try {
    const data = await getJson(
      "https://air-quality-api.open-meteo.com/v1/air-quality" +
        `?latitude=${place.latitude}&longitude=${place.longitude}&current=european_aqi&timezone=auto` +
        "&hourly=pm2_5,pm10,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide,ozone&past_hours=23&forecast_hours=1"
    );
    current = data.current || {};
    hourly = data.hourly || {};
  } catch (e) {
    return fail("No air quality", `${e.message || e}`);
  }
}

// A time the services give in the place's own time ("2026-12-12T09:00", "2026-12-12 09:00:00"), as
// seconds that fmt.clock writes as that same time of day; null for anything else.
function wall(text) {
  const m = String(text || "").match(/^(\d{4})-(\d\d)-(\d\d)[T ](\d\d):(\d\d)/);
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), Number(m[4]), Number(m[5])).getTime() / 1000 : null;
}

// The index rows ([name, figure]), the readings under them ([name, value, unit]) and lines of notes.
const POLLUTANTS = { pm25: "PM2.5", pm10: "PM10", o3: "O₃", no2: "NO₂", so2: "SO₂", co: "CO" };
let figures, readings, notes, url;
if (station) {
  const credit = (station.attributions || []).map((a) => a.name);
  if (!credit.some((n) => /World Air Quality Index/.test(n))) credit.push("World Air Quality Index Project");
  const t = wall(station.time.s);
  figures = [["Latest", Math.round(station.aqi)]];
  readings = [];
  notes = [
    `${(station.city.name || "Station").split(",")[0]}, ${Math.round(away)} km away` + (t == null ? "" : `, at ${fmt.clock(t)}`),
    ...(POLLUTANTS[station.dominentpol] ? [`Main pollutant: ${POLLUTANTS[station.dominentpol]}`] : []),
    `Data: ${credit.join(", ")}`,
  ];
  url = /^https:\/\//.test(station.city.url || "") ? station.city.url : "https://aqicn.org/";
} else {
  figures = scale === "eu"
    ? [["Index", current.european_aqi == null ? null : Math.round(current.european_aqi)]]
    : [["Last hour", figure(hourly, true)], ["24 hours", figure(hourly, false)]];
  if (figures[0][1] == null) return fail("No air quality", "Open-Meteo sent no reading");
  figures = figures.filter(([, v]) => v != null);
  // A pollutant with no reading this hour is left out: 0 would say the air has none of it.
  readings = [["PM2.5", "pm2_5"], ["PM10", "pm10"], ["NO₂", "nitrogen_dioxide"], ["O₃", "ozone"]]
    .map(([label, key]) => [label, (hourly[key] || []).slice(-1)[0]])
    .filter(([, v]) => v != null)
    .map(([label, v]) => [label, String(Math.round(v)), "µg/m³"]);
  notes = ["Open-Meteo's model, not a station" + (why ? ` (${why})` : "")];
  url = `https://open-meteo.com/en/docs/air-quality-api#latitude=${place.latitude}&longitude=${place.longitude}`;
}

// The gauge's zones: one for each color of the scale's bands, from 0 good, then warn, then bad.
const worst = BANDS[scale][BANDS[scale].length - 2][0];
const zones = [];
BANDS[scale].forEach(([, , color], i) => {
  if (!zones.length || zones[zones.length - 1].color !== color) zones.push({ from: i ? BANDS[scale][i - 1][0] + 1 : 0, color });
});
const where = [place.name, place.country_code].filter(Boolean).join(", ");
const name = `${scale.toUpperCase()} AQI`;

// The page: the gauge; the index hour by hour (the US and Indian scales), each hour named by its
// time; a row per pollutant; or with a station, its name, time and credit, and its page on
// aqicn.org. Returns false where no page can open.
function showPage() {
  const aqi = figures[0][1];
  // The subtitle names the scale, so the gauge has no unit. Its word is the band, and on the US and
  // Indian scales its title is the hour it covers.
  const gauge = {
    kind: "progress", size: "4x2", icon: "wind", style: "gauge", value: aqi, max: worst,
    text: String(aqi), label: band(aqi)[0], color: band(aqi)[1], zones,
  };
  if (figures[0][0] === "Last hour") gauge.title = "Last hour";
  const cards = [gauge];
  if (station) {
    cards.push({ kind: "text", title: "Nearest station", text: notes.join("\n") });
  } else {
    const NAMES = { pm2_5: "PM2.5", pm10: "PM10", ozone: "O₃", carbon_monoxide: "CO", nitrogen_dioxide: "NO₂", sulphur_dioxide: "SO₂" };
    const table = TABLES[scale];
    if (table) {
      // Each hour's index as "last hour" works it out, from the readings up to that hour.
      const hours = (hourly.time || []).length || Math.max(0, ...Object.keys(NAMES).map((n) => (hourly[n] || []).length));
      // Each bar is named by its hour, in the phone's clock form; without the hours' times, "Now"
      // names the last one and the others go unnamed.
      const points = [];
      const labels = [];
      for (let i = 0; i < hours; i++) {
        const upTo = {};
        for (const n of Object.keys(NAMES)) upTo[n] = (hourly[n] || []).slice(0, i + 1);
        const v = figure(upTo, true);
        if (v == null) continue;
        const t = wall((hourly.time || [])[i]);
        points.push(v);
        labels.push(t == null ? "" : fmt.clock(t));
      }
      // The bars call out their own highest, so the chart's figure is the scale's 24-hour one.
      const day = figures.find(([n]) => n === "24 hours");
      const chart = { kind: "chart", style: "bars", points, min: 0, zones, empty: "Fewer than 2 hours of readings" };
      if (day) Object.assign(chart, { value: String(day[1]), label: "Over 24 hours" });
      else chart.label = "The last 24 hours";
      if (labels.every(Boolean)) chart.labels = labels;
      else if (points.length >= 2) chart.labels = ["24 h ago", "Now"];
      cards.push(chart);
    }
    // A row per pollutant: its reading now and, on the US and Indian scales, its own index as a bar,
    // in its band's color, the highest first.
    const rows = [];
    for (const [key, label] of Object.entries(NAMES)) {
      const c = (hourly[key] || []).slice(-1)[0];
      if (c == null) continue;
      const row = { title: label, trailing: `${Math.round(c)} µg/m³` };
      const t = table && table.rows.find(([n]) => n === key);
      if (t) {
        const sub = Math.round(subIndex(c / t[2], t[3], t[4], table.tops));
        Object.assign(row, { detail: `${sub}, ${band(sub)[0].toLowerCase()}`, color: band(sub)[1], range: { low: 0, high: sub }, sub });
      }
      rows.push(row);
    }
    rows.sort((a, b) => (b.sub ?? -1) - (a.sub ?? -1));
    rows.forEach((r) => delete r.sub);
    // Where the numbers come from is the list's footer.
    if (rows.length) cards.push({ kind: "list", title: "Pollutants", items: rows, footer: notes.join("\n") });
    else cards.push({ kind: "text", text: notes.join("\n") });
  }
  const buttons = [{
    label: "City", icon: "location_on", args: "today",
    form: { title: "City", fields: [{ name: "city", kind: "text", label: "City", value: asked || undefined, hint: "Delhi", max: 80, optional: true }] },
  }];
  if (station) buttons.push({ label: "aqicn.org", url });
  return page.show({
    title: "Air quality",
    subtitle: `${where}, ${name}`,
    cards,
    buttons,
    refresh: { args: `today ${asked}`.trim() },
  });
}
if (paged && showPage()) return;

// The place and scale are the title; under it big numbers: the first figure large, in its band's
// color, with the band and what it covers under it; the other figure and PM2.5 smaller beside it.
// Then a bar of the first figure on the scale, up to the top of its second-worst band (300 US, 400
// India, 100 Europe), in its band's color, and the other readings in a table.
const tint = (i, text) => (i < figures.length ? fmt.color(band(figures[i][1])[1], text) : text);
const bar = fmt.bar(figures[0][1], { max: worst, color: band(figures[0][1])[1] });
const pm = readings.find(([n]) => n === "PM2.5");
const numbers = [
  ...figures.map(([n, v], i) => [tint(i, String(v)), i === 0 ? `${band(v)[0]} · ${n.toLowerCase()}` : n.toLowerCase()]),
  ...(pm ? [[pm[1], `${pm[0]} ${pm[2]}`]] : []),
];
const rest = readings.filter((r) => r !== pm);
const table = rest.length ? fmt.table(rest, { align: "lrl" }) : "";
show(`${where} · ${name}`, [fmt.stats(numbers), bar, table, ...notes].filter(Boolean).join("\n"), { url });

// Once, without a token: how to get the nearest station's reading instead of the model's.
if (!quiet && !paged && !token && scale === "us" && !store.get("tokenHint")) {
  store.set("tokenHint", "1");
  log(fmt.color("muted", "For the nearest station's reading: a free token from aqicn.org, then plugin secret aqi WAQI_TOKEN"),
    { url: "https://aqicn.org/data-platform/token/" });
}

// The status line, to pin, with a bar in its band's color. While the air is good, the bar fills
// toward the top of the good band (50, or 20 on the European scale); past it the air isn't safe any
// more, so the bar is full and its color (orange, then red) says how bad.
const GOOD_TOP = BANDS[scale][0][0];
const aqi = figures[0][1];
const text = `${name} ${aqi} · ${place.name}`;
if (!line && !further) status(text, { progress: Math.min(1, aqi / GOOD_TOP), color: band(aqi)[1] });

// Its widget, in the same runs: the figure on a gauge, with the band's name in its color and the
// scale as its unit. The arc runs to the top of the scale's second-worst band, as the bar in the log
// does, in the zones above. A tap opens the page of the card's city.
if (!line) {
  widget.show({
    title: place.name,
    icon: "wind",
    style: "gauge",
    value: aqi,
    max: worst,
    unit: name,
    text: String(aqi),
    label: band(aqi)[0],
    color: band(aqi)[1],
    zones,
    tap: { args: `today ${(options.city || "").trim()}`.trim(), page: "plugin", label: "Open the last 24 hours" },
  });
}
