-- tonight.lua: the night sky over your city: its stars, moon and planets where they stand, as a picture, a page and a wallpaper. No network.
-- @command
-- @desc The stars, the moon and the planets over your city, hour by hour: what to look for tonight and where, a constellation a day, and a wallpaper of the sky
-- @usage [<constellation>|<planet>|moon] | place <city> | wallpaper | hourly on|off
-- @title Tonight's sky
-- @icon planet
-- @author Kolahal
-- @version 1.1
-- @widget shader 4x2
-- @page
-- @shaders sky
-- @every 6h
-- @uses wallpaper, schedule
-- @tags sky, night, stars, constellations, planets, moon, astronomy, wallpaper
-- @requires 1.16.0
--
-- Usage:
--   tonight                    what to look for tonight, and what is up now
--   tonight place Lisbon       your city, from a list of about 200, asked for once
--   tonight place 38.7 -9.1    any other place, by its latitude and longitude
--   tonight orion              where a constellation, a planet or the moon is, and a little about it
--   tonight wallpaper          the sky as the wallpaper, with today's constellation
--   tonight hourly on          the sky as the wallpaper, drawn again each hour of the night, until hourly off
--   gui tonight                the page
--   gui tonight orion          the page, with one constellation
--
-- Its widget, once you placed it on the widgets page, is a picture of the sky at the best moment for
-- one thing to look for tonight: a meteor shower, the moon beside a planet, a planet or the
-- constellation of the day. It says when that is and where to look. A tap opens the page.
--
-- The page has the sky as a moving picture. Its sliders run through the night, from sunset to
-- sunrise, and turn you around. Under it is a little about what the picture faces, and a list of what
-- is up: the moon and the planets, then the constellations. A tap on one faces it, and draws the
-- lines of a constellation.
--
-- The wallpaper has no lines. The lock screen's has the name of a constellation under it, another
-- each day, and the picture faces it. The hourly redrawing is off until you switch it on, and it
-- only draws at night: by day the picture is the sky of the coming evening. Android can't give
-- back the wallpaper you had before.
--
-- Everything is worked out on the phone. Your city is kept in the plugin's own store and goes
-- nowhere. Times are in the phone's time zone. The stars, the planets and the moon are where they
-- really are; the faintest stars, the hills and the size of the moon are the painter's.
--
-- The pictures need Android 13. On an older phone the page and the widget have the words alone, and
-- there is no wallpaper. It uses wallpaper to set the picture, and schedule for the hourly
-- redrawing. It asks for each when you first use it.

-- What started this run: the widgets page ("widget"), a tap ("action"), its page ("page"), the hourly
-- redrawing ("schedule"), or you (nil).
local started = event and event.name

-- Where things stand ------------------------------------------------------------------------------
--
-- Places in the sky are arrows of length 1: x toward the spring point, z toward the pole, for the
-- year 2000, as star tables give them. The sun and the moon are worked out with the largest terms of
-- the series in Jean Meeus' Astronomical Algorithms, the planets from JPL's mean orbits for 1800 to
-- 2050 (E. M. Standish). Checked against another program: the sun is within 0.02°, the moon within
-- 0.1° and the planets within 0.1° of it from 2000 to 2050, and they need no internet.

local sin, cos, asin, atan, floor, sqrt = math.sin, math.cos, math.asin, math.atan, math.floor, math.sqrt
local RAD = math.pi / 180
local TILT = 23.43929 * RAD -- of the Earth's axis

local function dot(a, b) return a[1] * b[1] + a[2] * b[2] + a[3] * b[3] end
local function unit(v)
  local r = sqrt(dot(v, v))
  return { v[1] / r, v[2] / r, v[3] / r }
end
local function arrow(ra, dec) -- from degrees
  return { cos(dec * RAD) * cos(ra * RAD), cos(dec * RAD) * sin(ra * RAD), sin(dec * RAD) }
end
local function apart(a, b) return math.acos(math.max(-1, math.min(1, dot(a, b)))) / RAD end
-- From the plane of the Earth's orbit to that of its equator.
local function tilted(v)
  return { v[1], v[2] * cos(TILT) - v[3] * sin(TILT), v[2] * sin(TILT) + v[3] * cos(TILT) }
end
-- Days and centuries since noon on 1 January 2000, by the clock astronomers use: 69 seconds ahead.
local function days(t) return (t - 946728000 + 69) / 86400 end

-- The Earth's axis turns slowly: an arrow of today's as one of the year 2000.
local function since2000(v, t)
  local c = days(t) / 36525
  local a, b = 0.640616 * c * RAD, 0.556753 * c * RAD
  local x, y, z = v[1] * cos(a) + v[2] * sin(a), v[2] * cos(a) - v[1] * sin(a), v[3]
  x, z = x * cos(b) + z * sin(b), z * cos(b) - x * sin(b)
  return { x * cos(a) + y * sin(a), y * cos(a) - x * sin(a), z }
end

-- The place's own directions at a moment: up, north and east.
local function frame(at, t)
  local turn = (280.46061837 + 360.98564736629 * (t - 946728000) / 86400 + at.lon) * RAD
  local s, c = sin(at.lat * RAD), cos(at.lat * RAD)
  return {
    up = since2000({ c * cos(turn), c * sin(turn), s }, t),
    north = since2000({ -s * cos(turn), -s * sin(turn), c }, t),
    east = since2000({ -sin(turn), cos(turn), 0 }, t),
  }
end

-- How high an arrow stands over the horizon and in which direction, from north by east, in degrees.
local function stands(v, f)
  return asin(math.max(-1, math.min(1, dot(v, f.up)))) / RAD, atan(dot(v, f.east), dot(v, f.north)) / RAD % 360
end

local function sun(t)
  local c = days(t) / 36525
  local m = (357.52911 + 35999.05029 * c) * RAD
  local l = 280.46646 + 36000.76983 * c + (1.914602 - 0.004817 * c) * sin(m) + 0.019993 * sin(2 * m)
    + 0.000289 * sin(3 * m) - 0.0057 - 1.39697 * c
  return tilted({ cos(l * RAD), sin(l * RAD), 0 })
end

-- The moon's terms: how many times each of its four angles counts, then the size, for its place along
-- the sun's path (in 0.000001°), across it, and for its distance (in km).
local ALONG = { { 0, 0, 1, 0, 6288774 }, { 2, 0, -1, 0, 1274027 }, { 2, 0, 0, 0, 658314 }, { 0, 0, 2, 0, 213618 },
  { 0, 1, 0, 0, -185116 }, { 0, 0, 0, 2, -114332 }, { 2, 0, -2, 0, 58793 }, { 2, -1, -1, 0, 57066 },
  { 2, 0, 1, 0, 53322 }, { 2, -1, 0, 0, 45758 }, { 0, 1, -1, 0, -40923 }, { 1, 0, 0, 0, -34720 },
  { 0, 1, 1, 0, -30383 }, { 2, 0, 0, -2, 15327 }, { 0, 0, 1, 2, -12528 }, { 0, 0, 1, -2, 10980 },
  { 4, 0, -1, 0, 10675 }, { 0, 0, 3, 0, 10034 }, { 4, 0, -2, 0, 8548 }, { 2, 1, -1, 0, -7888 },
  { 2, 1, 0, 0, -6766 }, { 1, 0, -1, 0, -5163 }, { 1, 1, 0, 0, 4987 }, { 2, -1, 1, 0, 4036 } }
local ACROSS = { { 0, 0, 0, 1, 5128122 }, { 0, 0, 1, 1, 280602 }, { 0, 0, 1, -1, 277693 }, { 2, 0, 0, -1, 173237 },
  { 2, 0, -1, 1, 55413 }, { 2, 0, -1, -1, 46271 }, { 2, 0, 0, 1, 32573 }, { 0, 0, 2, 1, 17198 },
  { 2, 0, 1, -1, 9266 }, { 0, 0, 2, -1, 8822 }, { 2, -1, 0, -1, 8216 }, { 2, 0, -2, -1, 4324 }, { 2, 0, 1, 1, 4200 } }
