// LAST_UPDATED: [2026-12-22 Tue 17:58]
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
            widget.show{
              kind = "list",
              title = "Reading list",
              items = {
                {
                  title = "Kolahal's guide",
                  trailing = "docs",
                  tap = {
                    url = "https://mtwabpin.github.io/kolahal/",
                  },
                },
                {
                  title = "No link here",
                  detail = "A row needs only its title",
                },
              },
              empty = "Nothing to read",
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Reading list",
              items: [
                {
                  title: "Kolahal's guide",
                  trailing: "docs",
                  tap: {
                    url: "https://mtwabpin.github.io/kolahal/",
                  },
                },
                {
                  title: "No link here",
                  detail: "A row needs only its title",
                },
              ],
              empty: "Nothing to read",
            });
            """,
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(title = "Reading list"),
                listOf(
                    WidgetSpec.Row(
                        "Kolahal's guide",
                        trailing = "docs",
                        tap = WidgetTap(url = "https://mtwabpin.github.io/kolahal/")
                    ),
                    WidgetSpec.Row("No link here", detail = "A row needs only its title"),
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
            widget.show{
              kind = "buttons",
              items = {
                {
                  label = "Start",
                  icon = "play",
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
            widget.show({
              kind: "buttons",
              items: [
                {
                  label: "Start",
                  icon: "play",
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
            -- The plugin needs @uses dnd.
            if event and event.name == "action"
                and args[1] == "dnd" then
              device.setDnd(
                device.dnd() == "off" and "on"
                  or "off"
              )
            end

            widget.show{
              kind = "toggles",
              items = {
                {
                  label = "Do Not Disturb",
                  on = device.dnd() ~= "off",
                  tap = { args = "dnd" },
                },
              },
            }
            """,
            js = """
            // The plugin needs @uses dnd.
            if (event && event.name === "action"
                && args[0] === "dnd") {
              device.setDnd(
                device.dnd() === "off"
                  ? "on"
                  : "off",
              );
            }

            widget.show({
              kind: "toggles",
              items: [
                {
                  label: "Do Not Disturb",
                  on: device.dnd() !== "off",
                  tap: { args: "dnd" },
                },
              ],
            });
            """,
        ) { _, _ ->
            // A switch counts as old after a minute when the code gives no staleAfter.
            WidgetSpec.Toggles(
                WidgetBase(staleAfter = 60),
                listOf(
                    WidgetSpec.Toggle(
                        "Do Not Disturb",
                        on = true,
                        tap = WidgetTap(args = "dnd")
                    )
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
            local t = os.date("*t")
            local lunch = os.time({
              year = t.year,
              month = t.month,
              day = t.day + 1,
              hour = 13,
            })
            local trip = os.time({
              year = t.year,
              month = t.month,
              day = t.day + 2,
              hour = 0,
            })

            widget.show{
              kind = "agenda",
              title = "Plans",
              days = 3,
              empty = "Nothing planned",
              events = {
                {
                  title = "Lunch with Asha",
                  starts = lunch,
                  ends = lunch + 3600,
                  where = "Cafe Goodluck",
                },
                {
                  title = "Goa trip",
                  starts = trip,
                  allDay = true,
                  color = "good",
                },
              },
            }
            """,
            js = """
            const t = new Date();
            const lunch = new Date(
              t.getFullYear(),
              t.getMonth(),
              t.getDate() + 1,
              13,
            ).getTime() / 1000;
            const trip = new Date(
              t.getFullYear(),
              t.getMonth(),
              t.getDate() + 2,
            ).getTime() / 1000;

            widget.show({
              kind: "agenda",
              title: "Plans",
              days: 3,
              empty: "Nothing planned",
              events: [
                {
                  title: "Lunch with Asha",
                  starts: lunch,
                  ends: lunch + 3600,
                  where: "Cafe Goodluck",
                },
                {
                  title: "Goa trip",
                  starts: trip,
                  allDay: true,
                  color: "good",
                },
              ],
            });
            """,
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            val lunch = today.plusDays(1).atTime(13, 0).atZone(zone).toEpochSecond()
            val trip = today.plusDays(2).atStartOfDay(zone).toEpochSecond()
            WidgetSpec.Agenda(
                WidgetBase(title = "Plans"),
                listOf(
                    WidgetSpec.Event(
                        "Lunch with Asha",
                        lunch,
                        ends = lunch + 3600,
                        where = "Cafe Goodluck"
                    ),
                    WidgetSpec.Event("Goa trip", trip, allDay = true, color = ColorRole.GOOD),
                ),
                days = 3,
                empty = "Nothing planned",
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
              rises: today(7, 38),
              sets: today(17, 20),
            });
            """,
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Sky(
                WidgetBase(title = "Lisbon", color = ColorRole.WARN),
                rises = today.atTime(7, 38).atZone(zone).toEpochSecond(),
                sets = today.atTime(17, 20).atZone(zone).toEpochSecond(),
            )
        },
        Widget(
            "tiles", WidgetKind.TILES, WidgetSize.S4X2, "Tiles",
            lua = """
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
                    args = "air",
                    label = "read the air again",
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
                    args: "air",
                    label: "read the air again",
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
                        tap = WidgetTap(args = "air", label = "read the air again")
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
            local n = tonumber(store.get("glasses")) or 5
            if args[1] == "set" then
              n = tonumber(args[2]) or n
              store.set("glasses", tostring(n))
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
            let n = Number(store.get("glasses") ?? 5);
            if (args[0] === "set") {
              n = Number(args[1]);
              store.set("glasses", String(n));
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
                  text = "Due today",
                  button = {
                    icon = "check",
                    tap = {
                      args = "done 12",
                      label = "Mark as done",
                    },
                  },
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
                  text: "Due today",
                  button: {
                    icon: "check",
                    tap: {
                      args: "done 12",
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
                        button = WidgetButton("check", WidgetTap(args = "done 12", label = "Mark as done"))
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
              ],
            });
            """,
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(title = "Bills"),
                listOf(
                    WidgetSpec.Row(
                        StyledText.wrap(StyledText.Style.BOLD, "Rent") + " to Asha",
                        detail = "Due in " + StyledText.color(ColorRole.WARN, "2 days"),
                        trailing = StyledText.wrap(StyledText.Style.STRIKE, "520") + " 480",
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
