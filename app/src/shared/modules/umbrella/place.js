// Finds a city by its name, with Open-Meteo's geocoding.

// What tells one place from another of its name: its region and its country.
function matches(place, rest) {
  const names = [place.admin1, place.admin2, place.country, place.country_code].filter(Boolean).map((s) => s.toLowerCase());
  return rest.every((r) => names.some((n) => n === r || (r.length > 2 && n.startsWith(r))));
}

// "Springfield, Illinois" to { asked, name, region, country, lat, lon }, or null when there is none.
async function findPlace(asked) {
  const [name, ...rest] = asked.split(",").map((s) => s.trim()).filter(Boolean);
  if (!name) return null;
  const url = `https://geocoding-api.open-meteo.com/v1/search?count=${rest.length ? 50 : 1}&language=en&format=json&name=${encodeURIComponent(name)}`;
  // Where a city is doesn't change.
  const r = await http.cached(url, 30 * 86400);
  if (!r.ok) throw new Error(`Open-Meteo answered HTTP ${r.status}`);
  let data;
  try {
    data = JSON.parse(r.body);
  } catch (e) {
    throw new Error("Open-Meteo sent something unexpected");
  }
  const found = (data.results || []).find((p) => matches(p, rest.map((s) => s.toLowerCase())));
  if (!found || !Number.isFinite(found.latitude) || !Number.isFinite(found.longitude)) return null;
  return { asked, name: found.name, region: found.admin1 || "", country: found.country_code || "", lat: found.latitude, lon: found.longitude };
}

// "Lyon, FR", and with the region for a name that was asked for with more than itself.
function placeName(place) {
  return [place.name, place.asked.includes(",") ? place.region : "", place.country].filter(Boolean).join(", ");
}

module.exports = { findPlace, placeName };