local AWAY = { { 0, 0, 1, 0, -20905 }, { 2, 0, -1, 0, -3699 }, { 2, 0, 0, 0, -2956 }, { 0, 0, 2, 0, -570 },
  { 2, 0, -2, 0, 246 }, { 2, -1, 0, 0, -205 }, { 2, 0, 1, 0, -171 }, { 2, -1, -1, 0, -152 } }

-- The moon as seen from the place, which is up to 1° from where it is as seen from the Earth's middle.
local function moon(t, f)
  local c = days(t) / 36525
  local d, m = 297.8501921 + 445267.1114034 * c, 357.5291092 + 35999.0502909 * c
  local n, e = 134.9633964 + 477198.8675055 * c, 93.272095 + 483202.0175233 * c
  local function sum(terms, wave)
    local all = 0
    for _, k in ipairs(terms) do all = all + k[5] * wave((k[1] * d + k[2] * m + k[3] * n + k[4] * e) * RAD) end
    return all
  end
  local l = (218.3164477 + 481267.88123421 * c + sum(ALONG, sin) / 1e6 - 1.39697 * c) * RAD
  local b = sum(ACROSS, sin) / 1e6 * RAD
  local far = 385000.6 + sum(AWAY, cos)
  local v = tilted({ cos(b) * cos(l), cos(b) * sin(l), sin(b) })
  local seen = 6378.14 / far
  return unit({ v[1] - f.up[1] * seen, v[2] - f.up[2] * seen, v[3] - f.up[3] * seen })
end

-- The planets' orbits: size, roundness, tilt, place, nearest point and node, each with its change in a
-- century; then how bright one is at a distance of 1 and what each degree of its phase takes off.
local EARTH = { 1.00000261, 0.00000562, 0.01671123, -0.00004392, -0.00001531, -0.01294668, 100.46457166, 35999.37244981,
  102.93768193, 0.32327364, 0, 0 }
local PLANETS = {
  { "Mercury", { 0.38709927, 0.00000037, 0.20563593, 0.00001906, 7.00497902, -0.00594749, 252.2503235, 149472.67411175,
    77.45779628, 0.16047689, 48.33076593, -0.12534081 }, -0.42, 0.038, -0.000273, 0.000002 },
  { "Venus", { 0.72333566, 0.0000039, 0.00677672, -0.00004107, 3.39467605, -0.0007889, 181.9790995, 58517.81538729,
    131.60246718, 0.00268329, 76.67984255, -0.27769418 }, -4.4, 0.0009, 0.000239, -0.00000065 },
  { "Mars", { 1.52371034, 0.00001847, 0.0933941, 0.00007882, 1.84969142, -0.00813131, -4.55343205, 19140.30268499,
    -23.94362959, 0.44441088, 49.55953891, -0.29257343 }, -1.52, 0.016, 0, 0 },
  { "Jupiter", { 5.202887, -0.00011607, 0.04838624, -0.00013253, 1.30439695, -0.00183714, 34.39644051, 3034.74612775,
    14.72847983, 0.21252668, 100.47390909, 0.20469106 }, -9.4, 0.005, 0, 0 },
  { "Saturn", { 9.53667594, -0.0012506, 0.05386179, -0.00050991, 2.48599187, 0.00193609, 49.95424423, 1222.49362201,
    92.59887831, -0.41897216, 113.66242448, -0.28867794 }, -8.88, 0.044, 0, 0 },
}

-- Where a planet is, from the sun, in the Earth's distances.
local function orbit(o, c)
  local function now(i) return o[i] + o[i + 1] * c end
  local size, e, i, near, node = now(1), now(3), now(5) * RAD, now(9), now(11) * RAD
  local m = ((now(7) - near + 180) % 360 - 180) * RAD
  local w = near * RAD - node
  local x = m
  for _ = 1, 8 do x = x - (x - e * sin(x) - m) / (1 - e * cos(x)) end
  local p, q = size * (cos(x) - e), size * sqrt(1 - e * e) * sin(x)
  local a, b = p * cos(w) - q * sin(w), p * sin(w) + q * cos(w)
  return { a * cos(node) - b * sin(node) * cos(i), a * sin(node) + b * cos(node) * cos(i), b * sin(i) }
end

-- Every planet that can be seen without a telescope: its name, where it is and its magnitude (the
-- smaller, the brighter). Saturn is brighter the more its rings are open.
local function planets(t)
  local c, list = days(t) / 36525, {}
  local earth = orbit(EARTH, c)
  for i, p in ipairs(PLANETS) do
    local v = orbit(p[2], c)
    local from = { v[1] - earth[1], v[2] - earth[2], v[3] - earth[3] }
    local r, far = sqrt(dot(v, v)), sqrt(dot(from, from))
    local phase = apart(unit(v), unit(from))
    local mag = p[3] + 5 * math.log(r * far, 10) + p[4] * phase + p[5] * phase ^ 2 + p[6] * phase ^ 3
    local at = unit(tilted(from))
    if p[1] == "Saturn" then
      local open = math.abs(dot(at, arrow(40.589, 83.537)))
      mag = mag - 2.6 * open + 1.25 * open ^ 2
    end
    list[i] = { name = p[1], v = at, mag = mag }
  end
  return list
end

-- The place ---------------------------------------------------------------------------------------

