// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.ui.reference.ReferenceExamples.Widget
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap

/** The guide's widget examples ([ReferenceExamples.widgets]). */
internal object ReferenceExamplesWidgets {
    val widgets: List<Widget> = listOf(
        Widget(
            "steps", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              value = "6,240",
              label = "Steps today",
              more = {
                {
                  value = "4.1 km",
                  label = "walked",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              value: "6,240",
              label: "Steps today",
              more: [
                {
                  value: "4.1 km",
                  label: "walked",
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(),
                value = "6,240",
                label = "Steps today",
                more = listOf(WidgetSpec.Small("4.1 km", "walked"))
            )
        },
        Widget(
            "text", WidgetKind.TEXT, WidgetSize.S2X2, "Text",
            lua = """
            widget.show{
              kind = "text",
              title = "Word of the day",
              text = "serendipity\nFinding something good without looking for it.",
              caption = "From Wiktionary",
            }
            """,
            js = """
            widget.show({
              kind: "text",
              title: "Word of the day",
              text: "serendipity\nFinding something good without looking for it.",
              caption: "From Wiktionary",
            });
            """,
        ) { _, _ ->
            WidgetSpec.Text(
                WidgetBase(title = "Word of the day"),
                "serendipity\nFinding something good without looking for it.",
                "From Wiktionary"
            )
        },
        Widget(
            "list", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            -- @uses internet
            widget.show{
              kind = "list",
              title = "Reading list",
              items = {
                {
                  title = "How tides work",
                  detail = "Sea Notes",
                  trailing = "6 min",
                  tap = {
                    url = "https://example.com/tides",
                  },
                },
                {
                  title = "A better bread crust",
                  detail = "Home Baking",
                  trailing = "4 min",
                  tap = {
                    url = "https://example.com/bread",
                  },
                },
                {
                  title = "The night sky this month",
                  detail = "Sky Watch",
                  trailing = "9 min",
                  tap = {
                    url = "https://example.com/sky",
                  },
                },
                {
                  title = "Planning a small garden",
                  detail = "Green Corner",
                  trailing = "12 min",
                  tap = {
                    url = "https://example.com/garden",
                  },
                },
              },
              empty = "Nothing to read",
            }
            """,
            js = """
            // @uses internet
            widget.show({
              kind: "list",
              title: "Reading list",
              items: [
                {
                  title: "How tides work",
                  detail: "Sea Notes",
                  trailing: "6 min",
                  tap: {
                    url: "https://example.com/tides",
                  },
                },
                {
                  title: "A better bread crust",
                  detail: "Home Baking",
                  trailing: "4 min",
                  tap: {
                    url: "https://example.com/bread",
                  },
                },
                {
                  title: "The night sky this month",
                  detail: "Sky Watch",
                  trailing: "9 min",
                  tap: {
                    url: "https://example.com/sky",
                  },
                },
                {
                  title: "Planning a small garden",
                  detail: "Green Corner",
                  trailing: "12 min",
                  tap: {
                    url: "https://example.com/garden",
                  },
                },
              ],
              empty: "Nothing to read",
            });
            """,
        ) { _, _ ->
            fun row(title: String, detail: String, trailing: String, page: String) = WidgetSpec.Row(
                title,
                detail = detail,
                trailing = trailing,
                tap = WidgetTap(url = "https://example.com/$page")
            )
            WidgetSpec.Rows(
                WidgetBase(title = "Reading list"),
                listOf(
                    row("How tides work", "Sea Notes", "6 min", "tides"),
                    row("A better bread crust", "Home Baking", "4 min", "bread"),
                    row("The night sky this month", "Sky Watch", "9 min", "sky"),
                    row("Planning a small garden", "Green Corner", "12 min", "garden"),
                ),
                empty = "Nothing to read",
            )
        },
        Widget(
            "progress", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Tokyo air",
              value = 168,
              max = 300,
              text = "168",
              label = "Unhealthy",
              color = "warn",
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Tokyo air",
              value: 168,
              max: 300,
              text: "168",
              label: "Unhealthy",
              color: "warn",
            });
            """,
        ) { _, _ ->
            WidgetSpec.Progress(
                WidgetBase(title = "Tokyo air", color = ColorRole.WARN),
                value = 168f,
                max = 300f,
                text = "168",
                label = "Unhealthy"
            )
        },
        Widget(
            "chart", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            widget.show{
              kind = "chart",
              title = "Unlocks",
              points = { 12, 30, 0, 45, 7, 1, 8 },
              style = "bars",
              value = 8,
              label = "Unlocks today",
              labels = { "Sun", "Today" },
            }
            """,
            js = """
            widget.show({
              kind: "chart",
              title: "Unlocks",
              points: [12, 30, 0, 45, 7, 1, 8],
              style: "bars",
              value: 8,
              label: "Unlocks today",
              labels: ["Sun", "Today"],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Unlocks"),
                listOf(12f, 30f, 0f, 45f, 7f, 1f, 8f),
                style = "bars",
                value = "8",
                label = "Unlocks today",
                labels = listOf("Sun", "Today"),
            )
        },
        Widget(
            "countdown", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            local t = os.date("*t")

            widget.show{
              kind = "countdown",
              title = "Goa trip",
              to = os.time({
                year = t.year,
                month = t.month,
                day = t.day + 26,
                hour = 0,
              }),
            }
            """,
            js = """
            const t = new Date();

            widget.show({
              kind: "countdown",
              title: "Goa trip",
              to: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate() + 26,
              ).getTime() / 1000,
            });
            """,
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Countdown(
                WidgetBase(title = "Goa trip"),
                to = today.plusDays(26).atStartOfDay(zone).toEpochSecond()
            )
        },
        Widget(
            "buttons", WidgetKind.BUTTONS, WidgetSize.S4X1, "Buttons",
            lua = """
            -- @uses internet
            -- A work timer: Start keeps the time, and
            -- Stop logs how long it ran.
            local started = tonumber(store.get("started"))
            if args[1] == "start" and not started then
              started = os.time()
              store.set("started", tostring(started))
            elseif args[1] == "stop" and started then
              log(
                "Time worked",
                fmt.duration(os.time() - started)
              )
              started = nil
              store.set("started", nil)
            end

            widget.show{
              kind = "buttons",
              items = {
                {
                  label = "Start",
                  icon = "play",
                  value = started and "Running" or nil,
                  tap = { args = "start" },
                },
                {
                  label = "Stop",
                  icon = "pause",
                  color = "bad",
                  tap = { args = "stop" },
                },
                {
                  label = "Help",
                  tap = {
                    url = "https://example.com/help",
                  },
                },
              },
            }
            """,
            js = """
            // @uses internet
            // A work timer: Start keeps the time, and
            // Stop logs how long it ran.
            const now = Math.floor(Date.now() / 1000);
            let started = Number(store.get("started"));
            if (args[0] === "start" && !started) {
              started = now;
              store.set("started", String(started));
            } else if (args[0] === "stop" && started) {
              log(
                "Time worked",
                fmt.duration(now - started),
              );
              started = 0;
              store.set("started", null);
            }

            widget.show({
              kind: "buttons",
              items: [
                {
                  label: "Start",
                  icon: "play",
                  value: started ? "Running" : null,
                  tap: { args: "start" },
                },
                {
                  label: "Stop",
                  icon: "pause",
                  color: "bad",
                  tap: { args: "stop" },
                },
                {
                  label: "Help",
                  tap: {
                    url: "https://example.com/help",
                  },
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Buttons(
                WidgetBase(),
                listOf(
                    WidgetSpec.Button("Start", WidgetTap(args = "start"), icon = "play"),
                    WidgetSpec.Button(
                        "Stop",
                        WidgetTap(args = "stop"),
                        icon = "pause",
                        color = ColorRole.BAD
                    ),
                    WidgetSpec.Button("Help", WidgetTap(url = "https://example.com/help")),
                ),
            )
        },
        Widget(
            "toggles", WidgetKind.TOGGLES, WidgetSize.S4X1, "Toggles",
            lua = """
            -- The plugin needs @uses dnd. The other two
            -- switches are its own, kept in its store.
            if event and event.name == "action" then
              local key = args[1]
              if key == "dnd" then
                device.setDnd(
                  device.dnd() == "off" and "on"
                    or "off"
                )
              else
                store.set(
                  key,
                  store.get(key) == "on" and "off"
                    or "on"
                )
              end
            end

            widget.show{
              kind = "toggles",
              items = {
                {
                  label = "Do Not Disturb",
                  on = device.dnd() ~= "off",
                  tap = { args = "dnd" },
                },
                {
                  label = "Rain alerts",
                  on = store.get("rain") == "on",
                  tap = { args = "rain" },
                },
                {
                  label = "Daily summary",
                  on = store.get("summary") == "on",
                  tap = { args = "summary" },
                },
              },
            }
            """,
            js = """
            // The plugin needs @uses dnd. The other two
            // switches are its own, kept in its store.
            if (event && event.name === "action") {
              const key = args[0];
              if (key === "dnd") {
                device.setDnd(
                  device.dnd() === "off"
                    ? "on"
                    : "off",
                );
              } else {
                store.set(
                  key,
                  store.get(key) === "on"
                    ? "off"
                    : "on",
                );
              }
            }

            widget.show({
              kind: "toggles",
              items: [
                {
                  label: "Do Not Disturb",
                  on: device.dnd() !== "off",
                  tap: { args: "dnd" },
                },
                {
                  label: "Rain alerts",
                  on: store.get("rain") === "on",
                  tap: { args: "rain" },
                },
                {
                  label: "Daily summary",
                  on: store.get("summary") === "on",
                  tap: { args: "summary" },
                },
              ],
            });
            """,
        ) { _, _ ->
            // Rain alerts is on, Daily summary off. A switch counts as old after a minute when the code gives no staleAfter.
            WidgetSpec.Toggles(
                WidgetBase(staleAfter = 60),
                listOf(
                    WidgetSpec.Toggle("Do Not Disturb", on = true, tap = WidgetTap(args = "dnd")),
                    WidgetSpec.Toggle("Rain alerts", on = true, tap = WidgetTap(args = "rain")),
                    WidgetSpec.Toggle("Daily summary", on = false, tap = WidgetTap(args = "summary")),
                )
            )
        },
        Widget(
            "clock", WidgetKind.CLOCK, WidgetSize.S2X1, "Clock",
            lua = """
            widget.show{
              kind = "clock",
              title = "Clocks",
              staleAfter = 604800,
              zones = {
                {
                  zone = "Asia/Tokyo",
                  label = "Tokyo",
                },
                { zone = "America/New_York" },
              },
            }
            """,
            js = """
            widget.show({
              kind: "clock",
              title: "Clocks",
              staleAfter: 604800,
              zones: [
                {
                  zone: "Asia/Tokyo",
                  label: "Tokyo",
                },
                { zone: "America/New_York" },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Clock(
                WidgetBase(title = "Clocks", staleAfter = 604800),
                listOf(WidgetSpec.Zone("Asia/Tokyo", "Tokyo"), WidgetSpec.Zone("America/New_York"))
            )
        },
        Widget(
            "agenda", WidgetKind.AGENDA, WidgetSize.S4X2, "Agenda",
            lua = """
            -- @uses internet
            local t = os.date("*t")

            -- A time on the day `day` days from today.
            local function at(day, hour, min)
              return os.time({
                year = t.year,
                month = t.month,
                day = t.day + day,
                hour = hour,
                min = min,
              })
            end

            widget.show{
              kind = "agenda",
              title = "Plans",
              days = 3,
              empty = "Nothing planned",
              events = {
                {
                  title = "Dentist",
                  starts = at(1, 9, 30),
                  ends = at(1, 10, 15),
                  where = "Main Street",
                },
                {
                  title = "Lunch with Asha",
                  starts = at(1, 13),
                  ends = at(1, 14),
                  where = "Cafe Goodluck",
                  tap = {
                    url = "https://example.com/cafe",
                    label = "open the menu",
                  },
                },
                {
                  title = "Goa trip",
                  starts = at(2, 0),
                  allDay = true,
                  color = "good",
                },
                {
                  title = "Train to Goa",
                  starts = at(2, 8, 15),
                  where = "Platform 4",
                },
              },
            }
            """,
            js = """
            // @uses internet
            const t = new Date();

            // A time on the day `day` days from today.
            const at = (day, hour, min = 0) =>
              new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate() + day,
                hour,
                min,
              ).getTime() / 1000;

            widget.show({
              kind: "agenda",
              title: "Plans",
              days: 3,
              empty: "Nothing planned",
              events: [
                {
                  title: "Dentist",
                  starts: at(1, 9, 30),
                  ends: at(1, 10, 15),
                  where: "Main Street",
                },
                {
                  title: "Lunch with Asha",
                  starts: at(1, 13),
                  ends: at(1, 14),
                  where: "Cafe Goodluck",
                  tap: {
                    url: "https://example.com/cafe",
                    label: "open the menu",
                  },
                },
                {
                  title: "Goa trip",
                  starts: at(2, 0),
                  allDay: true,
                  color: "good",
                },
                {
                  title: "Train to Goa",
                  starts: at(2, 8, 15),
                  where: "Platform 4",
                },
              ],
            });
            """,
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            fun at(day: Long, hour: Int, min: Int = 0) =
                today.plusDays(day).atTime(hour, min).atZone(zone).toEpochSecond()
            WidgetSpec.Agenda(
                WidgetBase(title = "Plans"),
                listOf(
                    WidgetSpec.Event("Dentist", at(1, 9, 30), ends = at(1, 10, 15), where = "Main Street"),
                    WidgetSpec.Event(
                        "Lunch with Asha",
                        at(1, 13),
                        ends = at(1, 14),
                        where = "Cafe Goodluck",
                        tap = WidgetTap(url = "https://example.com/cafe", label = "open the menu")
                    ),
                    WidgetSpec.Event("Goa trip", at(2, 0), allDay = true, color = ColorRole.GOOD),
                    WidgetSpec.Event("Train to Goa", at(2, 8, 15), where = "Platform 4"),
                ),
                days = 3,
                empty = "Nothing planned",
            )
        },
        Widget(
            "image", WidgetKind.IMAGE, WidgetSize.S4X2, "Picture of the day",
            lua = """
            -- @uses internet
            -- The address answers with the picture of
            -- the day: its url, title, description and
            -- page.
            local res = http.cached(
              "https://example.com/today.json",
              3600
            )
            if not res.ok then
              error("HTTP " .. res.status)
            end
            local today = json.decode(res.body)

            widget.show{
              kind = "image",
              image = today.url,
              alt = today.description,
              caption = today.title,
              tap = {
                url = today.page,
                label = "open the page",
              },
            }
            """,
            js = """
            // @uses internet
            // The address answers with the picture of
            // the day: its url, title, description and
            // page.
            const res = await http.cached(
              "https://example.com/today.json",
              3600,
            );
            if (!res.ok) {
              throw new Error("HTTP " + res.status);
            }
            const today = JSON.parse(res.body);

            widget.show({
              kind: "image",
              image: today.url,
              alt: today.description,
              caption: today.title,
              tap: {
                url: today.page,
                label: "open the page",
              },
            });
            """,
        ) { _, _ ->
            // The reference fetches nothing: the card says its alt words where the picture goes.
            WidgetSpec.Image(
                WidgetBase(tap = WidgetTap(url = "https://example.com/pictures/1432", label = "open the page")),
                image = "https://example.com/pictures/1432.jpg",
                alt = "Hills at sunrise",
                caption = "Sunrise over the ghats",
            )
        },
        Widget(
            "versus", WidgetKind.VERSUS, WidgetSize.S2X2, "Match",
            lua = """
            widget.show{
              kind = "versus",
              title = "League",
              badge = "67'",
              score = "2–1",
              sides = {
                {
                  name = "Lisbon",
                  value = 58,
                  text = "58%",
                },
                {
                  name = "Paris",
                  value = 42,
                  text = "42%",
                },
              },
              caption = "64' Goal",
            }
            """,
            js = """
            widget.show({
              kind: "versus",
              title: "League",
              badge: "67'",
              score: "2–1",
              sides: [
                {
                  name: "Lisbon",
                  value: 58,
                  text: "58%",
                },
                {
                  name: "Paris",
                  value: 42,
                  text: "42%",
                },
              ],
              caption: "64' Goal",
            });
            """,
        ) { _, _ ->
            WidgetSpec.Versus(
                WidgetBase(title = "League"),
                listOf(
                    WidgetSpec.Side("Lisbon", value = 58f, text = "58%"),
                    WidgetSpec.Side("Paris", value = 42f, text = "42%"),
                ),
                score = "2–1",
                line = "64' Goal",
                badge = "67'",
            )
        },
        Widget(
            "sky", WidgetKind.SKY, WidgetSize.S2X2, "Sky",
            lua = """
            local t = os.date("*t")
            local function today(hour, min)
              return os.time({
                year = t.year,
                month = t.month,
                day = t.day,
                hour = hour,
                min = min,
              })
            end

            widget.show{
              kind = "sky",
              title = "Lisbon",
              color = "warn",
              staleAfter = 86400,
              rises = today(7, 38),
              sets = today(17, 20),
            }
            """,
            js = """
            const t = new Date();
            const today = (hour, min) => new Date(
              t.getFullYear(),
              t.getMonth(),
              t.getDate(),
              hour,
              min,
            ).getTime() / 1000;

            widget.show({
              kind: "sky",
              title: "Lisbon",
              color: "warn",
              staleAfter: 86400,
              rises: today(7, 38),
              sets: today(17, 20),
            });
            """,
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Sky(
                WidgetBase(title = "Lisbon", color = ColorRole.WARN, staleAfter = 86400),
                rises = today.atTime(7, 38).atZone(zone).toEpochSecond(),
                sets = today.atTime(17, 20).atZone(zone).toEpochSecond(),
            )
        },
        Widget(
            "tiles", WidgetKind.TILES, WidgetSize.S4X2, "Tiles",
            lua = """
            -- @uses internet
            widget.show{
              kind = "tiles",
              title = "Home",
              items = {
                {
                  label = "Living room",
                  value = "21.4",
                  unit = "°C",
                  icon = "temp",
                  trend = "up",
                },
                {
                  label = "Air",
                  value = 912,
                  unit = "ppm",
                  icon = "wind",
                  color = "warn",
                  tap = {
                    url = "https://example.com/air",
                    label = "open the air's history",
                  },
                },
                {
                  label = "Humidity",
                  value = 48,
                  unit = "%",
                  icon = "drop",
                  color = "link",
                },
                {
                  label = "Power",
                  value = 340,
                  unit = "W",
                  icon = "bolt",
                  trend = "down",
                },
              },
            }
            """,
            js = """
            // @uses internet
            widget.show({
              kind: "tiles",
              title: "Home",
              items: [
                {
                  label: "Living room",
                  value: "21.4",
                  unit: "°C",
                  icon: "temp",
                  trend: "up",
                },
                {
                  label: "Air",
                  value: 912,
                  unit: "ppm",
                  icon: "wind",
                  color: "warn",
                  tap: {
                    url: "https://example.com/air",
                    label: "open the air's history",
                  },
                },
                {
                  label: "Humidity",
                  value: 48,
                  unit: "%",
                  icon: "drop",
                  color: "link",
                },
                {
                  label: "Power",
                  value: 340,
                  unit: "W",
                  icon: "bolt",
                  trend: "down",
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Tiles(
                WidgetBase(title = "Home"),
                listOf(
                    WidgetSpec.Tile("Living room", "21.4", unit = "°C", icon = "temp", trend = "up"),
                    WidgetSpec.Tile(
                        "Air",
                        "912",
                        unit = "ppm",
                        icon = "wind",
                        color = ColorRole.WARN,
                        tap = WidgetTap(url = "https://example.com/air", label = "open the air's history")
                    ),
                    WidgetSpec.Tile("Humidity", "48", unit = "%", icon = "drop", color = ColorRole.LINK),
                    WidgetSpec.Tile("Power", "340", unit = "W", icon = "bolt", trend = "down"),
                ),
            )
        },
        Widget(
            "columns", WidgetKind.COLUMNS, WidgetSize.S4X2, "Columns",
            lua = """
            widget.show{
              kind = "columns",
              title = "Weather",
              items = {
                {
                  top = "14",
                  icon = "sun",
                  color = "warn",
                  level = 0.9,
                  value = "9°",
                  detail = "5%",
                },
                {
                  top = "15",
                  icon = "sun",
                  color = "warn",
                  level = 1,
                  value = "10°",
                  detail = "5%",
                  now = true,
                },
                {
                  top = "16",
                  icon = "cloud",
                  color = "muted",
                  level = 0.7,
                  value = "8°",
                  detail = "20%",
                },
                {
                  top = "17",
                  icon = "rain",
                  color = "link",
                  level = 0.5,
                  value = "6°",
                  detail = "70%",
                },
                {
                  top = "18",
                  icon = "rain",
                  color = "link",
                  level = 0.4,
                  value = "5°",
                  detail = "80%",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "columns",
              title: "Weather",
              items: [
                {
                  top: "14",
                  icon: "sun",
                  color: "warn",
                  level: 0.9,
                  value: "9°",
                  detail: "5%",
                },
                {
                  top: "15",
                  icon: "sun",
                  color: "warn",
                  level: 1,
                  value: "10°",
                  detail: "5%",
                  now: true,
                },
                {
                  top: "16",
                  icon: "cloud",
                  color: "muted",
                  level: 0.7,
                  value: "8°",
                  detail: "20%",
                },
                {
                  top: "17",
                  icon: "rain",
                  color: "link",
                  level: 0.5,
                  value: "6°",
                  detail: "70%",
                },
                {
                  top: "18",
                  icon: "rain",
                  color: "link",
                  level: 0.4,
                  value: "5°",
                  detail: "80%",
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Columns(
                WidgetBase(title = "Weather"),
                listOf(
                    WidgetSpec.Moment("14", "sun", "9°", "5%", 0.9f, ColorRole.WARN),
                    WidgetSpec.Moment("15", "sun", "10°", "5%", 1f, ColorRole.WARN, now = true),
                    WidgetSpec.Moment("16", "cloud", "8°", "20%", 0.7f, ColorRole.MUTED),
                    WidgetSpec.Moment("17", "rain", "6°", "70%", 0.5f, ColorRole.LINK),
                    WidgetSpec.Moment("18", "rain", "5°", "80%", 0.4f, ColorRole.LINK),
                ),
            )
        },
        Widget(
            "table", WidgetKind.TABLE, WidgetSize.S4X2, "Table",
            lua = """
            widget.show{
              kind = "table",
              title = "League",
              header = true,
              align = "lrrr",
              mark = 3,
              strong = 4,
              rows = {
                { "Team", "P", "GD", "Pts" },
                { "Harbor City", 17, "+21", 39 },
                { "Eastfield", 17, "+14", 35 },
                { "Mill Rovers", 17, "+9", 33 },
                { "Northgate", 16, "+6", 29 },
              },
            }
            """,
            js = """
            widget.show({
              kind: "table",
              title: "League",
              header: true,
              align: "lrrr",
              mark: 3,
              strong: 4,
              rows: [
                ["Team", "P", "GD", "Pts"],
                ["Harbor City", 17, "+21", 39],
                ["Eastfield", 17, "+14", 35],
                ["Mill Rovers", 17, "+9", 33],
                ["Northgate", 16, "+6", 29],
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Table(
                WidgetBase(title = "League"),
                listOf(
                    listOf("Team", "P", "GD", "Pts"),
                    listOf("Harbor City", "17", "+21", "39"),
                    listOf("Eastfield", "17", "+14", "35"),
                    listOf("Mill Rovers", "17", "+9", "33"),
                    listOf("Northgate", "16", "+6", "29"),
                ),
                header = true,
                align = "lrrr",
                mark = 3,
                strong = 4,
            )
        },
        Widget(
            "code", WidgetKind.CODE, WidgetSize.S2X2, "Code",
            lua = """
            widget.show{
              kind = "code",
              title = "Guest Wi-Fi",
              value = "WIFI:T:WPA;S:Guest;P:morning-tea;;",
              label = "Scan to join",
            }
            """,
            js = """
            widget.show({
              kind: "code",
              title: "Guest Wi-Fi",
              value: "WIFI:T:WPA;S:Guest;P:morning-tea;;",
              label: "Scan to join",
            });
            """,
        ) { _, _ ->
            WidgetSpec.Code(
                WidgetBase(title = "Guest Wi-Fi"),
                "WIFI:T:WPA;S:Guest;P:morning-tea;;",
                label = "Scan to join",
            )
        },
        Widget(
            "terminal", WidgetKind.TERMINAL, WidgetSize.S4X2, "Terminal",
            lua = """
            widget.show{
              kind = "terminal",
              title = "Release build",
              running = true,
              lines = {
                fmt.color("muted", "$ make release"),
                "Compiling 214 files",
                fmt.color("warn", "2 unused imports"),
                "Running 1,204 tests",
              },
            }
            """,
            js = """
            widget.show({
              kind: "terminal",
              title: "Release build",
              running: true,
              lines: [
                fmt.color("muted", "$ make release"),
                "Compiling 214 files",
                fmt.color("warn", "2 unused imports"),
                "Running 1,204 tests",
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Terminal(
                WidgetBase(title = "Release build"),
                listOf(
                    StyledText.color(ColorRole.MUTED, "$ make release"),
                    "Compiling 214 files",
                    StyledText.color(ColorRole.WARN, "2 unused imports"),
                    "Running 1,204 tests",
                ),
                running = true,
            )
        },
        Widget(
            "choice", WidgetKind.CHOICE, WidgetSize.S4X1, "Choice",
            lua = """
            local mode = tonumber(store.get("mode")) or 3
            if args[1] == "mode" then
              mode = tonumber(args[2]) or mode
              store.set("mode", tostring(mode))
            end

            widget.show{
              kind = "choice",
              title = "Heating",
              selected = mode,
              items = {
                {
                  label = "Off",
                  icon = "power_settings_new",
                  tap = { args = "mode 1" },
                },
                {
                  label = "Eco",
                  icon = "leaf",
                  value = "17°",
                  tap = { args = "mode 2" },
                },
                {
                  label = "Home",
                  icon = "home",
                  value = "20°",
                  tap = { args = "mode 3" },
                },
                {
                  label = "Boost",
                  icon = "bolt",
                  value = "1 h",
                  tap = { args = "mode 4" },
                },
              },
            }
            """,
            js = """
            let mode = Number(store.get("mode")) || 3;
            if (args[0] === "mode") {
              mode = Number(args[1]) || mode;
              store.set("mode", String(mode));
            }

            widget.show({
              kind: "choice",
              title: "Heating",
              selected: mode,
              items: [
                {
                  label: "Off",
                  icon: "power_settings_new",
                  tap: { args: "mode 1" },
                },
                {
                  label: "Eco",
                  icon: "leaf",
                  value: "17°",
                  tap: { args: "mode 2" },
                },
                {
                  label: "Home",
                  icon: "home",
                  value: "20°",
                  tap: { args: "mode 3" },
                },
                {
                  label: "Boost",
                  icon: "bolt",
                  value: "1 h",
                  tap: { args: "mode 4" },
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Choice(
                WidgetBase(title = "Heating"),
                listOf(
                    WidgetSpec.Option("Off", WidgetTap(args = "mode 1"), icon = "power_settings_new"),
                    WidgetSpec.Option("Eco", WidgetTap(args = "mode 2"), icon = "leaf", value = "17°"),
                    WidgetSpec.Option("Home", WidgetTap(args = "mode 3"), icon = "home", value = "20°"),
                    WidgetSpec.Option("Boost", WidgetTap(args = "mode 4"), icon = "bolt", value = "1 h"),
                ),
                selected = 3,
            )
        },
        Widget(
            "counter", WidgetKind.COUNTER, WidgetSize.S2X2, "Counter",
            lua = """
            -- After the taps the plugin runs once, with
            -- "set" and the new number. Each day starts
            -- at 0.
            local today = os.date("%Y-%m-%d")
            local n = tonumber(store.get(today)) or 0
            if args[1] == "set" then
              n = tonumber(args[2]) or n
              store.set(today, tostring(n))
            end

            widget.show{
              kind = "counter",
              title = "Water",
              label = "Today",
              value = n,
              unit = "glasses",
              goal = 8,
              step = 1,
              min = 0,
              max = 20,
              tap = { args = "set" },
            }
            """,
            js = """
            // After the taps the plugin runs once, with
            // "set" and the new number. Each day starts
            // at 0.
            const today = new Date().toDateString();
            let n = Number(store.get(today));
            if (args[0] === "set") {
              n = Number(args[1]);
              store.set(today, String(n));
            }

            widget.show({
              kind: "counter",
              title: "Water",
              label: "Today",
              value: n,
              unit: "glasses",
              goal: 8,
              step: 1,
              min: 0,
              max: 20,
              tap: { args: "set" },
            });
            """,
        ) { _, _ ->
            WidgetSpec.Counter(
                WidgetBase(title = "Water", tap = WidgetTap(args = "set")),
                value = 5.0,
                step = 1.0,
                min = 0.0,
                max = 20.0,
                goal = 8.0,
                unit = "glasses",
                label = "Today",
            )
        },
        Widget(
            "share", WidgetKind.SHARE, WidgetSize.S4X2, "Share",
            lua = """
            widget.show{
              kind = "share",
              title = "December budget",
              label = "€1,840 of €2,300",
              value = "€460",
              unit = "left",
              items = {
                {
                  label = "Rent",
                  value = 950,
                  text = "€950",
                },
                {
                  label = "Food",
                  value = 410,
                  text = "€410",
                },
                {
                  label = "Fun",
                  value = 480,
                  text = "€480",
                },
                {
                  label = "Left",
                  value = 460,
                  text = "€460",
                  color = "muted",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "share",
              title: "December budget",
              label: "€1,840 of €2,300",
              value: "€460",
              unit: "left",
              items: [
                {
                  label: "Rent",
                  value: 950,
                  text: "€950",
                },
                {
                  label: "Food",
                  value: 410,
                  text: "€410",
                },
                {
                  label: "Fun",
                  value: 480,
                  text: "€480",
                },
                {
                  label: "Left",
                  value: 460,
                  text: "€460",
                  color: "muted",
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Share(
                WidgetBase(title = "December budget"),
                listOf(
                    WidgetSpec.Part("Rent", 950f, "€950"),
                    WidgetSpec.Part("Food", 410f, "€410"),
                    WidgetSpec.Part("Fun", 480f, "€480"),
                    WidgetSpec.Part("Left", 460f, "€460", ColorRole.MUTED),
                ),
                value = "€460",
                unit = "left",
                label = "€1,840 of €2,300",
            )
        },
        Widget(
            "trip", WidgetKind.TRIP, WidgetSize.S4X2, "Trip",
            lua = """
            -- It left an hour before this hour, and takes 4.
            local hour = os.time() // 3600 * 3600

            widget.show{
              kind = "trip",
              title = "NA 482",
              icon = "plane",
              from = {
                code = "LIS",
                name = "Lisbon",
                at = hour - 3600,
              },
              to = {
                code = "ARN",
                name = "Stockholm",
                at = hour + 3 * 3600,
              },
              status = "On time",
              statusColor = "good",
              facts = {
                { label = "Gate", value = "B14" },
                { label = "Seat", value = "21A" },
              },
            }
            """,
            js = """
            // It left an hour before this hour, and takes 4.
            const hour = Math.floor(Date.now() / 3600000) * 3600;

            widget.show({
              kind: "trip",
              title: "NA 482",
              icon: "plane",
              from: {
                code: "LIS",
                name: "Lisbon",
                at: hour - 3600,
              },
              to: {
                code: "ARN",
                name: "Stockholm",
                at: hour + 3 * 3600,
              },
              status: "On time",
              statusColor: "good",
              facts: [
                { label: "Gate", value: "B14" },
                { label: "Seat", value: "21A" },
              ],
            });
            """,
        ) { now, _ ->
            val hour = now / 3600 * 3600
            WidgetSpec.Trip(
                WidgetBase(title = "NA 482", icon = "plane"),
                from = WidgetSpec.Stop("Lisbon", "LIS", hour - 3600),
                to = WidgetSpec.Stop("Stockholm", "ARN", hour + 3 * 3600),
                status = "On time",
                statusColor = ColorRole.GOOD,
                facts = listOf(WidgetSpec.Fact("Gate", "B14"), WidgetSpec.Fact("Seat", "21A")),
            )
        },
        Widget(
            "deck", WidgetKind.DECK, WidgetSize.S4X1, "Deck",
            lua = """
            -- @uses internet
            -- The second card's button runs this plugin
            -- with "done".
            if args[1] == "done" then
              store.set("dentist", "done")
            end
            local done = store.get("dentist") == "done"

            widget.show{
              kind = "deck",
              title = "Your day",
              items = {
                {
                  icon = "calendar",
                  title = "Lunch with Asha",
                  text = "13:00 to 14:00",
                },
                {
                  icon = "check",
                  title = "Book the dentist",
                  text = done and "Done" or "Due today",
                  button = not done and {
                    icon = "check",
                    tap = {
                      args = "done",
                      label = "Mark as done",
                    },
                  } or nil,
                },
                {
                  icon = "feed",
                  color = "link",
                  title = "A comet you can see this week",
                  text = "Sky news",
                  button = {
                    icon = "link",
                    tap = {
                      url = "https://example.com/comet",
                      label = "Open",
                    },
                  },
                },
              },
            }
            """,
            js = """
            // @uses internet
            // The second card's button runs this plugin
            // with "done".
            if (args[0] === "done") {
              store.set("dentist", "done");
            }
            const done = store.get("dentist") === "done";

            widget.show({
              kind: "deck",
              title: "Your day",
              items: [
                {
                  icon: "calendar",
                  title: "Lunch with Asha",
                  text: "13:00 to 14:00",
                },
                {
                  icon: "check",
                  title: "Book the dentist",
                  text: done ? "Done" : "Due today",
                  button: done ? null : {
                    icon: "check",
                    tap: {
                      args: "done",
                      label: "Mark as done",
                    },
                  },
                },
                {
                  icon: "feed",
                  color: "link",
                  title: "A comet you can see this week",
                  text: "Sky news",
                  button: {
                    icon: "link",
                    tap: {
                      url: "https://example.com/comet",
                      label: "Open",
                    },
                  },
                },
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Deck(
                WidgetBase(title = "Your day"),
                listOf(
                    WidgetSpec.DeckCard("Lunch with Asha", "13:00 to 14:00", icon = "calendar"),
                    WidgetSpec.DeckCard(
                        "Book the dentist",
                        "Due today",
                        icon = "check",
                        button = WidgetButton("check", WidgetTap(args = "done", label = "Mark as done"))
                    ),
                    WidgetSpec.DeckCard(
                        "A comet you can see this week",
                        "Sky news",
                        icon = "feed",
                        color = ColorRole.LINK,
                        button = WidgetButton("link", WidgetTap(url = "https://example.com/comet", label = "Open"))
                    ),
                ),
            )
        },
        Widget(
            "shader", WidgetKind.SHADER, WidgetSize.S4X4, "Todos",
            lua = """
            widget.show{
              kind = "shader",
              title = "Todos",
              shader = "pond",
              params = { birds = 3 },
              alt = "A pond under far hills, with 3 birds",
              value = "3",
              label = "Open todos",
              caption = "A bird for each",
              tap = { args = "list", page = "log" },
            }
            """,
            js = """
            widget.show({
              kind: "shader",
              title: "Todos",
              shader: "pond",
              params: { birds: 3 },
              alt: "A pond under far hills, with 3 birds",
              value: "3",
              label: "Open todos",
              caption: "A bird for each",
              tap: { args: "list", page: "log" },
            });
            """,
        ) { _, _ ->
            WidgetSpec.Shader(
                WidgetBase(title = "Todos", tap = WidgetTap(args = "list", toLog = true)),
                shader = "pond",
                alt = "A pond under far hills, with 3 birds",
                params = mapOf("birds" to "3"),
                value = "3",
                label = "Open todos",
                caption = "A bird for each",
            )
        },
        // A card of a page alone, so its code is a page's. The reference draws its words, which a phone without WebView has too.
        Widget(
            "web", WidgetKind.WEB, WidgetSize.S4X4, "Angles",
            lua = """
            page.show{
              title = "Angles",
              cards = { {
                kind = "web",
                html = [[
            <p>Two angles of a triangle are 40° and 60°.
            How large is the third?</p>
            <button onclick="kolahal.run('answer 80')">80°</button>
            <button onclick="kolahal.run('answer 100')">100°</button>
            <p id="right"></p>
            <script>
              const show = d => {
                right.textContent = d.right + " right so far";
              };
              show(kolahal.data);
              kolahal.ondata = show;
            </script>
            ]],
                data = { right = 3 },
                alt = "A question about a triangle's angles",
              } },
            }
            """,
            js = """
            page.show({
              title: "Angles",
              cards: [{
                kind: "web",
                html: `
            <p>Two angles of a triangle are 40° and 60°.
            How large is the third?</p>
            <button onclick="kolahal.run('answer 80')">80°</button>
            <button onclick="kolahal.run('answer 100')">100°</button>
            <p id="right"></p>
            <script>
              const show = d => {
                right.textContent = d.right + " right so far";
              };
              show(kolahal.data);
              kolahal.ondata = show;
            </script>
            `,
                data: { right: 3 },
                alt: "A question about a triangle's angles",
              }],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Web(WidgetBase(), alt = "A question about a triangle's angles", html = "<p>How large is the third?</p>", data = """{"right":3}""")
        },
        // Of a page alone too. The reference draws its open section as a list ([com.mtwabpin.kolahal.ui.widgets.contentsRows]).
        Widget(
            "contents", WidgetKind.CONTENTS, WidgetSize.S4X4, "Chemistry",
            lua = """
            page.show{
              title = "Chemistry",
              subtitle = "3 of 5 lessons done",
              cards = { {
                kind = "contents",
                sections = {
                  { title = "From atoms to molecules",
                    detail = "3 lessons", open = true, items = {
                    { title = "What atoms are made of",
                      detail = "Build one from its parts", done = 1,
                      tap = { args = "lesson atoms", page = "plugin" } },
                    { title = "Electron shells", done = true,
                      tap = { args = "lesson shells", page = "plugin" } },
                    { title = "Ions", done = 0.4, now = true,
                      tap = { args = "lesson ions", page = "plugin" } },
                  } },
                  { title = "Reactions", detail = "2 lessons", items = {
                    { title = "Acids and bases", done = 1,
                      tap = { args = "lesson acids", page = "plugin" } },
                    { title = "Rust",
                      tap = { args = "lesson rust", page = "plugin" } },
                  } },
                },
              } },
            }
            """,
            js = """
            page.show({
              title: "Chemistry",
              subtitle: "3 of 5 lessons done",
              cards: [{
                kind: "contents",
                sections: [
                  { title: "From atoms to molecules",
                    detail: "3 lessons", open: true, items: [
                    { title: "What atoms are made of",
                      detail: "Build one from its parts", done: 1,
                      tap: { args: "lesson atoms", page: "plugin" } },
                    { title: "Electron shells", done: true,
                      tap: { args: "lesson shells", page: "plugin" } },
                    { title: "Ions", done: 0.4, now: true,
                      tap: { args: "lesson ions", page: "plugin" } },
                  ] },
                  { title: "Reactions", detail: "2 lessons", items: [
                    { title: "Acids and bases", done: 1,
                      tap: { args: "lesson acids", page: "plugin" } },
                    { title: "Rust",
                      tap: { args: "lesson rust", page: "plugin" } },
                  ] },
                ],
              }],
            });
            """,
        ) { _, _ ->
            fun lesson(name: String) = WidgetTap(args = "lesson $name", toPage = true)
            WidgetSpec.Contents(
                WidgetBase(),
                listOf(
                    WidgetSpec.Section(
                        "From atoms to molecules", "3 lessons", open = true,
                        items = listOf(
                            WidgetSpec.SectionItem("What atoms are made of", "Build one from its parts", done = 1f, tap = lesson("atoms")),
                            WidgetSpec.SectionItem("Electron shells", done = 1f, tap = lesson("shells")),
                            WidgetSpec.SectionItem("Ions", done = 0.4f, now = true, tap = lesson("ions")),
                        ),
                    ),
                    WidgetSpec.Section(
                        "Reactions", "2 lessons",
                        items = listOf(
                            WidgetSpec.SectionItem("Acids and bases", done = 1f, tap = lesson("acids")),
                            WidgetSpec.SectionItem("Rust", tap = lesson("rust")),
                        ),
                    ),
                ),
            )
        },
        Widget(
            "styles", WidgetKind.LIST, WidgetSize.S4X1, "Styles",
            lua = """
            widget.show{
              kind = "list",
              title = "Bills",
              items = {
                {
                  title = fmt.bold("Rent")
                    .. " to Asha",
                  detail = "Due in "
                    .. fmt.color("warn", "2 days"),
                  trailing = fmt.strike("520")
                    .. " 480",
                },
                {
                  title = fmt.bold("Electricity"),
                  detail = "Late by "
                    .. fmt.color("bad", "1 day"),
                  trailing = "64",
                },
                {
                  title = fmt.bold("Internet"),
                  detail = fmt.color("good", "Paid")
                    .. " on Monday",
                  trailing = "35",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Bills",
              items: [
                {
                  title: fmt.bold("Rent")
                    + " to Asha",
                  detail: "Due in "
                    + fmt.color("warn", "2 days"),
                  trailing: fmt.strike("520")
                    + " 480",
                },
                {
                  title: fmt.bold("Electricity"),
                  detail: "Late by "
                    + fmt.color("bad", "1 day"),
                  trailing: "64",
                },
                {
                  title: fmt.bold("Internet"),
                  detail: fmt.color("good", "Paid")
                    + " on Monday",
                  trailing: "35",
                },
              ],
            });
            """,
        ) { _, _ ->
            fun bold(text: String) = StyledText.wrap(StyledText.Style.BOLD, text)
            WidgetSpec.Rows(
                WidgetBase(title = "Bills"),
                listOf(
                    WidgetSpec.Row(
                        bold("Rent") + " to Asha",
                        detail = "Due in " + StyledText.color(ColorRole.WARN, "2 days"),
                        trailing = StyledText.wrap(StyledText.Style.STRIKE, "520") + " 480",
                    ),
                    WidgetSpec.Row(
                        bold("Electricity"),
                        detail = "Late by " + StyledText.color(ColorRole.BAD, "1 day"),
                        trailing = "64",
                    ),
                    WidgetSpec.Row(
                        bold("Internet"),
                        detail = StyledText.color(ColorRole.GOOD, "Paid") + " on Monday",
                        trailing = "35",
                    ),
                ),
            )
        },
        Widget(
            "water", WidgetKind.PROGRESS, WidgetSize.S2X1, "Water",
            lua = """
            local today = os.date("%Y-%m-%d")
            local n = tonumber(
              store.get(today) or "0"
            )
            if event and event.name == "action"
                and args[1] == "add" then
              n = n + 1
              store.set(today, tostring(n))
            end
            local goal = tonumber(options.goal) or 8

            widget.show{
              kind = "progress",
              value = n,
              max = goal,
              text = n .. " / " .. goal,
              color = n >= goal and "good"
                or "accent",
              tap = {
                args = "add",
                label = "add a glass",
              },
            }
            """,
            js = """
            const d = new Date();
            const today = `${'$'}{d.getFullYear()}-${'$'}{d.getMonth() + 1}-${'$'}{d.getDate()}`;
            let n = Number(store.get(today) || "0");
            if (event && event.name === "action"
                && args[0] === "add") {
              n += 1;
              store.set(today, String(n));
            }
            const goal = Number(options.goal) || 8;

            widget.show({
              kind: "progress",
              value: n,
              max: goal,
              text: `${'$'}{n} / ${'$'}{goal}`,
              color: n >= goal ? "good" : "accent",
              tap: {
                args: "add",
                label: "add a glass",
              },
            });
            """,
        ) { _, _ ->
            // Five glasses of eight so far today.
            WidgetSpec.Progress(
                WidgetBase(
                    color = ColorRole.ACCENT,
                    tap = WidgetTap(args = "add", label = "add a glass")
                ), value = 5f, max = 8f, text = "5 / 8"
            )
        },
    )
}
