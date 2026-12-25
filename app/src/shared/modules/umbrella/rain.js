// Reads Open-Meteo's hourly forecast and works out when it rains.

const HOURS = 24;
// How long the last forecast may stand in when there is no internet.
const OLD = 6 * 3600;

async function fetchHours(place) {
  // An hour's rain has the time at which the hour ends, so 24 hours need one time more. Two spare, for a forecast kept
  // while the clock goes on, and the rest for a day without internet.
  const url = "https://api.open-meteo.com/v1/forecast" +
    `?latitude=${place.lat}&longitude=${place.lon}` +
    "&hourly=precipitation_probability,precipitation,snowfall" +
    `&timezone=auto&timeformat=unixtime&forecast_hours=${HOURS + 8}`;
  const r = await http.cached(url, 900);
  if (!r.ok) throw new Error(`Open-Meteo answered HTTP ${r.status}`);
  let data;
  try {
    data = JSON.parse(r.body);
  } catch (e) {
    throw new Error("Open-Meteo sent something unexpected");
  }
  const h = data.hourly;
  if (!h || !Array.isArray(h.time) || !Array.isArray(h.precipitation)) throw new Error("Open-Meteo sent no hours");
  return {
    offset: Number(data.utc_offset_seconds) || 0,
    // from: when the hour begins.
    hours: h.time.map((t, i) => ({
      from: t - 3600,
      mm: Number(h.precipitation[i]) || 0,
      snow: Number(h.snowfall && h.snowfall[i]) || 0,
      chance: h.precipitation_probability && h.precipitation_probability[i] != null ? Math.round(h.precipitation_probability[i]) : null,
    })),
  };
}

// The next 24 hours of a place, and its spells of rain or snow. [chance]: from which chance an hour counts. [keep]: keeps
// the forecast for when there is no internet, and takes the kept one then.
async function forecast(place, { now, chance, keep }) {
  let got, at = now, old = false;
  try {
    got = await fetchHours(place);
    if (keep) store.set("last", JSON.stringify({ at, ...got }));
  } catch (e) {
    let last = null;
    try {
      last = keep ? JSON.parse(store.get("last") || "null") : null;
    } catch (e2) {
      // Not readable: as if there was none.
    }
    if (!last || now - last.at > OLD || last.at > now) throw e;
    got = last;
    at = last.at;
    old = true;
  }

  const hours = got.hours.filter((h) => h.from + 3600 > now).slice(0, HOURS).map((h) => {
    // Some models give no chance: then an hour with rain is as good as sure.
    const c = h.chance != null ? h.chance : h.mm >= 0.2 ? 100 : 0;
    return { ...h, chance: c, wet: c >= chance };
  });
  if (hours.length === 0) throw new Error("Open-Meteo sent no hours");

  const spells = [];
  let open = null;
  for (const h of hours) {
    if (!h.wet) {
      open = null;
      continue;
    }
    if (!open) spells.push((open = { from: h.from, to: h.from, mm: 0, snowy: 0, count: 0, chance: 0 }));
    open.to = h.from + 3600;
    open.mm += h.mm;
    open.count += 1;
    open.snowy += h.snow > 0 ? 1 : 0;
    open.chance = Math.max(open.chance, h.chance);
  }
  for (const s of spells) s.snow = s.snowy * 2 > s.count;

  // fmt.clock goes by the phone's clock. For a place with another one the times are moved by the difference.
  const shift = got.offset + new Date(now * 1000).getTimezoneOffset() * 60;
  const clock = (t) => fmt.clock(t + shift);
  const end = hours[hours.length - 1].from + 3600;
  const span = (s) => (s.from <= now ? "Now" : clock(s.from)) + (s.to >= end ? " on" : ` to ${clock(s.to)}`);
  return { at, old, hours, spells, shift, offset: got.offset, clock, span, end };
}

// What to say: { title, short, detail, now, snow } for the first spell, or for a dry day.
function describe(sky, now) {
  const s = sky.spells[0];
  if (!s) {
    const most = Math.max(...sky.hours.map((h) => h.chance));
    return { title: `No rain in the next ${sky.hours.length} hours`, short: "No rain", detail: most > 0 ? `In the next ${sky.hours.length} hours. The chance is at most ${most}%` : `In the next ${sky.hours.length} hours`, now: false, snow: false };
  }
  const what = s.snow ? "Snow" : "Rain";
  const raining = s.from <= now;
  const last = s.to >= sky.end;
  // The day is said for what comes after midnight.
  const day = (t) => Math.floor((t + sky.offset) / 86400);
  const tomorrow = !raining && day(s.from) > day(now) ? "tomorrow " : "";
  const amount = s.mm >= 0.05 ? `, ${s.mm >= 9.95 ? Math.round(s.mm) : s.mm.toFixed(1)} mm` : "";
  const more = sky.spells[1];
  return {
    title: raining
      ? last ? `${what} all day` : `${what} until ${sky.clock(s.to)}`
      : `${what} ${last ? "from " + tomorrow + sky.clock(s.from) : `${tomorrow}${tomorrow ? "" : "from "}${sky.clock(s.from)} to ${sky.clock(s.to)}`}`,
    short: raining ? (last ? "Now" : `Until ${sky.clock(s.to)}`) : `${tomorrow ? "Tomorrow " : "From "}${sky.clock(s.from)}`,
    detail: `${what}, chance up to ${s.chance}%${amount}${more ? `, and again from ${sky.clock(more.from)}` : ""}`,
    now: raining,
    snow: s.snow,
  };
}

module.exports = { forecast, describe };