-- Cities to pick from by typing their name, each with its latitude and longitude.
local CITIES = [[
Abidjan 5.3 -4;Abu Dhabi 24.5 54.4;Abuja 9.1 7.4;Accra 5.6 -0.2;Addis Ababa 9 38.7;Adelaide -34.9 138.6;
Ahmedabad 23 72.6;Algiers 36.8 3.1;Almaty 43.3 76.9;Amman 31.9 35.9;Amsterdam 52.4 4.9;Anchorage 61.2 -149.9;
Ankara 39.9 32.9;Antananarivo -18.9 47.5;Asuncion -25.3 -57.6;Athens 38 23.7;Atlanta 33.7 -84.4;Auckland -36.8 174.8;
Baghdad 33.3 44.4;Baku 40.4 49.9;Bangalore 13 77.6;Bangkok 13.8 100.5;Barcelona 41.4 2.2;Beijing 39.9 116.4;
Beirut 33.9 35.5;Belgrade 44.8 20.5;Bergen 60.4 5.3;Berlin 52.5 13.4;Bilbao 43.3 -2.9;Birmingham 52.5 -1.9;
Bogota 4.7 -74.1;Bordeaux 44.8 -0.6;Boston 42.4 -71.1;Brasilia -15.8 -47.9;Bratislava 48.1 17.1;Brisbane -27.5 153;
Brussels 50.9 4.4;Bucharest 44.4 26.1;Budapest 47.5 19;Buenos Aires -34.6 -58.4;Cairo 30 31.2;Calgary 51 -114.1;
Cape Town -33.9 18.4;Caracas 10.5 -66.9;Casablanca 33.6 -7.6;Chennai 13.1 80.3;Chicago 41.9 -87.6;
Christchurch -43.5 172.6;Cologne 50.9 7;Colombo 6.9 79.9;Copenhagen 55.7 12.6;Dakar 14.7 -17.5;Dallas 32.8 -96.8;
Damascus 33.5 36.3;Dar es Salaam -6.8 39.3;Darwin -12.5 130.8;Delhi 28.7 77.2;Denver 39.7 -105;Detroit 42.3 -83;
Dhaka 23.8 90.4;Doha 25.3 51.5;Dubai 25.2 55.3;Dublin 53.3 -6.3;Durban -29.9 31;Edinburgh 55.9 -3.2;
Frankfurt 50.1 8.7;Geneva 46.2 6.1;Glasgow 55.9 -4.3;Gothenburg 57.7 12;Guadalajara 20.7 -103.3;
Guatemala City 14.6 -90.5;Hamburg 53.6 10;Hanoi 21 105.8;Harare -17.8 31;Havana 23.1 -82.4;Helsinki 60.2 24.9;
Ho Chi Minh City 10.8 106.7;Hong Kong 22.3 114.2;Honolulu 21.3 -157.9;Houston 29.8 -95.4;Hyderabad 17.4 78.5;
Islamabad 33.7 73.1;Istanbul 41 29;Jakarta -6.2 106.8;Jerusalem 31.8 35.2;Johannesburg -26.2 28;Kabul 34.5 69.2;
Karachi 24.9 67;Kathmandu 27.7 85.3;Kinshasa -4.4 15.3;Kolkata 22.6 88.4;Krakow 50.1 19.9;Kuala Lumpur 3.1 101.7;
Kyiv 50.5 30.5;La Paz -16.5 -68.1;Lagos 6.5 3.4;Lahore 31.5 74.3;Las Vegas 36.2 -115.1;Leeds 53.8 -1.5;Lima -12 -77;
Lisbon 38.7 -9.1;Liverpool 53.4 -3;Ljubljana 46.1 14.5;London 51.5 -0.1;Los Angeles 34.1 -118.2;Luanda -8.8 13.2;
Lusaka -15.4 28.3;Luxembourg 49.6 6.1;Lyon 45.8 4.8;Madrid 40.4 -3.7;Malaga 36.7 -4.4;Manchester 53.5 -2.2;
Manila 14.6 121;Marrakesh 31.6 -8;Marseille 43.3 5.4;Medellin 6.2 -75.6;Melbourne -37.8 145;Mexico City 19.4 -99.1;
Miami 25.8 -80.2;Milan 45.5 9.2;Minneapolis 45 -93.3;Minsk 53.9 27.6;Montevideo -34.9 -56.2;Montreal 45.5 -73.6;
Moscow 55.8 37.6;Mumbai 19.1 72.9;Munich 48.1 11.6;Muscat 23.6 58.4;Nairobi -1.3 36.8;Naples 40.9 14.3;
New Orleans 30 -90.1;New York 40.7 -74;Nice 43.7 7.3;Osaka 34.7 135.5;Oslo 59.9 10.7;Ottawa 45.4 -75.7;
Panama City 9 -79.5;Paris 48.9 2.4;Perth -31.9 115.9;Philadelphia 40 -75.2;Phoenix 33.4 -112.1;Porto 41.1 -8.6;
Portland 45.5 -122.7;Prague 50.1 14.4;Pretoria -25.7 28.2;Pune 18.5 73.9;Quito -0.2 -78.5;Rabat 34 -6.8;
Reykjavik 64.1 -21.9;Riga 56.9 24.1;Rio de Janeiro -22.9 -43.2;Riyadh 24.7 46.7;Rome 41.9 12.5;Rotterdam 51.9 4.5;
Saint Petersburg 59.9 30.3;San Diego 32.7 -117.2;San Francisco 37.8 -122.4;San Jose 37.3 -121.9;Santiago -33.4 -70.7;
Sao Paulo -23.6 -46.6;Sarajevo 43.9 18.4;Seattle 47.6 -122.3;Seoul 37.6 127;Seville 37.4 -6;Shanghai 31.2 121.5;
Singapore 1.4 103.8;Sofia 42.7 23.3;Stockholm 59.3 18.1;Strasbourg 48.6 7.7;Stuttgart 48.8 9.2;Sydney -33.9 151.2;
Taipei 25 121.6;Tallinn 59.4 24.8;Tashkent 41.3 69.3;Tbilisi 41.7 44.8;Tehran 35.7 51.4;Tel Aviv 32.1 34.8;
Tirana 41.3 19.8;Tokyo 35.7 139.7;Toronto 43.7 -79.4;Toulouse 43.6 1.4;Tromso 69.6 19;Tunis 36.8 10.2;Turin 45.1 7.7;
Ulaanbaatar 47.9 106.9;Valencia 39.5 -0.4;Vancouver 49.3 -123.1;Venice 45.4 12.3;Vienna 48.2 16.4;Vilnius 54.7 25.3;
Warsaw 52.2 21;Washington 38.9 -77;Wellington -41.3 174.8;Yerevan 40.2 44.5;Zagreb 45.8 16;Zurich 47.4 8.5;
]]

-- How many letters to change, add or leave out to make b of a.
local function distance(a, b)
  local row = {}
  for i = 0, #b do row[i] = i end
  for i = 1, #a do
    local before = row[0]
    row[0] = i
    for k = 1, #b do
      local cost = before + (a:byte(i) == b:byte(k) and 0 or 1)
      before = row[k]
      row[k] = math.min(cost, row[k] + 1, row[k - 1] + 1)
    end
  end
  return row[#b]
end

-- Letters without their marks, for names typed as they are written: São Paulo, Tromsø, Zürich, Boötes.
local PLAIN = { ["á"] = "a", ["à"] = "a", ["ã"] = "a", ["â"] = "a", ["ä"] = "a", ["å"] = "a", ["é"] = "e", ["è"] = "e",
  ["ê"] = "e", ["ë"] = "e", ["í"] = "i", ["î"] = "i", ["ñ"] = "n", ["ó"] = "o", ["ô"] = "o", ["ö"] = "o", ["õ"] = "o",
  ["ø"] = "o", ["ú"] = "u", ["ü"] = "u", ["ç"] = "c", ["Å"] = "a", ["Ö"] = "o", ["Ø"] = "o", ["Ü"] = "u", ["É"] = "e", ["İ"] = "i" }
local function plain(text)
  return (text:gsub("[\xC3\xC4][\x80-\xBF]", PLAIN):lower():gsub("^%s+", ""):gsub("%s+$", ""):gsub("%s+", " "))
end

-- The name of names that word means, or nil and the nearest, if one is near.
local function pick(word, names)
  local near, least = nil, #word > 3 and 3 or 2
  for _, name in ipairs(names) do
    local d = distance(word, plain(name))
    if d == 0 then return name end
    if d < least then near, least = name, d end
  end
  return nil, near
end

-- Keeps the place that text names. Nil, or in words what is wrong with it.
local function keep(text)
  local lat, lon = text:gsub("°", " "):match("^%s*(%-?%d+%.?%d*)[%s,]+(%-?%d+%.?%d*)%s*$")
  local name
  if lat then
    lat, lon = tonumber(lat), tonumber(lon)
    if math.abs(lat) > 90 or math.abs(lon) > 180 then return "A latitude goes to 90 and a longitude to 180, either way" end
    name = string.format("%.1f, %.1f", lat, lon)
  else
    local names, places = {}, {}
    for city, a, b in CITIES:gmatch("([%a ]-) (%-?[%d.]+) (%-?[%d.]+)[;\n]") do
      names[#names + 1] = city
      places[city] = { tonumber(a), tonumber(b) }
    end
    local word = plain(text):gsub(",.*", "")
    local city, near = pick(word, names)
    if not city then
      return (near and "Not in the list. The nearest is " .. near or "Not in the list")
        .. "\nA larger city near you will do, or a latitude and longitude: 38.7 -9.1"
    end
    name, lat, lon = city, places[city][1], places[city][2]
  end
  store.set("place", name .. "|" .. lat .. "|" .. lon)
end

-- Asks for the place, on the page and on the card.
local cityForm = { title = "Your city", fields = {
  { name = "place", kind = "text", label = "City, or lat and lon", hint = "Lisbon", max = 60 },
} }
local ask = { label = "City", icon = "location_on", args = "place", form = cityForm }

-- The night ---------------------------------------------------------------------------------------

local now = os.time()

-- The sun's height at a moment, in degrees.
local function sunHigh(at, t) return (stands(sun(t), frame(at, t))) end

-- The moment between a and b, 10 minutes apart, at which the sun passes the height h.
local function crossing(at, a, b, h)
  local down = sunHigh(at, a) > h
  for _ = 1, 9 do
    local mid = (a + b) / 2
    if (sunHigh(at, mid) > h) == down then a = mid else b = mid end
  end
  return floor(b + 0.5)
end

-- The night from one noon of the sun to the next: sunset and sunrise (noon and noon where the sun
-- doesn't come up, nil where it doesn't go down), and the dark hours between them. Dark is the sun 9°
-- under the horizon, when the figures show. Where it never is, the darkest hour counts.
local function nightFrom(at, noon)
  local n = { noon = noon }
  local before
  for t = noon, noon + 86400, 600 do
    local h = sunHigh(at, t)
    if before then
      if before > -0.83 and h <= -0.83 then n.set = crossing(at, t - 600, t, -0.83) end
      if before <= -0.83 and h > -0.83 then n.rise = crossing(at, t - 600, t, -0.83) end
      if before > -9 and h <= -9 then n.dark = crossing(at, t - 600, t, -9) end
      if before <= -9 and h > -9 then n.light = crossing(at, t - 600, t, -9) end
    elseif h <= -0.83 then
      n.polar, n.set = true, noon
      if h <= -9 then n.dark = noon end
    end
    before = h
  end
  if n.set then n.rise = n.rise or noon + 86400 end
  if n.dark then n.light = n.light or noon + 86400
  else
    n.pale = true
    n.dark, n.light = noon + 41400, noon + 45000
  end
  return n
end

-- Tonight: the night that is on, or the coming one once the sun is up. The sun's noon is within a
-- quarter of an hour of the one counted here, which is enough.
local function tonight(at)
  local east = floor(at.lon * 240)
  local noon = (now + east - 43200) // 86400 * 86400 + 43200 - east
  local n = nightFrom(at, noon)
  if now > (n.rise or n.light) then n = nightFrom(at, noon + 86400) end
  -- Its number: the day of its evening since 1970, at the place.
  n.number = (n.noon + east) // 86400
  return n
end

-- What there is to see ----------------------------------------------------------------------------

-- The constellations: the middle of each, in degrees, what it is, a sentence or two about it, and its
-- traditional figure: the right ascension and declination of its stars in the order lines join them.
-- A / starts another line.
local FIGURES = {
  { "Andromeda", 14, 36.6, "A princess",
    "On a dark night the nearest large galaxy shows beside her as a faint smudge. Its light left it 2.5 million years ago.",
    "2.1 29.1,9.8 30.9,17.4 35.6,31 42.3/17.4 35.6,14.2 38.5,12.4 41.1" },
  { "Aquarius", 333.5, -4.7, "The water carrier",
    "A wide, faint figure. The small Y of four stars near its top is the jar the water runs from.",
    "311.9 -9.5,322.9 -5.6,331.4 -0.3,335.4 -1.4,337.2 0,338.9 -0.1/331.4 -0.3,334.2 -7.8,343.1 -7.6,343.7 -15.8/337.2 0,336.3 1.4" },
  { "Aquila", 294.3, 5.3, "The eagle",
    "Its bright star Altair is one of the nearest, 17 light years away. With Vega and Deneb it makes the Summer Triangle.",
    "286.4 13.9,296.6 10.6,297.7 8.9,298.8 6.4,302.8 -0.8/286.4 13.9,291.4 3.1,286.5 -4.9/291.4 3.1,297.7 8.9" },
  { "Aries", 32.7, 22.8, "The ram",
    "A short, bent line of stars between Pisces and Taurus.",
    "28.4 19.3,28.7 20.8,31.8 23.5,42.5 27.3" },
  { "Auriga", 80.9, 39.4, "The charioteer",
    "A ring of stars with bright Capella on it. Capella looks like one star and is four: two yellow giants and two small red ones.",
    "79.2 46,89.9 45,89.9 37.2,81.6 28.6,74.2 33.2,76.6 41.2,79.2 46/79.2 46,75.5 43.8,76.6 41.2" },
  { "Boötes", 219, 27.7, "The herdsman",
    "He is shaped like a kite. Follow the curve of the Big Dipper's handle and you come to Arcturus, the brightest star of the northern half of the sky.",
    "213.9 19.2,221.2 27.1,228.9 33.3,225.5 40.4,218 38.3,217.9 30.4,213.9 19.2,208.7 18.4/213.9 19.2,220.3 13.7" },
  { "Cancer", 130.4, 17.9, "The crab",
    "The faintest figure of the zodiac. In its middle is the Beehive, a cluster of stars that looks like a small cloud.",
    "131.7 28.8,130.8 21.5,131.2 18.1,134.6 11.8/131.2 18.1,124.1 9.2" },
  { "Canis Major", 104.5, -22.7, "The great dog",
    "Its star Sirius is the brightest of the night sky, and one of the nearest: 8.6 light years away.",
    "95.7 -17.9,101.3 -16.7,105.8 -23.8,107.1 -26.4,111 -29.3/107.1 -26.4,105.4 -27.9,104.7 -29/101.3 -16.7,106 -15.6,104 -17.1,101.3 -16.7" },
  { "Canis Minor", 113.3, 6.8, "The little dog",
    "Only two stars. The bright one, Procyon, makes a large triangle with Sirius and Betelgeuse.",
    "114.8 5.2,111.8 8.3" },
  { "Capricornus", 316.1, -18.9, "The sea goat",
    "A wide, faint triangle. Find it by following a line from Vega through Altair.",
    "304.5 -12.6,305.2 -14.8,311.5 -25.3,312.9 -26.9,321.7 -22.4,326.8 -16.1,325 -16.7,320.6 -16.8,316.5 -17.2,305.2 -14.8" },
  { "Carina", 132.5, -64.4, "The keel of a ship",
    "Its star Canopus is the second brightest of the night sky, after Sirius.",
    "96 -52.7,138.3 -69.7,153.4 -70,160.8 -64.4,139.3 -59.3,125.6 -59.5,96 -52.7" },
  { "Cassiopeia", 14.8, 60.4, "A queen",
    "Five stars in a W, or an M when it stands over the North Star. The Big Dipper is across the pole from it: when one is low, the other is high.",
    "2.3 59.1,10.1 56.5,14.2 60.7,21.4 60.2,28.6 63.7" },
  { "Centaurus", 200.8, -50, "The centaur",
    "Its brightest star, Alpha Centauri, is the nearest to the sun: three stars, a little over 4 light years away.",
    "219.9 -60.8,210.9 -60.4,205 -53.5,208.9 -47.3,190.4 -49,182.1 -50.7,170.2 -54.5/208.9 -47.3,207.4 -42.5,211.7 -36.4/207.4 -42.5,200.2 -36.7" },
  { "Cepheus", 332.2, 67.4, "A king",
    "It looks like a house with a pointed roof. One of its stars grows and shrinks every five days. Others like it are used to measure how far away galaxies are.",
    "319.6 62.6,322.2 70.6,354.8 77.6,342.4 66.2,332.7 58.2,319.6 62.6/322.2 70.6,342.4 66.2" },
  { "Cetus", 27.1, -5.9, "The whale",
    "Its star Mira can be seen for some weeks, then fades from sight and comes back about 11 months later.",
    "10.9 -18,4.8 -8.8,17.1 -10.2,10.9 -18/17.1 -10.2,21 -8.2,27.9 -10.3,34.8 -3,40.8 3.2,45.6 4.1,41.2 10.1/27.9 -10.3,26 -15.9,10.9 -18" },
  { "Corona Borealis", 235.2, 27.8, "The northern crown",
    "A small half ring of stars between Boötes and Hercules.",
    "233.2 31.4,231.9 29.1,233.7 26.7,235.7 26.3,237.4 26.1,239.4 26.9" },
  { "Corvus", 184.9, -21, "The crow",
    "Four stars in a lopsided square, close to bright Spica.",
    "184 -17.6,187.5 -16.5,188.6 -23.4,182.5 -22.6,184 -17.6/182.5 -22.6,182.1 -24.7" },
  { "Crux", 187.5, -59.7, "The Southern Cross",
    "The smallest constellation of all. Its long arm points toward the south pole of the sky.",
    "186.7 -63.1,187.8 -57.1/191.9 -59.7,183.8 -58.8" },
  { "Cygnus", 303.6, 39.1, "The swan",
    "It flies along the Milky Way. Its tail is Deneb, one of the most distant bright stars: well over a thousand light years away.",
    "310.4 45.3,305.6 40.2,299.1 35.1,292.7 28/318.2 30.2,311.6 34,305.6 40.2,296.2 45.1,292.4 51.7" },
  { "Delphinus", 310, 14.6, "The dolphin",
    "A small, neat diamond of stars with a tail, a little east of Altair.",
    "308.3 11.3,309.4 14.6,309.9 15.9,311.7 16.1,310.9 15.1,309.4 14.6" },
  { "Draco", 251, 65.9, "The dragon",
    "It winds between the two Dippers. One of its stars, Thuban, was the North Star when the pyramids were built.",
    "269.2 51.5,262.6 52.3,263 55.2,268.4 56.9,269.2 51.5/268.4 56.9,288.2 67.7,297.1 70.3,275.3 72.7,257.2 65.7,246 61.5,240.5 58.6,231.2 59,211.1 64.4,188.4 69.8,172.8 69.3" },
  { "Eridanus", 55.8, -20.5, "The river",
    "A long, winding line of stars from the foot of Orion far into the south, where it ends at bright Achernar.",
    "77 -5.1,69.1 -3.4,59.5 -13.5,55.8 -9.8,53.2 -9.4,44.1 -8.9,49.9 -21.8,64.5 -33.8,44.6 -40.3,24.4 -57.2" },
  { "Gemini", 105.6, 23.1, "The twins",
    "They stand side by side. Their heads are the bright stars Castor and Pollux, and Castor is really six stars.",
    "113.6 31.9,107.8 30.2,101 25.1,95.8 22.5,93.7 22.5/116.3 28,114 26.9,110 22,106 20.6,99.4 16.4/114 26.9,107.8 30.2/110 22,109.5 16.5,101.3 12.9" },
  { "Grus", 335, -44.4, "The crane",
    "It has a long neck and two bright stars: one is blue, the other red.",
    "328.5 -37.4,331.5 -39.5,337.3 -43.5,332.1 -47/337.3 -43.5,340.7 -46.9,342.1 -51.3/340.7 -46.9,332.1 -47" },
  { "Hercules", 253.9, 33.5, "A kneeling hero",
    "On one side of the square in his middle is a ball of several hundred thousand stars, a faint round spot in binoculars.",
    "247.6 21.5,250.3 31.6,250.7 38.9,258.8 36.8,255.1 30.9,250.3 31.6/255.1 30.9,258.8 24.8,258.6 14.4,247.6 21.5/250.7 38.9,248.5 42.4,244.9 46.3/258.8 36.8,264.9 46" },
  { "Hydra", 156.5, -13.8, "The water snake",
    "The largest constellation and the longest: it reaches more than a quarter of the way around the sky.",
    "129.4 5.7,131.7 6.4,133.8 6,138.6 2.3,141.9 -8.7,147.9 -14.8,152.6 -12.3,156.5 -16.8,162.4 -16.2,173.2 -31.9,178.2 -33.9,199.7 -23.2,211.6 -26.7" },
  { "Leo", 158.1, 19.4, "The lion",
    "Its head and mane look like a question mark written backward, with bright Regulus as the dot.",
    "152.1 12,151.8 16.8,155 19.8,154.2 23.4,148.2 26,146.5 23.8/155 19.8,168.5 20.5,177.3 14.6,168.5 15.4,152.1 12/168.5 20.5,168.5 15.4" },
  { "Lepus", 83.7, -18.7, "The hare",
    "It sits right under the feet of Orion, and the great dog follows it across the sky.",
    "78.2 -16.2,83.2 -17.8,82 -20.8,76.4 -22.4,78.2 -16.2/83.2 -17.8,86.8 -14.8,89.1 -14.2/82 -20.8,86.1 -22.4,87.8 -20.9" },
  { "Libra", 228, -16.4, "The scales",
    "Its two brightest stars were once the claws of the scorpion beside it.",
    "226 -25.3,222.7 -16.1,229.2 -9.4,233.9 -14.8,222.7 -16.1" },
  { "Lyra", 282.3, 35.9, "The lyre",
    "A small figure beside Vega, the fifth brightest star of the night. In about 12,000 years Vega will be near the pole, as the North Star is now.",
    "279.2 38.8,281.2 37.6,282.5 33.4,284.7 32.7,283.6 36.9,281.2 37.6" },
  { "Ophiuchus", 254.1, -1.2, "The snake bearer",
    "The sun passes through it each December, though it isn't one of the twelve signs of the zodiac.",
    "263.7 12.6,254.4 9.4,243.6 -3.7,244.6 -4.7,249.3 -10.6,257.6 -15.7,265.9 4.6,263.7 12.6" },
  { "Orion", 84, 0.3, "The hunter",
    "Three stars in a row are his belt. Red Betelgeuse is a shoulder and blue Rigel a foot. Under the belt is a cloud where new stars are born.",
    "88.8 7.4,83.8 9.9,81.3 6.3,83 -0.3,84 -1.2,85.2 -1.9,88.8 7.4/83 -0.3,78.6 -8.2,87 -9.7,85.2 -1.9" },
  { "Pegasus", 344.4, 18.5, "The winged horse",
    "Its body is a large, nearly empty square. One corner of it belongs to Andromeda.",
    "346.2 15.2,345.9 28.1,2.1 29.1,3.3 15.2,346.2 15.2,340.4 10.8,332.6 6.2,326.1 9.9/345.9 28.1,340.8 30.2" },
  { "Perseus", 52.4, 44, "A hero",
    "His star Algol grows dim for some hours every three days, as a fainter star passes in front of it.",
    "42.7 55.9,46.2 53.5,51.1 49.9,55.7 47.8,59.5 40,59.8 35.8,58.5 31.9/51.1 49.9,47 41,46.3 38.8" },
  { "Phoenix", 12.8, -46.9, "The firebird",
    "A figure of the southern sky, named by Dutch sailors at the end of the 1500s.",
    "2.4 -45.8,6.6 -42.3,16.5 -46.7,17.1 -55.2,2.4 -45.8/16.5 -46.7,22.1 -43.3" },
  { "Pisces", 6.3, 6.4, "The fishes",
    "Two fishes on a long, faint cord. Here the sun crosses the equator each March.",
    "349.3 3.3,352 6.4,355 5.6,359.8 6.9,12.2 7.6,15.7 7.9,30.5 2.8,26.3 9.2,22.9 15.3/349.3 3.3,351.7 1.2,355.5 1.8,355 5.6" },
  { "Piscis Austrinus", 341.4, -30.5, "The southern fish",
    "Its one bright star, Fomalhaut, has no other like it near, so it is easy to know.",
    "344.4 -29.6,340.2 -27.1,337.9 -32.4,343.1 -32.9,344.4 -29.6" },
  { "Puppis", 114.3, -34.2, "The stern of a ship",
    "The Milky Way runs through it. Carina, the keel, and Vela, the sails, are parts of the same ship.",
    "121.9 -24.3,117.3 -24.9,109.3 -37.1,99.5 -43.2/120.9 -40,109.3 -37.1/120.9 -40,121.9 -24.3" },
  { "Sagittarius", 279.7, -29, "The archer",
    "Its bright stars look like a teapot. The middle of our galaxy is just past the spout.",
    "271.4 -30.4,275.2 -29.8,276.1 -34.4,271.4 -30.4/275.2 -29.8,277 -25.4,281.4 -27,285.6 -29.9,276.1 -34.4/281.4 -27,283.8 -26.3,286.7 -27.7,285.6 -29.9/275.2 -29.8,281.4 -27" },
  { "Scorpius", 252.2, -33.6, "The scorpion",
    "It has a long, curled tail. Its heart is Antares, a red star so large that it would reach past the orbit of Mars.",
    "241.3 -19.8,240.1 -22.6,239.7 -26.1/240.1 -22.6,245.3 -25.6,247.3 -26.4,249 -28.2,252.5 -34.3,253 -38,253.7 -42.4,258.1 -43.2,264.3 -43,266.9 -40.1,265.6 -39,263.4 -37.1" },
  { "Taurus", 69.8, 18.5, "The bull",
    "Its face is a V of stars with orange Aldebaran as the eye. The small, tight cluster on its back is the Pleiades.",
    "81.6 28.6,67.2 19.2,65.7 17.6,65 15.6,67.2 15.9,69 16.5,84.4 21.1/65 15.6,60.2 12.5" },
  { "Triangulum Australe", 240.1, -67.3, "The southern triangle",
    "Three stars near Alpha Centauri, brighter than those of the triangle in the north.",
    "252.2 -69,238.8 -63.4,229.7 -68.7,252.2 -69" },
  { "Ursa Major", 186, 56.5, "The great bear",
    "Its seven brightest stars are the Big Dipper. The two at the end of the bowl point to the North Star.",
    "206.9 49.3,201 54.9,193.5 56,183.8 57,165.9 61.8,165.4 56.4,178.4 53.7,183.8 57" },
  { "Ursa Minor", 236.4, 80, "The little bear",
    "Also the Little Dipper. The end of its handle is the North Star, which hardly moves while the sky turns around it.",
    "38 89.3,263 86.6,251.5 82,236 77.8,222.7 74.2,230.2 71.8,244.4 75.8,236 77.8" },
  { "Vela", 140.1, -51.4, "The sails of a ship",
    "Two of its stars and two of Carina make the False Cross, which is often taken for the Southern Cross.",
    "122.4 -47.3,131.2 -54.7,140.5 -55,149.2 -54.6,161.7 -49.4,137 -43.4,122.4 -47.3" },
  { "Virgo", 193.1, -0.4, "The maiden",
    "The second largest constellation. Its one bright star is Spica, blue and about 250 light years away.",
    "177.7 1.8,185 -0.7,190.4 -1.4,193.9 3.4,195.6 11/190.4 -1.4,197.5 -5.5,201.3 -11.2/193.9 3.4,203.7 -0.6" },
}

-- The meteor showers worth staying up for: the evening of the most, how many an hour under a dark sky,
-- and where in the sky they seem to come from.
local SHOWERS = {
  { "Quadrantid meteors", 1, 3, 80, 230, 49 }, { "Lyrid meteors", 4, 21, 18, 271, 34 }, { "Eta Aquariid meteors", 5, 5, 40, 338, -1 },
  { "Perseid meteors", 8, 12, 100, 48, 58 }, { "Orionid meteors", 10, 21, 20, 95, 16 },
  { "Geminid meteors", 12, 13, 120, 112, 33 },
}

-- A sentence or two about each planet, and its warmth in the picture.
local ABOUT = {
  Mercury = { 0.2, "It never strays far from the sun, so it only shows low in the sky, soon after sunset or shortly before sunrise." },
  Venus = { 0, "The brightest of the planets. It shows in the evening or in the morning, never in the middle of the night." },
  Mars = { 1, "Its orange color is rust. It is at its brightest every 26 months, when the Earth passes close to it." },
  Jupiter = { 0.25, "The largest planet. In binoculars its four large moons are small dots in a line on either side of it." },
  Saturn = { 0.4, "It shines with a calm, pale yellow light. A small telescope shows its rings." },
}

local SIDES = { [0] = "north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest" }

-- Where to look, in words: "low in the west".
local function where(high, side)
  if high < 0 then return "below the horizon" end
  if high > 75 then return "nearly overhead" end
  return (high < 20 and "low" or high < 50 and "halfway up" or "high") .. " in the " .. SIDES[floor(side / 45 + 0.5) % 8]
end
local function capital(s) return (s:gsub("^%l", string.upper)) end

-- The moon's phase in words, and how much of it is lit, from 0 to 1. It grows while it is east of the
-- sun along the sun's path.
local function phase(t, v)
  local s = sun(t)
  local lit = (1 - dot(s, v)) / 2
  local grows = dot({ s[2] * v[3] - s[3] * v[2], s[3] * v[1] - s[1] * v[3], s[1] * v[2] - s[2] * v[1] }, tilted({ 0, 0, 1 })) > 0
  if lit > 0.985 then return "Full moon", lit end
  if lit < 0.015 then return "New moon", lit end
  if math.abs(lit - 0.5) < 0.04 then return grows and "First quarter" or "Last quarter", lit end
  return (grows and "Waxing " or "Waning ") .. (lit < 0.5 and "crescent" or "gibbous"), lit
end

-- Everything that can be looked for: its name, its kind, and at(t, f), its arrow at a moment.
local function things(n)
  local list = {}
  list[1] = { name = "Moon", kind = "moon", at = moon }
  -- A planet moves so little in a night that one place does.
  for _, p in ipairs(planets((n.dark + n.light) / 2)) do
    list[#list + 1] = { name = p.name, kind = "planet", mag = p.mag, v = p.v, at = function() return p.v end, about = ABOUT[p.name][2] }
  end
  for i, x in ipairs(FIGURES) do
    local v = arrow(x[2], x[3])
    list[#list + 1] = { name = x[1], kind = "figure", number = i, v = v, at = function() return v end, what = x[4], about = x[5], figure = x[6] }
  end
  return list
end

-- The dark hours in steps of a quarter of an hour, each with the place's directions then.
local function steps(at, n)
  local list = {}
  for t = math.ceil(n.dark / 900) * 900, n.light, 900 do list[#list + 1] = { t = t, f = frame(at, t) } end
  return list
end

-- The best moment for a thing: when it is highest in the dark, before midnight if it gets high enough
-- by then. Then how high it is and in which direction.
local function best(x, dark)
  local late, early
  for i, s in ipairs(dark) do
    local high, side = stands(x.at(s.t, s.f), s.f)
    if not late or high > late.high then late = { t = s.t, high = high, side = side } end
    if i <= (#dark + 1) // 2 then early = late end
  end
  return early.high > 28 and early or late
end

-- One thing to look for tonight, with its best moment: a shower at its height, the moon or another
-- planet close to a planet, the full moon, then by turns a planet that is well up and the constellation of the day.
local function highlight(at, n, list, dark, daily)
  local day = os.date("*t", n.dark)
  for _, s in ipairs(SHOWERS) do
    if day.month == s[2] and math.abs(day.day - s[3]) <= (s[4] >= 80 and 1 or 0) then
      local v = arrow(s[5], s[6])
      local b
      for _, k in ipairs(dark) do
        local high, side = stands(v, k.f)
        if not b or high > b.high then b = { t = k.t, high = high, side = side } end
      end
      if b.high > 20 then
        local _, lit = phase(b.t, moon(b.t, frame(at, b.t)))
        return { title = s[1], best = b, shower = true,
          about = "Up to " .. s[4] .. " an hour, all over the sky, where it is very dark. Over a city there are fewer."
            .. (lit > 0.6 and " The bright moon hides the faint ones this time." or "")
            .. " They seem to come from the " .. SIDES[floor(b.side / 45 + 0.5) % 8] .. "." }
      end
    end
  end
  local seen = {}
  for _, x in ipairs(list) do
    if x.kind == "planet" then
      x.best = best(x, dark)
      -- One that is best in the small hours counts only if it is as bright as Venus.
      if x.best.high > 10 and x.mag < 2 and (x.best.t < (n.dark + n.light) / 2 + 3600 or x.mag < -3) then seen[#seen + 1] = x end
    end
  end
  for i, x in ipairs(seen) do
    local f = frame(at, x.best.t)
    if apart(list[1].at(x.best.t, f), x.v) < 7 then
      return { title = "The moon near " .. x.name, best = x.best, thing = x, about = x.about }
    end
    for k = i + 1, #seen do
      if apart(seen[k].v, x.v) < 4 then
        return { title = x.name .. " near " .. seen[k].name, best = x.best, thing = x, about = x.about .. " " .. seen[k].about }
      end
    end
  end
  local top = best(list[1], dark)
  local _, lit = phase(top.t, moon(top.t, frame(at, top.t)))
  if lit > 0.985 and top.high > 15 then return { title = "The full moon", best = top, thing = list[1], about = "" } end
  table.sort(seen, function(a, b) return a.mag < b.mag end)
  local x = daily
  if n.number % 2 == 0 and #seen > 0 then x = seen[n.number // 2 % #seen + 1] end
  return { title = x.name, best = x.best or best(x, dark), thing = x, about = (x.what and x.what .. ". " or "") .. x.about }
end

-- The constellation of the day: by turns, one of those that are up as it gets dark and get high before
-- midnight, in a mixed order.
local function ofTheDay(n, list, dark)
  local up, first = {}, dark[math.min(3, #dark)]
  for _, x in ipairs(list) do
    if x.kind == "figure" then
      x.best = best(x, dark)
      if x.best.high > 28 and x.best.t <= dark[(#dark + 1) // 2].t and stands(x.v, first.f) > 12 then up[#up + 1] = x end
    end
  end
  table.sort(up, function(a, b) return a.number * 19 % 47 < b.number * 19 % 47 end)
  return up[n.number % #up + 1]
end

-- The picture -------------------------------------------------------------------------------------

-- The sky at the moment t, facing the direction side, high enough for what stands at high. As a shader
-- card and shader.picture both take it. from is the moment the data is for: the slider counts from it.
-- figure is the constellation that stands out, if one does.
local function scene(at, from, t, side, high, figure)
  local f, s, c = frame(at, from), sin(at.lat * RAD), cos(at.lat * RAD)
  local place, bright = {}, {}
  for i = 1, 3 do
    place[i] = c * f.up[i] - s * f.north[i]
    place[3 + i] = f.east[i]
  end
  place[7] = at.lat * RAD
  for i, x in ipairs(sun(from)) do place[7 + i] = x end
  -- The figure's stars as arrows, the first of each line twice as long.
  local stars = {}
  for run in (figure or ""):gmatch("[^/]+") do
    local long = 2
    for ra, dec in run:gmatch("([%d.]+) (%-?[%d.]+)") do
      for _, x in ipairs(arrow(tonumber(ra), tonumber(dec))) do stars[#stars + 1] = x * long end
      long = 1
    end
  end
  -- The moon at three moments of the night, as an arrow with its change and how that changes.
  local m0, m1, m2 = moon(from, f), moon(from + 18000, frame(at, from + 18000)), moon(from + 36000, frame(at, from + 36000))
  local way = {}
  for i = 1, 3 do
    local bend = (m2[i] - 2 * m1[i] + m0[i]) / 50
    way[i], way[3 + i], way[6 + i] = m0[i], (m1[i] - m0[i]) / 5 - 5 * bend, bend
  end
  for _, p in ipairs(planets(t)) do
    for i = 1, 3 do bright[#bright + 1] = p.v[i] end
    bright[#bright + 1] = math.max(0.02, math.min(1.1, (4.9 - p.mag) / 6))
    bright[#bright + 1] = ABOUT[p.name][1]
  end
  return {
    shader = "sky",
    params = { hours = (t - from) / 3600, facing = floor(side / 5 + 0.5) * 5 % 360, top = floor(math.max(60, math.min(120, high + 27)) + 0.5) },
    data = { place = place, moon = way, planets = bright, figure = stars },
  }
end

-- Whether this phone can draw the pictures. Before Android 13 shader.picture gives nil. On a newer
-- phone, asking for a shader that isn't there is an error, and nothing is drawn.
local function draws()
  local ok, picture = pcall(shader.picture, { shader = "none" })
  return not ok or picture ~= nil
end

-- From here on it runs ----------------------------------------------------------------------------

-- The words it was started with. A time ("at evening") comes last, from the page's own views.
local line = plain(argline or "")
local moment
line = line:gsub("%s*%f[%a]at (%a+)$", function(w)
  if not ({ now = 1, best = 1, evening = 1, midnight = 1, morning = 1 })[w] then return end
  moment = w
  return ""
end)
local act, rest = line:match("^(%S*)%s*(.*)$")

-- A place to keep: typed, or from the form.
if act == "place" then
  local text = event and event.values and event.values.place or (argline or ""):gsub("^%s*%S+%s*", "")
  if text == "" then return log(fmt.color("muted", "Usage: tonight place <city>")) end
  local wrong = keep(text)
  if wrong then
    if event and event.values then return form.error(wrong, "place") end
    return log(fmt.color("bad", "No such place: " .. text), wrong)
  end
  line = ""
end

local name, lat, lon = (store.get("place") or ""):match("^(.-)|(.-)|(.-)$")
if not name then
  widget.show{ kind = "text", title = "Tonight's sky", icon = "planet", text = "Pick your city to see its sky",
    tap = { args = "place", label = "Pick your city", form = cityForm }, staleAfter = 604800 }
  if started == "widget" or started == "refresh" or started == "schedule" or started == "every" then return end
  if page.show{
    title = "Tonight's sky",
    cards = { { kind = "list", items = {}, empty = "No city yet. Tap City to pick yours", emptyDetail = "It is kept on this phone" } },
    buttons = { ask },
  } then return end
  return log("Tonight's sky needs your city", fmt.color("muted", "tonight place Lisbon, or tonight place 38.7 -9.1"))
end

local at = { name = name, lat = tonumber(lat), lon = tonumber(lon) }
local n = tonight(at)
local dark = steps(at, n)
local list = things(n)
local daily = ofTheDay(n, list, dark)
local main = highlight(at, n, list, dark, daily)
-- Without one of its switches it can't follow the sky, and says it is off.
local hourly = store.get("hourly") ~= nil and allowed("schedule") and allowed("wallpaper")
local isNight = n.set ~= nil and now >= n.dark and now <= n.light

-- Sets the sky as the wallpaper, facing the constellation of the day: with its name under it on the
-- lock screen, and without words on the home screen. False where the phone can't draw it. When its
-- switch is off, wallpaper.set ends the run with Kolahal's own words, which say what to do.
local function setWallpaper()
  -- By day, the coming evening.
  local t = isNight and now or math.min(n.dark + 1800, n.light)
  local f = frame(at, t)
  local high, side = stands(daily.v, f)
  local p = scene(at, t, t, side, high, daily.figure)
  p.params.wall = 1
  local home = shader.picture(p)
  if not home then
    log("The wallpaper needs Android 13")
    return false
  end
  p.label, p.caption = daily.name, daily.what
  p.lines = { capital(where(high, side)) .. " at " .. fmt.clock(t) }
  local lock = shader.picture(p)
  if not lock then return false end
  wallpaper.set(lock.file, { home = home.file })
  return true
end

-- Plans the next redrawing: at the next full hour of this night, or when it is dark again. At least
-- 20 minutes from now, as a plugin can change the wallpaper by itself once in 15 minutes.
local function plan()
  local t = (now // 3600 + 1) * 3600
  if t < now + 1200 then t = t + 3600 end
  if now < n.dark then t = math.max(n.dark + 60, now + 1200)
  elseif t > n.light then t = math.max(n.light + 60, now + 1200) end
  schedule.at(t, { id = "hourly" })
end

-- When the hourly redrawing is on, the next one is planned first, so one that fails doesn't end it.
if started == "schedule" then
  if hourly then
    plan()
    setWallpaper()
  end
  return
end
-- A restored backup, or this plugin switched off and on, has the choice but no planned run. The timer is there for that.
if hourly and #schedule.list() == 0 then plan() end

-- Its widget: the sky at the best moment for what to look for tonight, and when that is.
local b = main.best
local open = { args = "", page = "plugin", label = "Open the sky" }
local late = now > b.t + 1800 and now < n.light
do
  local p = scene(at, b.t, b.t, b.side, b.high, main.thing and main.thing.figure)
  p.kind, p.title, p.icon, p.label = "shader", "Tonight's sky", "planet", main.title
  p.caption = "Best at " .. fmt.clock(b.t) .. ", " .. where(b.high, b.side)
  if late then p.caption = "It was at its best at " .. fmt.clock(b.t) end
  p.alt = "The sky over " .. at.name .. " at " .. fmt.clock(b.t) .. ", facing " .. SIDES[floor(b.side / 45 + 0.5) % 8]
  p.tap, p.staleAfter = open, 3600
  widget.show(p)
end
if started == "widget" or started == "refresh" or started == "every" then return end
-- The city, picked on the card.
if act == "place" and event and event.widget then return end

-- wallpaper, and hourly on or off.
if act == "wallpaper" then
  if setWallpaper() then log("The sky over " .. at.name .. " is the wallpaper now", "The lock screen names " .. daily.name) end
  return
end
local said
if act == "hourly" then
  if rest ~= "on" and rest ~= "off" then
    return log(fmt.color("muted", "Usage: tonight hourly on|off"), "The hourly wallpaper is " .. (hourly and "on" or "off"))
  end
  schedule.cancel("hourly")
  if rest == "on" then
    if not setWallpaper() then return end
    plan()
    store.set("hourly", "on")
    said = "The wallpaper follows the sky now, each hour of the night"
  else
    store.set("hourly", nil)
    said = "The wallpaper no longer follows the sky"
  end
  hourly, line = rest == "on", ""
end

-- The thing that was asked for, or what to look for tonight.
local subject = main
if line ~= "" then
  local names = {}
  for i, x in ipairs(list) do names[i] = x.name end
  local found, near = pick(line, names)
  if not found then return log("Nothing here is called " .. line, near and "The nearest is " .. near or "tonight lists what is up") end
  for _, x in ipairs(list) do
    if x.name == found then
      subject = { title = x.kind == "moon" and "The moon" or x.name, best = x.best or best(x, dark), thing = x, args = found:lower() .. " ",
        about = (x.what and x.what .. ". " or "") .. (x.about or "") }
    end
  end
end

-- The moment that shows: the one asked for, or now in the dark, or the best one for the subject.
local WHEN = { evening = math.min(n.dark + 1800, n.light), midnight = (n.dark + n.light) // 2, morning = math.max(n.light - 1800, n.dark) }
if moment == "now" and not isNight or moment == "best" and isNight then moment = nil end
local t = WHEN[moment] or isNight and now or subject.best.t
local view = moment or isNight and "now" or "best"
local f = frame(at, t)
-- What to look for may not be up at that moment. Then the page faces something that is, and says when
-- to look for the other.
local later
if subject == main then
  local function up(x) return (stands(x.at(t, f), f)) > 12 end
  if (main.thing and not up(main.thing)) or (main.shower and math.abs(t - main.best.t) > 5400) then
    later = main
    local other = up(daily) and daily
    for i = 1, #list do other = other or up(list[i]) and list[i] end
    subject = { title = other.name, best = other.best or best(other, dark), thing = other,
      about = (other.what and other.what .. ". " or "") .. (other.about or "") }
  end
end

-- A thing's place at the moment, and the times it comes up or goes down in the rest of the night.
local function row(x)
  local high, side = stands(x.at(t, f), f)
  local r = { name = x.name, high = high, side = side, x = x }
  for _, s in ipairs(dark) do
    if s.t > t and x.kind ~= "figure" then
      local up = stands(x.at(s.t, s.f), s.f) > 0
      if up ~= (high > 0) then
        r.turns = (up and "from " or "until ") .. fmt.clock(s.t)
        break
      end
    end
  end
  return r
end

local high, side = subject.best.high, subject.best.side
if subject.thing then high, side = stands(subject.thing.at(t, f), f) end
if subject.thing and subject.thing.kind == "moon" then
  local what, lit = phase(t, subject.thing.at(t, f))
  subject.about = what .. ", " .. floor(lit * 100 + 0.5) .. "% lit."
end
local place = capital(where(high, side))
local time = "best at " .. fmt.clock(subject.best.t) .. ", " .. where(subject.best.high, subject.best.side)
if subject.best.high < 5 then time = "It doesn't get over the horizon in the dark tonight" else time = "Tonight it is " .. time end

-- What is up: the moon and the planets, then the constellations from the highest down.
local lights, figures = {}, {}
for _, x in ipairs(list) do
  local r = row(x)
  local tap = { args = x.name:lower() .. (moment and " at " .. moment or ""), label = "Show " .. x.name }
  if x.kind == "figure" then
    if r.high > 15 then figures[#figures + 1] = { title = x.name, detail = capital(where(r.high, r.side)), tap = tap, high = r.high, row = r } end
  elseif r.high > 0 or r.turns then
    local detail = r.high > 0 and capital(where(r.high, r.side)) or "Not up yet"
    if x.kind == "moon" then detail = detail .. ", " .. phase(t, x.at(t, f)):lower() end
    lights[#lights + 1] = { title = x.name, detail = detail, trailing = r.turns, icon = x.kind == "moon" and "moon" or "planet", tap = tap }
  end
end
table.sort(figures, function(p, q) return p.high > q.high end)
for _, r in ipairs(figures) do r.high, r.row = nil, nil end
local clock = fmt.clock(t)

local can = draws()
local cards = {}
do
  local from = n.set or t
  local p = scene(at, from, t, side, math.max(high, 25), subject.thing and subject.thing.figure)
  p.kind, p.size, p.label = "shader", "4x4", subject.title
  p.caption = place .. " at " .. clock
  p.alt = "The sky over " .. at.name .. " at " .. clock .. ", facing " .. SIDES[floor(side / 45 + 0.5) % 8]
  p.params.lines = 1
  p.sliders = { { param = "facing", label = "Direction, 180° is south", min = 0, max = 360, step = 5, unit = "°" } }
  -- The hours run from sunset to sunrise. Without a sunset there is only the one moment.
  if n.set then
    local long = math.ceil((n.rise - n.set) / 900) / 4
    p.params.hours = math.max(0, math.min(long, floor(p.params.hours * 4 + 0.5) / 4))
    table.insert(p.sliders, 1, { param = "hours", label = n.polar and "After noon" or "After sunset, " .. fmt.clock(n.set), min = 0, max = long, step = 0.25, unit = "h" })
  end
  cards[1] = p
end
cards[2] = { kind = "text", title = subject.title, text = subject.about .. "\n" .. time .. "." }
if later then
  cards[3] = { kind = "text", title = "Another time tonight", text = later.title .. ": best at " .. fmt.clock(later.best.t) .. ", "
    .. where(later.best.high, later.best.side) .. "." .. (later.shower and "\n" .. later.about or "") }
end
cards[#cards + 1] = { kind = "list", title = "Moon and planets, " .. clock, items = lights, empty = "None is up for the rest of this night" }
cards[#cards + 1] = { kind = "list", title = "Constellations, " .. clock, items = figures, empty = "None is well up" }
if can then
  cards[#cards + 1] = { kind = "toggles", items = { { label = "Redraw wallpaper hourly", icon = "wallpaper", on = hourly,
    tap = { args = "hourly " .. (hourly and "off" or "on") } } } }
end

local views
if n.set and not n.pale then
  views = {}
  local all = isNight and { "now", "evening", "midnight", "morning" } or { "best", "evening", "midnight", "morning" }
  for i, w in ipairs(all) do
    views[i] = { label = capital(w), args = (subject.args or "") .. "at " .. w, on = w == view }
  end
end
local shown = page.show{
  title = "Tonight's sky",
  subtitle = at.name .. (n.pale and ", it doesn't get dark" or ", dark from " .. fmt.clock(n.dark)),
  cards = cards,
  views = views,
  buttons = can and { { label = "Set as wallpaper", icon = "wallpaper", args = "wallpaper" }, ask } or { ask },
  refresh = { args = (subject.args or "") .. (moment and "at " .. moment or "") },
  staleAfter = 1800,
}
if shown then return end

-- Typed, or a tap with its page switched off: in the log.
if said then return log(said, not hourly and "" or "The lock screen names " .. daily.name) end
if line ~= "" then return log(subject.title .. ", " .. place:lower() .. " at " .. clock, subject.about .. "\n" .. time) end
local rows = {}
for _, r in ipairs(lights) do rows[#rows + 1] = { r.title, r.detail, r.trailing or "" } end
for i = 1, math.min(6, #figures) do rows[#rows + 1] = { figures[i].title, figures[i].detail, "" } end
log("Tonight's sky over " .. at.name, "Look for " .. main.title .. ": " .. where(b.high, b.side) .. ", best at " .. fmt.clock(b.t)
  .. "\n" .. fmt.table(rows), { actions = { { label = "Set as wallpaper", args = "wallpaper" } } })
