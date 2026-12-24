// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.ui.reference.ReferenceExamples.Widget
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetShape
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.time.temporal.ChronoUnit

/** The reference's variants of the guide's widget examples ([ReferenceExamples.variants]). */
internal object ReferenceExamplesVariants {
    val variants: List<Widget> = listOf(
        Widget(
            "steps-change", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              value = "8,120",
              label = "Steps today",
              delta = "+12%",
              trend = "up",
              more = {
                {
                  value = "5.6 km",
                  label = "walked",
                },
                { value = "310", label = "kcal" },
                {
                  value = "42m",
                  label = "active",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              value: "8,120",
              label: "Steps today",
              delta: "+12%",
              trend: "up",
              more: [
                {
                  value: "5.6 km",
                  label: "walked",
                },
                { value: "310", label: "kcal" },
                {
                  value: "42m",
                  label: "active",
                },
              ],
            });
            """,
            of = "steps", variant = "With a change",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(), value = "8,120", label = "Steps today", delta = "+12%", trend = "up",
                more = listOf(
                    WidgetSpec.Small("5.6 km", "walked"),
                    WidgetSpec.Small("310", "kcal"),
                    WidgetSpec.Small("42m", "active")
                ),
            )
        },
        Widget(
            "steps-bar", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              title = "Battery",
              icon = "battery",
              shape = "sun",
              value = 68,
              unit = "%",
              label = "Charging",
              progress = 0.68,
              moving = true,
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              title: "Battery",
              icon: "battery",
              shape: "sun",
              value: 68,
              unit: "%",
              label: "Charging",
              progress: 0.68,
              moving: true,
            });
            """,
            of = "steps", variant = "With a bar",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(title = "Battery", icon = "battery", shape = WidgetShape.SUN),
                value = "68", unit = "%", label = "Charging", progress = 0.68f, moving = true,
            )
        },
        Widget(
            "steps-week", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              value = "6,240",
              label = "Steps today",
              points = { 5120, 7400, 4310, 8020, 6650, 3980, 6240 },
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              value: "6,240",
              label: "Steps today",
              points: [5120, 7400, 4310, 8020, 6650, 3980, 6240],
            });
            """,
            of = "steps", variant = "With the week",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(), value = "6,240", label = "Steps today",
                points = listOf(5120f, 7400f, 4310f, 8020f, 6650f, 3980f, 6240f),
            )
        },
        // The guide's example of a stat's scene, without its comment.
        Widget(
            "steps-scene", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              title = "Lisbon",
              value = "14°",
              label = "Clear night",
              scene = "pond",
              points = { 17, 16, 16, 15, 14 },
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              title: "Lisbon",
              value: "14°",
              label: "Clear night",
              scene: "pond",
              points: [17, 16, 16, 15, 14],
            });
            """,
            of = "steps", variant = "Scene",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(title = "Lisbon"), value = "14°", label = "Clear night",
                points = listOf(17f, 16f, 16f, 15f, 14f), scene = "pond",
            )
        },
        Widget(
            "steps-target", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            widget.show{
              kind = "stat",
              value = "6,240",
              label = "Steps today",
              target = "8,000",
              progress = 6240 / 8000,
            }
            """,
            js = """
            widget.show({
              kind: "stat",
              value: "6,240",
              label: "Steps today",
              target: "8,000",
              progress: 6240 / 8000,
            });
            """,
            of = "steps", variant = "With a target",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(), value = "6,240", label = "Steps today", target = "8,000", progress = 0.78f,
            )
        },
        Widget(
            "steps-live", WidgetKind.STAT, WidgetSize.S2X1, "Steps",
            lua = """
            -- It runs each minute while the card is on
            -- screen, and when the page opens with a
            -- value over 5 minutes old.
            local b = device.battery()

            widget.show{
              kind = "stat",
              title = "Battery",
              value = b.level,
              unit = "%",
              label = b.charging and "Charging"
                or "On battery",
              refresh = 60,
              staleAfter = 300,
            }
            """,
            js = """
            // It runs each minute while the card is on
            // screen, and when the page opens with a
            // value over 5 minutes old.
            const b = device.battery();

            widget.show({
              kind: "stat",
              title: "Battery",
              value: b.level,
              unit: "%",
              label: b.charging ? "Charging"
                : "On battery",
              refresh: 60,
              staleAfter: 300,
            });
            """,
            of = "steps", variant = "Kept up to date",
        ) { _, _ ->
            WidgetSpec.Stat(
                WidgetBase(title = "Battery", refresh = 60, staleAfter = 300),
                value = "68", unit = "%", label = "On battery",
            )
        },
        Widget(
            "text-long", WidgetKind.TEXT, WidgetSize.S2X2, "Text",
            lua = """
            widget.show{
              kind = "text",
              title = "Before you leave",
              text = "Water the plants on the balcony before nine, while the sun is still low. "
                .. "The basil needs a full glass; the cactus needs nothing until Sunday.\n"
                .. "Call the plumber about the kitchen tap, and ask for the price first. "
                .. "Bread and milk on the way home.",
              caption = "Left on the fridge",
            }
            """,
            js = """
            widget.show({
              kind: "text",
              title: "Before you leave",
              text: "Water the plants on the balcony before nine, while the sun is still low. "
                + "The basil needs a full glass; the cactus needs nothing until Sunday.\n"
                + "Call the plumber about the kitchen tap, and ask for the price first. "
                + "Bread and milk on the way home.",
              caption: "Left on the fridge",
            });
            """,
            of = "text", variant = "Long text",
        ) { _, _ ->
            WidgetSpec.Text(
                WidgetBase(title = "Before you leave"),
                "Water the plants on the balcony before nine, while the sun is still low. " +
                        "The basil needs a full glass; the cactus needs nothing until Sunday.\n" +
                        "Call the plumber about the kitchen tap, and ask for the price first. " +
                        "Bread and milk on the way home.",
                "Left on the fridge",
            )
        },
        Widget(
            "text-footer", WidgetKind.TEXT, WidgetSize.S2X2, "Text",
            lua = """
            widget.show{
              kind = "text",
              title = "Quote of the day",
              text = "Begin anywhere. The middle will find you on the way.",
              caption = "Proverb",
              footer = "A new quote each morning",
            }
            """,
            js = """
            widget.show({
              kind: "text",
              title: "Quote of the day",
              text: "Begin anywhere. The middle will find you on the way.",
              caption: "Proverb",
              footer: "A new quote each morning",
            });
            """,
            of = "text", variant = "With a footer",
        ) { _, _ ->
            WidgetSpec.Text(
                WidgetBase(title = "Quote of the day", footer = "A new quote each morning"),
                "Begin anywhere. The middle will find you on the way.",
                "Proverb",
            )
        },
        Widget(
            "list-10", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            local things = {
              "Rice",
              "Lentils",
              "Onions",
              "Tomatoes",
              "Milk",
              "Bread",
              "Eggs",
              "Bananas",
              "Coffee",
              "Soap",
            }
            local items = {}
            for i, name in ipairs(things) do
              items[i] = { title = name }
            end

            widget.show{
              kind = "list",
              title = "Groceries",
              items = items,
            }
            """,
            js = """
            const things = [
              "Rice",
              "Lentils",
              "Onions",
              "Tomatoes",
              "Milk",
              "Bread",
              "Eggs",
              "Bananas",
              "Coffee",
              "Soap",
            ];

            widget.show({
              kind: "list",
              title: "Groceries",
              items: things.map((name) => ({
                title: name,
              })),
            });
            """,
            of = "list", variant = "10 rows",
        ) { _, _ ->
            val things = listOf(
                "Rice",
                "Lentils",
                "Onions",
                "Tomatoes",
                "Milk",
                "Bread",
                "Eggs",
                "Bananas",
                "Coffee",
                "Soap"
            )
            WidgetSpec.Rows(WidgetBase(title = "Groceries"), things.map { WidgetSpec.Row(it) })
        },
        Widget(
            "list-lead", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            widget.show{
              kind = "list",
              title = "Spent this week",
              lead = {
                value = "3,420",
                unit = "₹",
                label = "In 4 payments",
              },
              items = {
                {
                  title = "Groceries",
                  trailing = "1,240",
                },
                {
                  title = "Fuel",
                  trailing = "1,500",
                },
                {
                  title = "Lunch",
                  trailing = "380",
                },
                {
                  title = "Books",
                  trailing = "300",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Spent this week",
              lead: {
                value: "3,420",
                unit: "₹",
                label: "In 4 payments",
              },
              items: [
                {
                  title: "Groceries",
                  trailing: "1,240",
                },
                {
                  title: "Fuel",
                  trailing: "1,500",
                },
                { title: "Lunch", trailing: "380" },
                { title: "Books", trailing: "300" },
              ],
            });
            """,
            of = "list", variant = "With a lead",
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(title = "Spent this week"),
                listOf(
                    WidgetSpec.Row("Groceries", trailing = "1,240"),
                    WidgetSpec.Row("Fuel", trailing = "1,500"),
                    WidgetSpec.Row("Lunch", trailing = "380"),
                    WidgetSpec.Row("Books", trailing = "300"),
                ),
                lead = WidgetSpec.Lead("3,420", "₹", "In 4 payments"),
            )
        },
        // The guide's example of a row's range, without its comment.
        Widget(
            "list-ranges", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            widget.show{
              kind = "list",
              title = "Tokyo",
              items = {
                {
                  title = "Today",
                  trailing = "22–31°",
                  range = {
                    low = 22,
                    high = 31,
                    value = 27,
                  },
                },
                {
                  title = "Sun",
                  trailing = "21–30°",
                  range = { low = 21, high = 30 },
                },
                {
                  title = "Mon",
                  trailing = "20–27°",
                  range = { low = 20, high = 27 },
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Tokyo",
              items: [
                {
                  title: "Today",
                  trailing: "22–31°",
                  range: {
                    low: 22,
                    high: 31,
                    value: 27,
                  },
                },
                {
                  title: "Sun",
                  trailing: "21–30°",
                  range: { low: 21, high: 30 },
                },
                {
                  title: "Mon",
                  trailing: "20–27°",
                  range: { low: 20, high: 27 },
                },
              ],
            });
            """,
            of = "list", variant = "With ranges",
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(title = "Tokyo"),
                listOf(
                    WidgetSpec.Row(
                        "Today",
                        trailing = "22–31°",
                        range = WidgetSpec.Range(22f, 31f, 27f)
                    ),
                    WidgetSpec.Row("Sun", trailing = "21–30°", range = WidgetSpec.Range(21f, 30f)),
                    WidgetSpec.Row("Mon", trailing = "20–27°", range = WidgetSpec.Range(20f, 27f)),
                ),
            )
        },
        Widget(
            "list-checks", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            -- A tap on a row ticks it for today, or
            -- takes the tick away.
            local today = os.date("%Y-%m-%d")
            if args[1] == "tick" then
              local id = args[2]
              if store.get(id) == today then
                store.set(id, nil)
              else
                store.set(id, today)
              end
            end

            local habits = {
              {
                id = "stretch",
                title = "Stretch",
                icon = "walk",
              },
              {
                id = "read",
                title = "Read 20 pages",
                icon = "book",
              },
              {
                id = "water",
                title = "Water the plants",
                icon = "drop",
              },
            }
            local items = {}
            for i, habit in ipairs(habits) do
              local done = store.get(habit.id) == today
              items[i] = {
                title = habit.title,
                icon = habit.icon,
                color = not done and "warn" or nil,
                done = done,
                tap = { args = "tick " .. habit.id },
              }
            end

            widget.show{
              kind = "list",
              title = "Habits",
              items = items,
            }
            """,
            js = """
            // A tap on a row ticks it for today, or
            // takes the tick away.
            const today = new Date().toDateString();
            if (args[0] === "tick") {
              const id = args[1];
              if (store.get(id) === today) {
                store.set(id, null);
              } else {
                store.set(id, today);
              }
            }

            const habits = [
              {
                id: "stretch",
                title: "Stretch",
                icon: "walk",
              },
              {
                id: "read",
                title: "Read 20 pages",
                icon: "book",
              },
              {
                id: "water",
                title: "Water the plants",
                icon: "drop",
              },
            ];
            const items = habits.map((habit) => {
              const done = store.get(habit.id) === today;
              return {
                title: habit.title,
                icon: habit.icon,
                color: done ? null : "warn",
                done: done,
                tap: { args: "tick " + habit.id },
              };
            });

            widget.show({
              kind: "list",
              title: "Habits",
              items: items,
            });
            """,
            of = "list", variant = "With checkboxes",
        ) { _, _ ->
            // Stretch and Read 20 pages are ticked today.
            WidgetSpec.Rows(
                WidgetBase(title = "Habits"),
                listOf(
                    WidgetSpec.Row("Stretch", icon = "walk", done = true, tap = WidgetTap(args = "tick stretch")),
                    WidgetSpec.Row("Read 20 pages", icon = "book", done = true, tap = WidgetTap(args = "tick read")),
                    WidgetSpec.Row(
                        "Water the plants",
                        icon = "drop",
                        color = ColorRole.WARN,
                        done = false,
                        tap = WidgetTap(args = "tick water")
                    ),
                ),
            )
        },
        Widget(
            "list-badge", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            widget.show{
              kind = "list",
              title = "Inbox",
              badge = "3",
              items = {
                {
                  title = "Plans for Saturday",
                  detail = "Sam · see you at ten?",
                  trailing = "09:12",
                },
                {
                  title = "Your order has shipped",
                  detail = "Shop · arrives Thursday",
                  trailing = "08:40",
                },
                {
                  title = "Book club notes",
                  detail = "Ana · chapter six",
                  trailing = "Mon",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Inbox",
              badge: "3",
              items: [
                {
                  title: "Plans for Saturday",
                  detail: "Sam · see you at ten?",
                  trailing: "09:12",
                },
                {
                  title: "Your order has shipped",
                  detail: "Shop · arrives Thursday",
                  trailing: "08:40",
                },
                {
                  title: "Book club notes",
                  detail: "Ana · chapter six",
                  trailing: "Mon",
                },
              ],
            });
            """,
            of = "list", variant = "With a badge",
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(title = "Inbox", badge = "3"),
                listOf(
                    WidgetSpec.Row("Plans for Saturday", detail = "Sam · see you at ten?", trailing = "09:12"),
                    WidgetSpec.Row("Your order has shipped", detail = "Shop · arrives Thursday", trailing = "08:40"),
                    WidgetSpec.Row("Book club notes", detail = "Ana · chapter six", trailing = "Mon"),
                ),
            )
        },
        // A card's button: the + at the end of its title row ([WidgetBase.button]), with a form.
        Widget(
            "list-button", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            -- The button asks for an item, and the run
            -- it starts gets it in event.values.
            local list = store.get("list")
            list = list and json.decode(list) or {
              "Rice",
              "Milk",
              "Coffee",
            }
            local given = event and event.values
            if args[1] == "add" and given then
              table.insert(list, given.item)
              store.set("list", json.encode(list))
            end

            local items = {}
            for i, name in ipairs(list) do
              items[i] = { title = name }
            end

            widget.show{
              kind = "list",
              title = "Shopping",
              items = items,
              button = {
                icon = "add",
                tap = {
                  args = "add",
                  label = "Add an item",
                  form = {
                    button = "Add",
                    fields = {
                      {
                        name = "item",
                        kind = "text",
                        label = "Item",
                        hint = "Olive oil",
                      },
                    },
                  },
                },
              },
            }
            """,
            js = """
            // The button asks for an item, and the run
            // it starts gets it in event.values.
            const kept = store.get("list");
            const list = kept ? JSON.parse(kept) : [
              "Rice",
              "Milk",
              "Coffee",
            ];
            const given = event && event.values;
            if (args[0] === "add" && given) {
              list.push(given.item);
              store.set("list", JSON.stringify(list));
            }

            widget.show({
              kind: "list",
              title: "Shopping",
              items: list.map((name) => ({
                title: name,
              })),
              button: {
                icon: "add",
                tap: {
                  args: "add",
                  label: "Add an item",
                  form: {
                    button: "Add",
                    fields: [
                      {
                        name: "item",
                        kind: "text",
                        label: "Item",
                        hint: "Olive oil",
                      },
                    ],
                  },
                },
              },
            });
            """,
            of = "list", variant = "With a button",
        ) { _, _ ->
            val form = WidgetForm(
                button = "Add",
                fields = listOf(FormField.Text("item", "Item", hint = "Olive oil"))
            )
            WidgetSpec.Rows(
                WidgetBase(
                    title = "Shopping",
                    button = WidgetButton("add", WidgetTap(args = "add", label = "Add an item", form = form)),
                ),
                listOf("Rice", "Milk", "Coffee").map { WidgetSpec.Row(it) },
            )
        },
        Widget(
            "list-menu", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            -- A long-press on a row shows the row's
            -- menu; anywhere else, the card's.
            local list = store.get("list")
            list = list and json.decode(list) or {
              "How tides work",
              "A better bread crust",
              "Planning a small garden",
            }
            local n = tonumber(args[2])
            if args[1] == "top" and list[n] then
              local title = table.remove(list, n)
              table.insert(list, 1, title)
            elseif args[1] == "remove" and list[n] then
              table.remove(list, n)
            elseif args[1] == "clear" then
              list = {}
            end
            store.set("list", json.encode(list))

            local items = {}
            for i, title in ipairs(list) do
              items[i] = {
                title = title,
                menu = {
                  {
                    label = "Move to the top",
                    args = "top " .. i,
                  },
                  {
                    label = "Remove",
                    args = "remove " .. i,
                    danger = true,
                  },
                },
              }
            end

            widget.show{
              kind = "list",
              title = "Reading list",
              items = items,
              empty = "Nothing to read",
              menu = {
                {
                  label = "Clear the list",
                  args = "clear",
                  danger = true,
                  -- A form with no fields asks first.
                  form = {
                    title = "Clear the list?",
                    button = "Clear",
                  },
                },
              },
            }
            """,
            js = """
            // A long-press on a row shows the row's
            // menu; anywhere else, the card's.
            const kept = store.get("list");
            let list = kept ? JSON.parse(kept) : [
              "How tides work",
              "A better bread crust",
              "Planning a small garden",
            ];
            const n = Number(args[1]) - 1;
            if (args[0] === "top" && list[n]) {
              const [title] = list.splice(n, 1);
              list.unshift(title);
            } else if (args[0] === "remove" && list[n]) {
              list.splice(n, 1);
            } else if (args[0] === "clear") {
              list = [];
            }
            store.set("list", JSON.stringify(list));

            widget.show({
              kind: "list",
              title: "Reading list",
              items: list.map((title, i) => ({
                title: title,
                menu: [
                  {
                    label: "Move to the top",
                    args: "top " + (i + 1),
                  },
                  {
                    label: "Remove",
                    args: "remove " + (i + 1),
                    danger: true,
                  },
                ],
              })),
              empty: "Nothing to read",
              menu: [
                {
                  label: "Clear the list",
                  args: "clear",
                  danger: true,
                  // A form with no fields asks first.
                  form: {
                    title: "Clear the list?",
                    button: "Clear",
                  },
                },
              ],
            });
            """,
            of = "list", variant = "With a menu",
        ) { _, _ ->
            WidgetSpec.Rows(
                WidgetBase(
                    title = "Reading list",
                    menu = listOf(
                        WidgetTap(
                            args = "clear",
                            label = "Clear the list",
                            form = WidgetForm("Clear the list?", "Clear"),
                            danger = true
                        )
                    ),
                ),
                listOf("How tides work", "A better bread crust", "Planning a small garden").mapIndexed { i, title ->
                    WidgetSpec.Row(
                        title,
                        menu = listOf(
                            WidgetTap(args = "top ${i + 1}", label = "Move to the top"),
                            WidgetTap(args = "remove ${i + 1}", label = "Remove", danger = true),
                        )
                    )
                },
                empty = "Nothing to read",
            )
        },
        Widget(
            "list-pictures", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            -- @uses internet
            widget.show{
              kind = "list",
              title = "Calls",
              avatars = true,
              items = {
                {
                  title = "Sam",
                  detail = "Missed · mobile",
                  trailing = "09:12",
                  image = "https://example.com/people/sam.jpg",
                },
                {
                  title = "Ana",
                  detail = "12m · work",
                  trailing = "08:40",
                  image = "https://example.com/people/ana.jpg",
                },
                {
                  title = "Lee",
                  detail = "3m · mobile",
                  trailing = "Mon",
                  image = "https://example.com/people/lee.jpg",
                },
              },
            }
            """,
            js = """
            // @uses internet
            widget.show({
              kind: "list",
              title: "Calls",
              avatars: true,
              items: [
                {
                  title: "Sam",
                  detail: "Missed · mobile",
                  trailing: "09:12",
                  image: "https://example.com/people/sam.jpg",
                },
                {
                  title: "Ana",
                  detail: "12m · work",
                  trailing: "08:40",
                  image: "https://example.com/people/ana.jpg",
                },
                {
                  title: "Lee",
                  detail: "3m · mobile",
                  trailing: "Mon",
                  image: "https://example.com/people/lee.jpg",
                },
              ],
            });
            """,
            of = "list", variant = "With pictures",
        ) { _, _ ->
            // The reference fetches nothing: each row shows its first letter where its picture goes.
            WidgetSpec.Rows(
                WidgetBase(title = "Calls"),
                listOf(
                    WidgetSpec.Row("Sam", detail = "Missed · mobile", trailing = "09:12", image = "https://example.com/people/sam.jpg"),
                    WidgetSpec.Row("Ana", detail = "12m · work", trailing = "08:40", image = "https://example.com/people/ana.jpg"),
                    WidgetSpec.Row("Lee", detail = "3m · mobile", trailing = "Mon", image = "https://example.com/people/lee.jpg"),
                ),
                avatars = true,
            )
        },
        Widget(
            "list-apps", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            widget.show{
              kind = "list",
              title = "Screen time",
              items = {
                {
                  title = "Settings",
                  trailing = "1h 12m",
                  app = "com.android.settings",
                },
                {
                  title = "Files",
                  trailing = "48m",
                  app = "com.android.documentsui",
                },
                {
                  title = "Phone",
                  trailing = "14m",
                  app = "com.android.dialer",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Screen time",
              items: [
                {
                  title: "Settings",
                  trailing: "1h 12m",
                  app: "com.android.settings",
                },
                {
                  title: "Files",
                  trailing: "48m",
                  app: "com.android.documentsui",
                },
                {
                  title: "Phone",
                  trailing: "14m",
                  app: "com.android.dialer",
                },
              ],
            });
            """,
            of = "list", variant = "With apps",
        ) { _, _ ->
            // Each row has its app's icon where a picture goes; an app the phone lacks, its first letter.
            WidgetSpec.Rows(
                WidgetBase(title = "Screen time"),
                listOf(
                    WidgetSpec.Row("Settings", trailing = "1h 12m", app = "com.android.settings"),
                    WidgetSpec.Row("Files", trailing = "48m", app = "com.android.documentsui"),
                    WidgetSpec.Row("Phone", trailing = "14m", app = "com.android.dialer"),
                ),
            )
        },
        Widget(
            "list-empty", WidgetKind.LIST, WidgetSize.S4X2, "List",
            lua = """
            widget.show{
              kind = "list",
              title = "Live cricket",
              icon = "cricket",
              items = {},
              empty = "No live match",
              emptyDetail = "Next: India v Australia · Sat 14:00",
            }
            """,
            js = """
            widget.show({
              kind: "list",
              title: "Live cricket",
              icon: "cricket",
              items: [],
              empty: "No live match",
              emptyDetail: "Next: India v Australia · Sat 14:00",
            });
            """,
            of = "list", variant = "Nothing to show",
        ) { _, _ ->
            // The card's icon, its words, and the smaller line under them.
            WidgetSpec.Rows(
                WidgetBase(title = "Live cricket", icon = "cricket"),
                emptyList(),
                empty = "No live match",
                emptyDetail = "Next: India v Australia · Sat 14:00",
            )
        },
        Widget(
            "progress-bars", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Phone",
              items = {
                {
                  label = "Battery",
                  value = 72,
                  max = 100,
                  text = "72%",
                  color = "good",
                },
                {
                  label = "Storage",
                  value = 96,
                  max = 128,
                  text = "96 / 128 GB",
                  color = "warn",
                },
                {
                  label = "Data",
                  value = 1.4,
                  max = 2,
                  text = "1.4 / 2 GB",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Phone",
              items: [
                {
                  label: "Battery",
                  value: 72,
                  max: 100,
                  text: "72%",
                  color: "good",
                },
                {
                  label: "Storage",
                  value: 96,
                  max: 128,
                  text: "96 / 128 GB",
                  color: "warn",
                },
                {
                  label: "Data",
                  value: 1.4,
                  max: 2,
                  text: "1.4 / 2 GB",
                },
              ],
            });
            """,
            of = "progress", variant = "Bars",
        ) { _, _ ->
            // With bars and no value, the ring's value is 0 of 1: the card draws the bars.
            WidgetSpec.Progress(
                WidgetBase(title = "Phone"), value = 0f, max = 1f,
                items = listOf(
                    WidgetSpec.Bar("Battery", 72f, 100f, "72%", ColorRole.GOOD),
                    WidgetSpec.Bar("Storage", 96f, 128f, "96 / 128 GB", ColorRole.WARN),
                    WidgetSpec.Bar("Data", 1.4f, 2f, "1.4 / 2 GB", null),
                ),
            )
        },
        Widget(
            "progress-gauge", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Outside",
              style = "gauge",
              value = 4,
              min = -10,
              max = 40,
              unit = "°C",
              label = "Cold",
              zones = {
                { from = -10, color = "info" },
                { from = 10, color = "good" },
                { from = 30, color = "bad" },
              },
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Outside",
              style: "gauge",
              value: 4,
              min: -10,
              max: 40,
              unit: "°C",
              label: "Cold",
              zones: [
                { from: -10, color: "info" },
                { from: 10, color: "good" },
                { from: 30, color: "bad" },
              ],
            });
            """,
            of = "progress", variant = "Gauge",
        ) { _, _ ->
            WidgetSpec.Progress(
                WidgetBase(title = "Outside"), value = 4f, max = 40f, label = "Cold",
                style = "gauge", min = -10f, unit = "°C",
                zones = listOf(
                    WidgetSpec.GaugeZone(-10f, ColorRole.INFO),
                    WidgetSpec.GaugeZone(10f, ColorRole.GOOD),
                    WidgetSpec.GaugeZone(30f, ColorRole.BAD),
                ),
            )
        },
        Widget(
            "progress-rings", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Today",
              style = "rings",
              items = {
                {
                  label = "Steps",
                  value = 6240,
                  max = 8000,
                  text = "6,240",
                  color = "accent",
                  moving = true,
                },
                {
                  label = "Water",
                  value = 5,
                  max = 8,
                  text = "5/8",
                  unit = "glasses",
                  color = "link",
                },
                {
                  label = "Sleep",
                  value = 7.2,
                  max = 8,
                  text = "7:10",
                  unit = "h",
                  color = "warn",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Today",
              style: "rings",
              items: [
                {
                  label: "Steps",
                  value: 6240,
                  max: 8000,
                  text: "6,240",
                  color: "accent",
                  moving: true,
                },
                {
                  label: "Water",
                  value: 5,
                  max: 8,
                  text: "5/8",
                  unit: "glasses",
                  color: "link",
                },
                {
                  label: "Sleep",
                  value: 7.2,
                  max: 8,
                  text: "7:10",
                  unit: "h",
                  color: "warn",
                },
              ],
            });
            """,
            of = "progress", variant = "Rings",
        ) { _, _ ->
            // With rings and no value, the value is 0 of 1: the card draws the rings.
            WidgetSpec.Progress(
                WidgetBase(title = "Today"), value = 0f, max = 1f, style = "rings",
                items = listOf(
                    WidgetSpec.Bar("Steps", 6240f, 8000f, "6,240", ColorRole.ACCENT, moving = true),
                    WidgetSpec.Bar("Water", 5f, 8f, "5/8", ColorRole.LINK, unit = "glasses"),
                    WidgetSpec.Bar("Sleep", 7.2f, 8f, "7:10", ColorRole.WARN, unit = "h"),
                ),
            )
        },
        Widget(
            "progress-stages", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Flight to Paris",
              stages = {
                "Check-in",
                "Security",
                "Boarding",
                "Departed",
              },
              stage = 3,
              label = "Gate 23",
              color = "link",
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Flight to Paris",
              stages: [
                "Check-in",
                "Security",
                "Boarding",
                "Departed",
              ],
              stage: 3,
              label: "Gate 23",
              color: "link",
            });
            """,
            of = "progress", variant = "Stages",
        ) { _, _ ->
            WidgetSpec.Progress(
                WidgetBase(title = "Flight to Paris", color = ColorRole.LINK), value = 0f,
                label = "Gate 23",
                stages = listOf("Check-in", "Security", "Boarding", "Departed"),
                stage = 3,
            )
        },
        Widget(
            "progress-details", WidgetKind.PROGRESS, WidgetSize.S2X1, "Progress",
            lua = """
            widget.show{
              kind = "progress",
              title = "Parcel",
              stages = {
                "Ordered",
                "Shipped",
                "Out for delivery",
                "Delivered",
              },
              stage = 3,
              value = 0.5,
              label = "By 6 PM",
              details = {
                "Mon 09:12",
                "Tue 18:40",
                "Today 07:05",
              },
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Parcel",
              stages: [
                "Ordered",
                "Shipped",
                "Out for delivery",
                "Delivered",
              ],
              stage: 3,
              value: 0.5,
              label: "By 6 PM",
              details: [
                "Mon 09:12",
                "Tue 18:40",
                "Today 07:05",
              ],
            });
            """,
            of = "progress", variant = "Stages with details",
        ) { _, _ ->
            // The details show where the stages' names do: 4x2 and larger.
            WidgetSpec.Progress(
                WidgetBase(title = "Parcel"), value = 0.5f,
                label = "By 6 PM",
                stages = listOf("Ordered", "Shipped", "Out for delivery", "Delivered"),
                stage = 3,
                details = listOf("Mon 09:12", "Tue 18:40", "Today 07:05"),
            )
        },
        Widget(
            "water-bar", WidgetKind.PROGRESS, WidgetSize.S2X1, "Water",
            lua = """
            widget.show{
              kind = "progress",
              title = "Water",
              style = "bar",
              value = 5,
              max = 8,
              text = "5 / 8",
              label = "Glasses today",
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Water",
              style: "bar",
              value: 5,
              max: 8,
              text: "5 / 8",
              label: "Glasses today",
            });
            """,
            of = "water", variant = "A bar",
        ) { _, _ ->
            WidgetSpec.Progress(
                WidgetBase(title = "Water"), value = 5f, max = 8f, text = "5 / 8",
                label = "Glasses today", style = "bar",
            )
        },
        Widget(
            "water-ring", WidgetKind.PROGRESS, WidgetSize.S2X1, "Water",
            lua = """
            widget.show{
              kind = "progress",
              title = "Water",
              style = "ring",
              value = 5,
              max = 8,
              text = "5 / 8",
              color = "link",
              moving = true,
            }
            """,
            js = """
            widget.show({
              kind: "progress",
              title: "Water",
              style: "ring",
              value: 5,
              max: 8,
              text: "5 / 8",
              color: "link",
              moving: true,
            });
            """,
            of = "water", variant = "A moving ring",
        ) { _, _ ->
            WidgetSpec.Progress(
                WidgetBase(title = "Water", color = ColorRole.LINK), value = 5f, max = 8f,
                text = "5 / 8", style = "ring", moving = true,
            )
        },
        Widget(
            "chart-line", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            widget.show{
              kind = "chart",
              title = "Sleep",
              style = "line",
              points = {
                7.2, 6.8, 7.5, 6.1, 8, 7.4, 6.9,
                7.8, 7.1, 6.5, 7.9, 8.2, 7, 7.6,
              },
              value = "7.6 h",
              label = "Slept last night",
              labels = { "2 weeks ago", "Today" },
              -- What a screen reader says for the line.
              summary = "6.1 to 8.2 hours a night",
            }
            """,
            js = """
            widget.show({
              kind: "chart",
              title: "Sleep",
              style: "line",
              points: [
                7.2, 6.8, 7.5, 6.1, 8, 7.4, 6.9,
                7.8, 7.1, 6.5, 7.9, 8.2, 7, 7.6,
              ],
              value: "7.6 h",
              label: "Slept last night",
              labels: ["2 weeks ago", "Today"],
              // What a screen reader says for the line.
              summary: "6.1 to 8.2 hours a night",
            });
            """,
            of = "chart", variant = "Line",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Sleep"),
                listOf(
                    7.2f,
                    6.8f,
                    7.5f,
                    6.1f,
                    8f,
                    7.4f,
                    6.9f,
                    7.8f,
                    7.1f,
                    6.5f,
                    7.9f,
                    8.2f,
                    7f,
                    7.6f
                ),
                style = "line",
                value = "7.6 h",
                label = "Slept last night",
                labels = listOf("2 weeks ago", "Today"),
                summary = "6.1 to 8.2 hours a night",
            )
        },
        Widget(
            "chart-dots", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            -- Five weeks of a habit, the oldest day
            -- first: 1 for a day done, 0 for a day
            -- missed.
            local days = "11011111011101110111111011011110111"
            local points = {}
            for i = 1, #days do
              points[i] = tonumber(days:sub(i, i))
            end

            widget.show{
              kind = "chart",
              title = "Exercise",
              style = "dots",
              points = points,
              value = 3,
              label = "Days in a row",
            }
            """,
            js = """
            // Five weeks of a habit, the oldest day
            // first: 1 for a day done, 0 for a day
            // missed.
            const days = "11011111011101110111111011011110111";

            widget.show({
              kind: "chart",
              title: "Exercise",
              style: "dots",
              points: [...days].map(Number),
              value: 3,
              label: "Days in a row",
            });
            """,
            of = "chart", variant = "Dots",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Exercise"),
                "11011111011101110111111011011110111".map { if (it == '1') 1f else 0f },
                style = "dots",
                value = "3",
                label = "Days in a row",
            )
        },
        Widget(
            "chart-scale", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            widget.show{
              kind = "chart",
              title = "Bedroom",
              note = "Window open",
              points = {
                21, 21.5, 22, 22.5, 23,
                22.5, 22, 21.5, 21,
              },
              min = 15,
              max = 30,
              value = "21°",
              label = "Over the day",
            }
            """,
            js = """
            widget.show({
              kind: "chart",
              title: "Bedroom",
              note: "Window open",
              points: [
                21, 21.5, 22, 22.5, 23,
                22.5, 22, 21.5, 21,
              ],
              min: 15,
              max: 30,
              value: "21°",
              label: "Over the day",
            });
            """,
            of = "chart", variant = "On a scale",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Bedroom", note = "Window open"),
                listOf(21f, 21.5f, 22f, 22.5f, 23f, 22.5f, 22f, 21.5f, 21f),
                min = 15f,
                max = 30f,
                value = "21°",
                label = "Over the day",
            )
        },
        Widget(
            "chart-goal", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            widget.show{
              kind = "chart",
              title = "Spending",
              points = {
                0, 40, 95, 120, 610, 640, 690,
                720, 760, 830, 870, 905, 960, 1010,
                1060, 1100, 1150, 1240,
              },
              value = "1,240",
              label = "Spent in November",
              goal = { value = 1500, label = "Budget" },
              marks = {
                { at = 5, label = "Rent" },
                { at = 15, label = "Trip" },
              },
            }
            """,
            js = """
            widget.show({
              kind: "chart",
              title: "Spending",
              points: [
                0, 40, 95, 120, 610, 640, 690,
                720, 760, 830, 870, 905, 960, 1010,
                1060, 1100, 1150, 1240,
              ],
              value: "1,240",
              label: "Spent in November",
              goal: { value: 1500, label: "Budget" },
              marks: [
                { at: 5, label: "Rent" },
                { at: 15, label: "Trip" },
              ],
            });
            """,
            of = "chart", variant = "Goal and marks",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Spending"),
                listOf(
                    0f, 40f, 95f, 120f, 610f, 640f, 690f,
                    720f, 760f, 830f, 870f, 905f, 960f, 1010f,
                    1060f, 1100f, 1150f, 1240f,
                ),
                value = "1,240",
                label = "Spent in November",
                marks = listOf(WidgetSpec.ChartMark(5, "Rent"), WidgetSpec.ChartMark(15, "Trip")),
                goal = WidgetSpec.ChartGoal(1500f, "Budget"),
            )
        },
        Widget(
            "chart-series", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            widget.show{
              kind = "chart",
              title = "Steps",
              value = "8,210",
              label = "Steps today",
              labels = { "Mon", "Sun" },
              series = {
                {
                  label = "This week",
                  points = {
                    6100, 7400, 5200, 9100,
                    8800, 4300, 8210,
                  },
                },
                {
                  label = "Last week",
                  color = "info",
                  points = {
                    5800, 6900, 7000, 6400,
                    9600, 5100, 7700,
                  },
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "chart",
              title: "Steps",
              value: "8,210",
              label: "Steps today",
              labels: ["Mon", "Sun"],
              series: [
                {
                  label: "This week",
                  points: [
                    6100, 7400, 5200, 9100,
                    8800, 4300, 8210,
                  ],
                },
                {
                  label: "Last week",
                  color: "info",
                  points: [
                    5800, 6900, 7000, 6400,
                    9600, 5100, 7700,
                  ],
                },
              ],
            });
            """,
            of = "chart", variant = "Two series",
        ) { _, _ ->
            val thisWeek = listOf(6100f, 7400f, 5200f, 9100f, 8800f, 4300f, 8210f)
            WidgetSpec.Chart(
                WidgetBase(title = "Steps"),
                thisWeek,
                value = "8,210",
                label = "Steps today",
                labels = listOf("Mon", "Sun"),
                series = listOf(
                    WidgetSpec.ChartSeries(thisWeek, "This week"),
                    WidgetSpec.ChartSeries(listOf(5800f, 6900f, 7000f, 6400f, 9600f, 5100f, 7700f), "Last week", ColorRole.INFO),
                ),
            )
        },
        Widget(
            "chart-zones", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            -- A mood a day in November, from 1
            -- (awful) to 5 (great); 0 is a day
            -- with none. Each dot takes the color
            -- of its zone, a role of the theme.
            local days = "345503442105543345534250443354"
            local points = {}
            for i = 1, #days do
              points[i] = tonumber(days:sub(i, i))
            end

            widget.show{
              kind = "chart",
              title = "Mood",
              style = "dots",
              points = points,
              last = "2026-11-30",
              min = 1,
              max = 5,
              zones = {
                { from = 1, color = "bad" },
                { from = 2, color = "warn" },
                { from = 3, color = "muted" },
                { from = 4, color = "text" },
                { from = 5, color = "good" },
              },
              label = "November",
            }
            """,
            js = """
            // A mood a day in November, from 1
            // (awful) to 5 (great); 0 is a day
            // with none. Each dot takes the color
            // of its zone, a role of the theme.
            const days = "345503442105543345534250443354";

            widget.show({
              kind: "chart",
              title: "Mood",
              style: "dots",
              points: [...days].map(Number),
              last: "2026-11-30",
              min: 1,
              max: 5,
              zones: [
                { from: 1, color: "bad" },
                { from: 2, color: "warn" },
                { from: 3, color: "muted" },
                { from: 4, color: "text" },
                { from: 5, color: "good" },
              ],
              label: "November",
            });
            """,
            of = "chart", variant = "Zones",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Mood"),
                "345503442105543345534250443354".map { it.digitToInt().toFloat() },
                style = "dots",
                min = 1f,
                max = 5f,
                label = "November",
                zones = listOf(
                    WidgetSpec.GaugeZone(1f, ColorRole.BAD),
                    WidgetSpec.GaugeZone(2f, ColorRole.WARN),
                    WidgetSpec.GaugeZone(3f, ColorRole.MUTED),
                    WidgetSpec.GaugeZone(4f, ColorRole.TEXT),
                    WidgetSpec.GaugeZone(5f, ColorRole.GOOD),
                ),
                last = "2026-11-30",
            )
        },
        Widget(
            "chart-words", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            -- Minutes a day this week, Monday first,
            -- with a name and words for each day.
            -- Until there are two, the card says its
            -- empty words in the plot's place.
            widget.show{
              kind = "chart",
              title = "Screen time",
              style = "bars",
              points = { 192, 245, 131, 312, 208, 96, 221 },
              min = 0,
              value = "3h 41m",
              label = "Today",
              labels = {
                "Mon", "Tue", "Wed", "Thu",
                "Fri", "Sat", "Sun",
              },
              texts = {
                "3h 12m", "4h 5m", "2h 11m", "5h 12m",
                "3h 28m", "1h 36m", "3h 41m",
              },
              empty = "The bars start tomorrow",
            }
            """,
            js = """
            // Minutes a day this week, Monday first,
            // with a name and words for each day.
            // Until there are two, the card says its
            // empty words in the plot's place.
            widget.show({
              kind: "chart",
              title: "Screen time",
              style: "bars",
              points: [192, 245, 131, 312, 208, 96, 221],
              min: 0,
              value: "3h 41m",
              label: "Today",
              labels: [
                "Mon", "Tue", "Wed", "Thu",
                "Fri", "Sat", "Sun",
              ],
              texts: [
                "3h 12m", "4h 5m", "2h 11m", "5h 12m",
                "3h 28m", "1h 36m", "3h 41m",
              ],
              empty: "The bars start tomorrow",
            });
            """,
            of = "chart", variant = "Names and words",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Screen time"),
                listOf(192f, 245f, 131f, 312f, 208f, 96f, 221f),
                style = "bars",
                min = 0f,
                value = "3h 41m",
                label = "Today",
                labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
                texts = listOf("3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m"),
                empty = "The bars start tomorrow",
            )
        },
        Widget(
            "chart-highlight", WidgetKind.CHART, WidgetSize.S2X2, "Chart",
            lua = """
            -- Minutes in each part of a day, from
            -- midnight. The last one isn't the news,
            -- so only the marked bar stands out.
            widget.show{
              kind = "chart",
              title = "Through the day",
              style = "bars",
              points = { 2, 1, 18, 25, 21, 34, 48, 12 },
              min = 0,
              highlight = false,
              marks = {
                { at = 7, label = "48 min" },
              },
              labels = { "00:00", "24:00" },
            }
            """,
            js = """
            // Minutes in each part of a day, from
            // midnight. The last one isn't the news,
            // so only the marked bar stands out.
            widget.show({
              kind: "chart",
              title: "Through the day",
              style: "bars",
              points: [2, 1, 18, 25, 21, 34, 48, 12],
              min: 0,
              highlight: false,
              marks: [
                { at: 7, label: "48 min" },
              ],
              labels: ["00:00", "24:00"],
            });
            """,
            of = "chart", variant = "One bar stands out",
        ) { _, _ ->
            WidgetSpec.Chart(
                WidgetBase(title = "Through the day"),
                listOf(2f, 1f, 18f, 25f, 21f, 34f, 48f, 12f),
                style = "bars",
                min = 0f,
                labels = listOf("00:00", "24:00"),
                marks = listOf(WidgetSpec.ChartMark(7, "48 min")),
                highlight = false,
            )
        },
        Widget(
            "countdown-clock", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            -- Three hours from now, on the hour.
            local t = os.date("*t")

            widget.show{
              kind = "countdown",
              title = "Train to Porto",
              label = "From platform 4",
              style = "clock",
              to = os.time({
                year = t.year,
                month = t.month,
                day = t.day,
                hour = t.hour + 3,
              }),
            }
            """,
            js = """
            // Three hours from now, on the hour.
            const t = new Date();

            widget.show({
              kind: "countdown",
              title: "Train to Porto",
              label: "From platform 4",
              style: "clock",
              to: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate(),
                t.getHours() + 3,
              ).getTime() / 1000,
            });
            """,
            of = "countdown", variant = "Near, as a clock",
        ) { now, zone ->
            val to = java.time.Instant.ofEpochSecond(now).atZone(zone).truncatedTo(ChronoUnit.HOURS)
                .plusHours(3).toEpochSecond()
            WidgetSpec.Countdown(
                WidgetBase(title = "Train to Porto"),
                to = to,
                label = "From platform 4",
                style = "clock"
            )
        },
        Widget(
            "countdown-since", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            -- An hour before this hour.
            local start = os.time() // 3600 * 3600 - 3600

            widget.show{
              kind = "countdown",
              title = "Client work",
              label = "On this task",
              style = "clock",
              since = start,
            }
            """,
            js = """
            // An hour before this hour.
            const start = Math.floor(Date.now() / 3600000) * 3600 - 3600;

            widget.show({
              kind: "countdown",
              title: "Client work",
              label: "On this task",
              style: "clock",
              since: start,
            });
            """,
            of = "countdown", variant = "Counting up",
        ) { now, _ ->
            WidgetSpec.Countdown(
                WidgetBase(title = "Client work"),
                to = now / 3600 * 3600 - 3600,
                label = "On this task",
                style = "clock",
                up = true,
            )
        },
        Widget(
            "countdown-dots", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            -- 26 days to go, from a trip booked
            -- 14 days ago: a dot a day.
            local t = os.date("*t")

            widget.show{
              kind = "countdown",
              title = "Paris",
              label = "A dot a day",
              style = "dots",
              from = os.time({
                year = t.year,
                month = t.month,
                day = t.day - 14,
                hour = 0,
              }),
              to = os.time({
                year = t.year,
                month = t.month,
                day = t.day + 26,
                hour = 0,
              }),
            }
            """,
            js = """
            // 26 days to go, from a trip booked
            // 14 days ago: a dot a day.
            const t = new Date();

            widget.show({
              kind: "countdown",
              title: "Paris",
              label: "A dot a day",
              style: "dots",
              from: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate() - 14,
              ).getTime() / 1000,
              to: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate() + 26,
              ).getTime() / 1000,
            });
            """,
            of = "countdown", variant = "A dot a day",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Countdown(
                WidgetBase(title = "Paris"),
                to = today.plusDays(26).atStartOfDay(zone).toEpochSecond(),
                from = today.minusDays(14).atStartOfDay(zone).toEpochSecond(),
                label = "A dot a day",
                style = "dots"
            )
        },
        Widget(
            "countdown-page", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            local t = os.date("*t")

            widget.show{
              kind = "countdown",
              title = "Goa trip",
              style = "page",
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
              style: "page",
              to: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate() + 26,
              ).getTime() / 1000,
            });
            """,
            of = "countdown", variant = "A calendar page",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Countdown(
                WidgetBase(title = "Goa trip"),
                to = today.plusDays(26).atStartOfDay(zone).toEpochSecond(),
                style = "page"
            )
        },
        Widget(
            "countdown-reached", WidgetKind.COUNTDOWN, WidgetSize.S2X1, "Countdown",
            lua = """
            -- Midnight today: the moment has
            -- passed, so the card shows reached.
            local t = os.date("*t")

            widget.show{
              kind = "countdown",
              title = "Results",
              style = "days",
              reached = "Out today",
              to = os.time({
                year = t.year,
                month = t.month,
                day = t.day,
                hour = 0,
              }),
            }
            """,
            js = """
            // Midnight today: the moment has
            // passed, so the card shows reached.
            const t = new Date();

            widget.show({
              kind: "countdown",
              title: "Results",
              style: "days",
              reached: "Out today",
              to: new Date(
                t.getFullYear(),
                t.getMonth(),
                t.getDate(),
              ).getTime() / 1000,
            });
            """,
            of = "countdown", variant = "On the day",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            WidgetSpec.Countdown(
                WidgetBase(title = "Results"),
                to = today.atStartOfDay(zone).toEpochSecond(),
                style = "days",
                reached = "Out today"
            )
        },
        Widget(
            "buttons-1", WidgetKind.BUTTONS, WidgetSize.S4X1, "Buttons",
            lua = """
            -- A tap counts a coffee for today.
            local today = os.date("%Y-%m-%d")
            local n = tonumber(store.get(today)) or 0
            if args[1] == "coffee" then
              n = n + 1
              store.set(today, tostring(n))
            end

            widget.show{
              kind = "buttons",
              items = {
                {
                  label = "Log a coffee",
                  icon = "coffee",
                  value = n .. " today",
                  tap = { args = "coffee" },
                },
              },
            }
            """,
            js = """
            // A tap counts a coffee for today.
            const today = new Date().toDateString();
            let n = Number(store.get(today));
            if (args[0] === "coffee") {
              n += 1;
              store.set(today, String(n));
            }

            widget.show({
              kind: "buttons",
              items: [
                {
                  label: "Log a coffee",
                  icon: "coffee",
                  value: n + " today",
                  tap: { args: "coffee" },
                },
              ],
            });
            """,
            of = "buttons", variant = "1 button",
        ) { _, _ ->
            // Two coffees so far today.
            WidgetSpec.Buttons(
                WidgetBase(),
                listOf(
                    WidgetSpec.Button(
                        "Log a coffee",
                        WidgetTap(args = "coffee"),
                        icon = "coffee",
                        value = "2 today"
                    )
                )
            )
        },
        Widget(
            "buttons-8", WidgetKind.BUTTONS, WidgetSize.S4X1, "Buttons",
            lua = """
            -- A timer for each length: the most a
            -- buttons widget has. The plugin needs
            -- @uses schedule and @notify.
            if event and event.name == "schedule" then
              notify("Timer", "Time is up")
            elseif args[1] == "timer" then
              local minutes = tonumber(args[2])
              schedule.at(os.time() + minutes * 60)
            end

            local items = {}
            for i, m in ipairs({
              1, 2, 3, 5, 10, 15, 20, 30,
            }) do
              items[i] = {
                label = m .. "m",
                tap = { args = "timer " .. m },
              }
            end

            widget.show{
              kind = "buttons",
              title = "Timer",
              items = items,
            }
            """,
            js = """
            // A timer for each length: the most a
            // buttons widget has. The plugin needs
            // @uses schedule and @notify.
            if (event && event.name === "schedule") {
              notify("Timer", "Time is up");
            } else if (args[0] === "timer") {
              const minutes = Number(args[1]);
              schedule.at(
                Date.now() / 1000 + minutes * 60,
              );
            }

            const items = [
              1, 2, 3, 5, 10, 15, 20, 30,
            ].map((m) => ({
              label: m + "m",
              tap: { args: "timer " + m },
            }));

            widget.show({
              kind: "buttons",
              title: "Timer",
              items: items,
            });
            """,
            of = "buttons", variant = "8 buttons",
        ) { _, _ ->
            WidgetSpec.Buttons(
                WidgetBase(title = "Timer"),
                listOf(1, 2, 3, 5, 10, 15, 20, 30).map {
                    WidgetSpec.Button(
                        "${it}m",
                        WidgetTap(args = "timer $it")
                    )
                })
        },
        Widget(
            "buttons-value", WidgetKind.BUTTONS, WidgetSize.S4X1, "Buttons",
            lua = """
            -- A tap changes the temperature by 1. One on
            -- the room sets it back to 21.
            local temp = tonumber(store.get("temp")) or 21
            if args[1] == "colder" then
              temp = temp - 1
            elseif args[1] == "warmer" then
              temp = temp + 1
            elseif args[1] == "room" then
              temp = 21
            end
            store.set("temp", tostring(temp))

            widget.show{
              kind = "buttons",
              title = "Heating",
              items = {
                {
                  label = "Colder",
                  icon = "down",
                  tap = { args = "colder" },
                },
                {
                  label = "Living room",
                  icon = "temp",
                  value = temp .. "°",
                  tap = { args = "room" },
                },
                {
                  label = "Warmer",
                  icon = "up",
                  tap = { args = "warmer" },
                },
              },
            }
            """,
            js = """
            // A tap changes the temperature by 1. One on
            // the room sets it back to 21.
            let temp = Number(store.get("temp") ?? 21);
            if (args[0] === "colder") {
              temp -= 1;
            } else if (args[0] === "warmer") {
              temp += 1;
            } else if (args[0] === "room") {
              temp = 21;
            }
            store.set("temp", String(temp));

            widget.show({
              kind: "buttons",
              title: "Heating",
              items: [
                {
                  label: "Colder",
                  icon: "down",
                  tap: { args: "colder" },
                },
                {
                  label: "Living room",
                  icon: "temp",
                  value: temp + "°",
                  tap: { args: "room" },
                },
                {
                  label: "Warmer",
                  icon: "up",
                  tap: { args: "warmer" },
                },
              ],
            });
            """,
            of = "buttons", variant = "With a value",
        ) { _, _ ->
            WidgetSpec.Buttons(
                WidgetBase(title = "Heating"),
                listOf(
                    WidgetSpec.Button("Colder", WidgetTap(args = "colder"), icon = "down"),
                    WidgetSpec.Button("Living room", WidgetTap(args = "room"), icon = "temp", value = "21°"),
                    WidgetSpec.Button("Warmer", WidgetTap(args = "warmer"), icon = "up"),
                ),
            )
        },
        Widget(
            "toggles-2", WidgetKind.TOGGLES, WidgetSize.S4X1, "Toggles",
            lua = """
            -- Each switch is a setting in the
            -- plugin's store: a tap flips it.
            if event and event.name == "action" then
              store.set(
                args[1],
                store.get(args[1]) == "on" and "off"
                  or "on"
              )
            end

            widget.show{
              kind = "toggles",
              title = "Reminders",
              items = {
                {
                  label = "Morning",
                  on = store.get("Morning") == "on",
                  tap = { args = "Morning" },
                },
                {
                  label = "Evening",
                  on = store.get("Evening") == "on",
                  tap = { args = "Evening" },
                },
              },
            }
            """,
            js = """
            // Each switch is a setting in the
            // plugin's store: a tap flips it.
            if (event && event.name === "action") {
              store.set(
                args[0],
                store.get(args[0]) === "on"
                  ? "off"
                  : "on",
              );
            }

            widget.show({
              kind: "toggles",
              title: "Reminders",
              items: [
                {
                  label: "Morning",
                  on: store.get("Morning") === "on",
                  tap: { args: "Morning" },
                },
                {
                  label: "Evening",
                  on: store.get("Evening") === "on",
                  tap: { args: "Evening" },
                },
              ],
            });
            """,
            of = "toggles", variant = "2 switches",
        ) { _, _ ->
            // Morning is on, Evening off. A switch counts as old after a minute when the code gives no staleAfter.
            WidgetSpec.Toggles(
                WidgetBase(title = "Reminders", staleAfter = 60),
                listOf(
                    WidgetSpec.Toggle("Morning", on = true, tap = WidgetTap(args = "Morning")),
                    WidgetSpec.Toggle("Evening", on = false, tap = WidgetTap(args = "Evening")),
                ),
            )
        },
        Widget(
            "toggles-4", WidgetKind.TOGGLES, WidgetSize.S4X1, "Toggles",
            lua = """
            -- Each switch is a setting in the
            -- plugin's store: a tap flips it.
            if event and event.name == "action" then
              store.set(
                args[1],
                store.get(args[1]) == "on" and "off"
                  or "on"
              )
            end
            local items = {}
            for i, name in ipairs({
              "Morning",
              "Noon",
              "Evening",
              "Night",
            }) do
              items[i] = {
                label = name,
                on = store.get(name) == "on",
                tap = { args = name },
              }
            end

            widget.show{
              kind = "toggles",
              title = "Reminders",
              items = items,
            }
            """,
            js = """
            // Each switch is a setting in the
            // plugin's store: a tap flips it.
            if (event && event.name === "action") {
              store.set(
                args[0],
                store.get(args[0]) === "on"
                  ? "off"
                  : "on",
              );
            }
            const items = [
              "Morning",
              "Noon",
              "Evening",
              "Night",
            ].map((name) => ({
              label: name,
              on: store.get(name) === "on",
              tap: { args: name },
            }));

            widget.show({
              kind: "toggles",
              title: "Reminders",
              items: items,
            });
            """,
            of = "toggles", variant = "4 switches",
        ) { _, _ ->
            // Morning and Evening are on.
            val on = setOf("Morning", "Evening")
            WidgetSpec.Toggles(
                WidgetBase(title = "Reminders", staleAfter = 60),
                listOf("Morning", "Noon", "Evening", "Night").map {
                    WidgetSpec.Toggle(
                        it,
                        on = it in on,
                        tap = WidgetTap(args = it)
                    )
                },
            )
        },
        Widget(
            "toggles-icons", WidgetKind.TOGGLES, WidgetSize.S4X1, "Toggles",
            lua = """
            -- Each switch is a setting in the
            -- plugin's store: a tap flips it.
            if event and event.name == "action" then
              store.set(
                args[1],
                store.get(args[1]) == "on" and "off"
                  or "on"
              )
            end

            widget.show{
              kind = "toggles",
              title = "Lights",
              items = {
                {
                  label = "Porch",
                  icon = "torch",
                  on = store.get("Porch") == "on",
                  tap = { args = "Porch" },
                },
                {
                  label = "Garden",
                  icon = "leaf",
                  on = store.get("Garden") == "on",
                  tap = { args = "Garden" },
                },
              },
            }
            """,
            js = """
            // Each switch is a setting in the
            // plugin's store: a tap flips it.
            if (event && event.name === "action") {
              store.set(
                args[0],
                store.get(args[0]) === "on"
                  ? "off"
                  : "on",
              );
            }

            widget.show({
              kind: "toggles",
              title: "Lights",
              items: [
                {
                  label: "Porch",
                  icon: "torch",
                  on: store.get("Porch") === "on",
                  tap: { args: "Porch" },
                },
                {
                  label: "Garden",
                  icon: "leaf",
                  on: store.get("Garden") === "on",
                  tap: { args: "Garden" },
                },
              ],
            });
            """,
            of = "toggles", variant = "With icons",
        ) { _, _ ->
            // The porch light is on.
            WidgetSpec.Toggles(
                WidgetBase(title = "Lights", staleAfter = 60),
                listOf(
                    WidgetSpec.Toggle("Porch", on = true, tap = WidgetTap(args = "Porch"), icon = "torch"),
                    WidgetSpec.Toggle("Garden", on = false, tap = WidgetTap(args = "Garden"), icon = "leaf"),
                ),
            )
        },
        Widget(
            "toggles-values", WidgetKind.TOGGLES, WidgetSize.S4X1, "Toggles",
            lua = """
            -- Each switch is a setting in the
            -- plugin's store: a tap flips it.
            if event and event.name == "action" then
              store.set(
                args[1],
                store.get(args[1]) == "on" and "off"
                  or "on"
              )
            end

            widget.show{
              kind = "toggles",
              title = "Home",
              items = {
                {
                  label = "Heating",
                  icon = "temp",
                  value = "21°",
                  on = store.get("Heating") == "on",
                  tap = { args = "Heating" },
                },
                {
                  label = "Fan",
                  icon = "wind",
                  on = store.get("Fan") == "on",
                  tap = { args = "Fan" },
                },
              },
            }
            """,
            js = """
            // Each switch is a setting in the
            // plugin's store: a tap flips it.
            if (event && event.name === "action") {
              store.set(
                args[0],
                store.get(args[0]) === "on"
                  ? "off"
                  : "on",
              );
            }

            widget.show({
              kind: "toggles",
              title: "Home",
              items: [
                {
                  label: "Heating",
                  icon: "temp",
                  value: "21°",
                  on: store.get("Heating") === "on",
                  tap: { args: "Heating" },
                },
                {
                  label: "Fan",
                  icon: "wind",
                  on: store.get("Fan") === "on",
                  tap: { args: "Fan" },
                },
              ],
            });
            """,
            of = "toggles", variant = "With a value",
        ) { _, _ ->
            // The heating is on: its switch says 21° in place of On. The fan is off and says Off.
            WidgetSpec.Toggles(
                WidgetBase(title = "Home", staleAfter = 60),
                listOf(
                    WidgetSpec.Toggle(
                        "Heating", on = true, tap = WidgetTap(args = "Heating"), icon = "temp", value = "21°"
                    ),
                    WidgetSpec.Toggle("Fan", on = false, tap = WidgetTap(args = "Fan"), icon = "wind"),
                ),
            )
        },
        Widget(
            "clock-4", WidgetKind.CLOCK, WidgetSize.S2X1, "Clock",
            lua = """
            widget.show{
              kind = "clock",
              title = "Team",
              staleAfter = 604800,
              zones = {
                {
                  zone = "Asia/Tokyo",
                  label = "Tokyo",
                },
                { zone = "Europe/London" },
                { zone = "America/New_York" },
                { zone = "Africa/Nairobi" },
              },
            }
            """,
            js = """
            widget.show({
              kind: "clock",
              title: "Team",
              staleAfter: 604800,
              zones: [
                {
                  zone: "Asia/Tokyo",
                  label: "Tokyo",
                },
                { zone: "Europe/London" },
                { zone: "America/New_York" },
                { zone: "Africa/Nairobi" },
              ],
            });
            """,
            of = "clock", variant = "4 places",
        ) { _, _ ->
            WidgetSpec.Clock(
                WidgetBase(title = "Team", staleAfter = 604800),
                listOf(
                    WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                    WidgetSpec.Zone("Europe/London"),
                    WidgetSpec.Zone("America/New_York"),
                    WidgetSpec.Zone("Africa/Nairobi")
                ),
            )
        },
        Widget(
            "clock-seconds", WidgetKind.CLOCK, WidgetSize.S2X1, "Clock",
            lua = """
            widget.show{
              kind = "clock",
              title = "Tokyo",
              staleAfter = 604800,
              seconds = true,
              zones = {
                { zone = "Asia/Tokyo" },
              },
            }
            """,
            js = """
            widget.show({
              kind: "clock",
              title: "Tokyo",
              staleAfter: 604800,
              seconds: true,
              zones: [
                { zone: "Asia/Tokyo" },
              ],
            });
            """,
            of = "clock", variant = "With seconds",
        ) { _, _ ->
            WidgetSpec.Clock(
                WidgetBase(title = "Tokyo", staleAfter = 604800),
                listOf(WidgetSpec.Zone("Asia/Tokyo")),
                seconds = true,
            )
        },
        Widget(
            "agenda-empty", WidgetKind.AGENDA, WidgetSize.S4X2, "Agenda",
            lua = """
            widget.show{
              kind = "agenda",
              title = "Plans",
              empty = "Nothing planned",
              events = {},
            }
            """,
            js = """
            widget.show({
              kind: "agenda",
              title: "Plans",
              empty: "Nothing planned",
              events: [],
            });
            """,
            of = "agenda", variant = "Nothing planned",
        ) { _, _ ->
            WidgetSpec.Agenda(
                WidgetBase(title = "Plans"),
                emptyList(),
                empty = "Nothing planned"
            )
        },
        Widget(
            "agenda-week", WidgetKind.AGENDA, WidgetSize.S4X2, "Agenda",
            lua = """
            -- @uses internet
            local t = os.date("*t")

            -- A time on the day `day` days from
            -- today.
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
              title = "This week",
              days = 4,
              events = {
                {
                  title = "Dentist",
                  starts = at(1, 9, 30),
                  ends = at(1, 10),
                  where = "Main Street",
                  menu = {
                    {
                      label = "Open the booking",
                      url = "https://example.com/booking",
                    },
                  },
                },
                {
                  title = "Team lunch",
                  starts = at(1, 13),
                  ends = at(1, 14),
                },
                {
                  title = "Gym",
                  starts = at(2, 7),
                  ends = at(2, 8),
                  color = "good",
                },
                {
                  title = "Call with Lee",
                  starts = at(2, 18),
                },
                {
                  title = "Mira's birthday",
                  starts = at(3, 0),
                  allDay = true,
                  color = "accent",
                },
                {
                  title = "Flight to Delhi",
                  starts = at(3, 21, 15),
                  where = "Terminal 2",
                  color = "warn",
                },
              },
            }
            """,
            js = """
            // @uses internet
            const t = new Date();

            // A time on the day `day` days from
            // today.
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
              title: "This week",
              days: 4,
              events: [
                {
                  title: "Dentist",
                  starts: at(1, 9, 30),
                  ends: at(1, 10),
                  where: "Main Street",
                  menu: [
                    {
                      label: "Open the booking",
                      url: "https://example.com/booking",
                    },
                  ],
                },
                {
                  title: "Team lunch",
                  starts: at(1, 13),
                  ends: at(1, 14),
                },
                {
                  title: "Gym",
                  starts: at(2, 7),
                  ends: at(2, 8),
                  color: "good",
                },
                {
                  title: "Call with Lee",
                  starts: at(2, 18),
                },
                {
                  title: "Mira's birthday",
                  starts: at(3, 0),
                  allDay: true,
                  color: "accent",
                },
                {
                  title: "Flight to Delhi",
                  starts: at(3, 21, 15),
                  where: "Terminal 2",
                  color: "warn",
                },
              ],
            });
            """,
            of = "agenda", variant = "A busy week",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            fun at(day: Long, hour: Int, min: Int = 0) =
                today.plusDays(day).atTime(hour, min).atZone(zone).toEpochSecond()
            WidgetSpec.Agenda(
                WidgetBase(title = "This week"),
                listOf(
                    WidgetSpec.Event(
                        "Dentist",
                        at(1, 9, 30),
                        ends = at(1, 10),
                        where = "Main Street",
                        menu = listOf(WidgetTap(url = "https://example.com/booking", label = "Open the booking"))
                    ),
                    WidgetSpec.Event("Team lunch", at(1, 13), ends = at(1, 14)),
                    WidgetSpec.Event("Gym", at(2, 7), ends = at(2, 8), color = ColorRole.GOOD),
                    WidgetSpec.Event("Call with Lee", at(2, 18)),
                    WidgetSpec.Event(
                        "Mira's birthday",
                        at(3, 0),
                        allDay = true,
                        color = ColorRole.ACCENT
                    ),
                    WidgetSpec.Event(
                        "Flight to Delhi",
                        at(3, 21, 15),
                        where = "Terminal 2",
                        color = ColorRole.WARN
                    ),
                ),
                days = 4,
            )
        },
        Widget(
            "agenda-calendar", WidgetKind.AGENDA, WidgetSize.S4X2, "Agenda",
            lua = """
            -- The plugin needs @uses calendar.
            widget.show{
              kind = "agenda",
              title = "Next 3 days",
              days = 3,
              empty = "Nothing planned",
              events = calendar.events(3),
            }
            """,
            js = """
            // The plugin needs @uses calendar.
            widget.show({
              kind: "agenda",
              title: "Next 3 days",
              days: 3,
              empty: "Nothing planned",
              events: calendar.events(3),
            });
            """,
            of = "agenda", variant = "From your calendar",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            fun at(day: Long, hour: Int) = today.plusDays(day).atTime(hour, 0).atZone(zone).toEpochSecond()
            WidgetSpec.Agenda(
                WidgetBase(title = "Next 3 days"),
                listOf(
                    WidgetSpec.Event("Team lunch", at(1, 13), ends = at(1, 14)),
                    WidgetSpec.Event("Mira's birthday", at(2, 0), ends = at(3, 0), allDay = true),
                    WidgetSpec.Event("Call with Lee", at(2, 18), ends = at(2, 19)),
                ),
                days = 3,
                empty = "Nothing planned",
            )
        },
        Widget(
            "image-whole", WidgetKind.IMAGE, WidgetSize.S4X2, "xkcd",
            lua = """
            -- @uses internet
            -- The latest xkcd comic. "fit" shows all of
            -- it, where a card without it crops.
            local res = http.cached(
              "https://xkcd.com/info.0.json",
              3600
            )
            if not res.ok then
              error("HTTP " .. res.status)
            end
            local comic = json.decode(res.body)

            widget.show{
              kind = "image",
              image = comic.img,
              alt = comic.alt,
              caption = comic.safe_title,
              fit = "fit",
              tap = {
                url = "https://xkcd.com/",
                label = "open the comic",
              },
            }
            """,
            js = """
            // @uses internet
            // The latest xkcd comic. "fit" shows all of
            // it, where a card without it crops.
            const res = await http.cached(
              "https://xkcd.com/info.0.json",
              3600,
            );
            if (!res.ok) {
              throw new Error("HTTP " + res.status);
            }
            const comic = JSON.parse(res.body);

            widget.show({
              kind: "image",
              image: comic.img,
              alt: comic.alt,
              caption: comic.safe_title,
              fit: "fit",
              tap: {
                url: "https://xkcd.com/",
                label: "open the comic",
              },
            });
            """,
            of = "image", variant = "The whole picture",
        ) { _, _ ->
            WidgetSpec.Image(
                WidgetBase(tap = WidgetTap(url = "https://xkcd.com/", label = "open the comic")),
                image = "https://imgs.xkcd.com/comics/exploits_of_a_mom.png",
                alt = "A phone call from the school",
                caption = "Exploits of a Mom",
                fit = "fit",
            )
        },
        Widget(
            "versus-chess", WidgetKind.VERSUS, WidgetSize.S2X2, "Match",
            lua = """
            widget.show{
              kind = "versus",
              title = "Blitz",
              badge = "3+2",
              turn = 2,
              moving = true,
              sides = {
                {
                  name = "Iris Novak",
                  mark = "IN",
                  clock = 252,
                  detail = "2214 · White",
                },
                {
                  name = "Tomas Brandt",
                  mark = "TB",
                  clock = 238,
                  detail = "2187 · Black",
                },
              },
              caption = "31. Nf3",
            }
            """,
            js = """
            widget.show({
              kind: "versus",
              title: "Blitz",
              badge: "3+2",
              turn: 2,
              moving: true,
              sides: [
                {
                  name: "Iris Novak",
                  mark: "IN",
                  clock: 252,
                  detail: "2214 · White",
                },
                {
                  name: "Tomas Brandt",
                  mark: "TB",
                  clock: 238,
                  detail: "2187 · Black",
                },
              ],
              caption: "31. Nf3",
            });
            """,
            of = "versus", variant = "A game of chess",
        ) { _, _ ->
            // Each side's clock in seconds left: the side to move's counts down on the phone.
            WidgetSpec.Versus(
                WidgetBase(title = "Blitz"),
                listOf(
                    WidgetSpec.Side("Iris Novak", mark = "IN", detail = "2214 · White", clock = 252),
                    WidgetSpec.Side("Tomas Brandt", mark = "TB", detail = "2187 · Black", clock = 238),
                ),
                turn = 2,
                moving = true,
                line = "31. Nf3",
                badge = "3+2",
            )
        },
        Widget(
            "versus-scores", WidgetKind.VERSUS, WidgetSize.S2X2, "Match",
            lua = """
            widget.show{
              kind = "versus",
              title = "Cup final",
              badge = "LIVE",
              turn = 1,
              moving = true,
              sides = {
                {
                  name = "Harbour",
                  score = "187/4",
                  text = "18.2 ov",
                  lines = { "Ames 64* (38)", "Kahn 22* (11)" },
                },
                {
                  name = "Valley",
                  score = "201/6",
                  text = "20 ov",
                  lines = { "Ruiz 3/28 (4)" },
                },
              },
              caption = "Need 15 off 10",
            }
            """,
            js = """
            widget.show({
              kind: "versus",
              title: "Cup final",
              badge: "LIVE",
              turn: 1,
              moving: true,
              sides: [
                {
                  name: "Harbour",
                  score: "187/4",
                  text: "18.2 ov",
                  lines: ["Ames 64* (38)", "Kahn 22* (11)"],
                },
                {
                  name: "Valley",
                  score: "201/6",
                  text: "20 ov",
                  lines: ["Ruiz 3/28 (4)"],
                },
              ],
              caption: "Need 15 off 10",
            });
            """,
            of = "versus", variant = "Each side's own score",
        ) { _, _ ->
            WidgetSpec.Versus(
                WidgetBase(title = "Cup final"),
                listOf(
                    WidgetSpec.Side("Harbour", text = "18.2 ov", score = "187/4", lines = listOf("Ames 64* (38)", "Kahn 22* (11)")),
                    WidgetSpec.Side("Valley", text = "20 ov", score = "201/6", lines = listOf("Ruiz 3/28 (4)")),
                ),
                turn = 1,
                moving = true,
                line = "Need 15 off 10",
                badge = "LIVE",
            )
        },
        Widget(
            "versus-colors", WidgetKind.VERSUS, WidgetSize.S2X2, "Match",
            lua = """
            widget.show{
              kind = "versus",
              title = "Cup final",
              badge = "FT",
              score = "1–1",
              sides = {
                {
                  name = "Rivertown",
                  mark = "R",
                  color = "bad",
                  value = 55,
                  text = "55%",
                },
                {
                  name = "Hillside",
                  mark = "H",
                  color = "good",
                  value = 45,
                  text = "45%",
                },
              },
              caption = "Penalties next",
            }
            """,
            js = """
            widget.show({
              kind: "versus",
              title: "Cup final",
              badge: "FT",
              score: "1–1",
              sides: [
                {
                  name: "Rivertown",
                  mark: "R",
                  color: "bad",
                  value: 55,
                  text: "55%",
                },
                {
                  name: "Hillside",
                  mark: "H",
                  color: "good",
                  value: 45,
                  text: "45%",
                },
              ],
              caption: "Penalties next",
            });
            """,
            of = "versus", variant = "In team colors",
        ) { _, _ ->
            WidgetSpec.Versus(
                WidgetBase(title = "Cup final"),
                listOf(
                    WidgetSpec.Side("Rivertown", mark = "R", color = ColorRole.BAD, value = 55f, text = "55%"),
                    WidgetSpec.Side("Hillside", mark = "H", color = ColorRole.GOOD, value = 45f, text = "45%"),
                ),
                score = "1–1",
                line = "Penalties next",
                badge = "FT",
            )
        },
        Widget(
            "versus-details", WidgetKind.VERSUS, WidgetSize.S2X2, "Match",
            lua = """
            widget.show{
              kind = "versus",
              title = "League",
              badge = "67'",
              score = "2–1",
              sides = {
                {
                  name = "North",
                  color = "info",
                  detail = "3rd · 41 pts",
                },
                {
                  name = "South",
                  color = "warn",
                  detail = "7th · 33 pts",
                },
              },
              caption = "Second half",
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
                  name: "North",
                  color: "info",
                  detail: "3rd · 41 pts",
                },
                {
                  name: "South",
                  color: "warn",
                  detail: "7th · 33 pts",
                },
              ],
              caption: "Second half",
            });
            """,
            of = "versus", variant = "With each side's place",
        ) { _, _ ->
            WidgetSpec.Versus(
                WidgetBase(title = "League"),
                listOf(
                    WidgetSpec.Side("North", color = ColorRole.INFO, detail = "3rd · 41 pts"),
                    WidgetSpec.Side("South", color = ColorRole.WARN, detail = "7th · 33 pts"),
                ),
                score = "2–1",
                line = "Second half",
                badge = "67'",
            )
        },
        Widget(
            "sky-moon", WidgetKind.SKY, WidgetSize.S2X2, "Sky",
            lua = """
            local t = os.date("*t")
            local function on(day, hour, min)
              return os.time({
                year = t.year,
                month = t.month,
                day = t.day + day,
                hour = hour,
                min = min,
              })
            end

            widget.show{
              kind = "sky",
              title = "Lisbon",
              color = "link",
              rises = on(0, 13, 50),
              sets = on(1, 3, 12),
              phase = 0.78,
              waxing = true,
              phases = {
                {
                  phase = 1,
                  waxing = true,
                  at = on(3, 4, 0),
                },
                {
                  phase = 0.5,
                  at = on(10, 9, 0),
                },
                {
                  phase = 0,
                  at = on(17, 22, 0),
                },
              },
            }
            """,
            js = """
            const t = new Date();
            const on = (day, hour, min) => new Date(
              t.getFullYear(),
              t.getMonth(),
              t.getDate() + day,
              hour,
              min,
            ).getTime() / 1000;

            widget.show({
              kind: "sky",
              title: "Lisbon",
              color: "link",
              rises: on(0, 13, 50),
              sets: on(1, 3, 12),
              phase: 0.78,
              waxing: true,
              phases: [
                {
                  phase: 1,
                  waxing: true,
                  at: on(3, 4, 0),
                },
                {
                  phase: 0.5,
                  at: on(10, 9, 0),
                },
                {
                  phase: 0,
                  at: on(17, 22, 0),
                },
              ],
            });
            """,
            of = "sky", variant = "The moon",
        ) { now, zone ->
            val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            fun on(day: Long, hour: Int, min: Int) =
                today.plusDays(day).atTime(hour, min).atZone(zone).toEpochSecond()
            WidgetSpec.Sky(
                WidgetBase(title = "Lisbon", color = ColorRole.LINK),
                rises = on(0, 13, 50),
                sets = on(1, 3, 12),
                phase = 0.78f,
                waxing = true,
                phases = listOf(
                    WidgetSpec.Phase(1f, waxing = true, at = on(3, 4, 0)),
                    WidgetSpec.Phase(0.5f, waxing = false, at = on(10, 9, 0)),
                    WidgetSpec.Phase(0f, waxing = false, at = on(17, 22, 0)),
                ),
            )
        },
        Widget(
            "tiles-points", WidgetKind.TILES, WidgetSize.S4X2, "Tiles",
            lua = """
            -- A tap on a tile adds a point. A long-press
            -- starts the game again.
            local names = { "Asha", "Lee", "Mira", "Sam" }
            if args[1] == "point" then
              local n = tonumber(store.get(args[2])) or 0
              store.set(args[2], tostring(n + 1))
            elseif args[1] == "reset" then
              for _, name in ipairs(names) do
                store.set(name, nil)
              end
            end

            local items = {}
            for i, name in ipairs(names) do
              items[i] = {
                label = name,
                value = store.get(name) or "0",
                tap = {
                  args = "point " .. name,
                  label = "add a point",
                },
              }
            end

            widget.show{
              kind = "tiles",
              title = "Game night",
              items = items,
              menu = {
                {
                  label = "Start again",
                  args = "reset",
                  danger = true,
                },
              },
            }
            """,
            js = """
            // A tap on a tile adds a point. A long-press
            // starts the game again.
            const names = ["Asha", "Lee", "Mira", "Sam"];
            if (args[0] === "point") {
              const n = Number(store.get(args[1]));
              store.set(args[1], String(n + 1));
            } else if (args[0] === "reset") {
              for (const name of names) {
                store.set(name, null);
              }
            }

            widget.show({
              kind: "tiles",
              title: "Game night",
              items: names.map((name) => ({
                label: name,
                value: store.get(name) ?? "0",
                tap: {
                  args: "point " + name,
                  label: "add a point",
                },
              })),
              menu: [
                {
                  label: "Start again",
                  args: "reset",
                  danger: true,
                },
              ],
            });
            """,
            of = "tiles", variant = "A tap on each",
        ) { _, _ ->
            // Some way into the game: Sam has no points yet.
            val points = listOf("Asha" to "12", "Lee" to "9", "Mira" to "14", "Sam" to "0")
            WidgetSpec.Tiles(
                WidgetBase(
                    title = "Game night",
                    menu = listOf(WidgetTap(args = "reset", label = "Start again", danger = true)),
                ),
                points.map { (name, n) ->
                    WidgetSpec.Tile(name, n, tap = WidgetTap(args = "point $name", label = "add a point"))
                },
            )
        },
        Widget(
            "tiles-rates", WidgetKind.TILES, WidgetSize.S4X2, "Tiles",
            lua = """
            -- Without icons: a label, a value and which
            -- way it went.
            widget.show{
              kind = "tiles",
              title = "1 euro in",
              items = {
                {
                  label = "US dollar",
                  value = "1.17",
                  trend = "up",
                  color = "good",
                },
                {
                  label = "British pound",
                  value = "0.87",
                  trend = "down",
                  color = "bad",
                },
                {
                  label = "Japanese yen",
                  value = "182.4",
                  trend = "up",
                  color = "good",
                },
                {
                  label = "Swiss franc",
                  value = "0.93",
                  trend = "flat",
                },
              },
            }
            """,
            js = """
            // Without icons: a label, a value and which
            // way it went.
            widget.show({
              kind: "tiles",
              title: "1 euro in",
              items: [
                {
                  label: "US dollar",
                  value: "1.17",
                  trend: "up",
                  color: "good",
                },
                {
                  label: "British pound",
                  value: "0.87",
                  trend: "down",
                  color: "bad",
                },
                {
                  label: "Japanese yen",
                  value: "182.4",
                  trend: "up",
                  color: "good",
                },
                {
                  label: "Swiss franc",
                  value: "0.93",
                  trend: "flat",
                },
              ],
            });
            """,
            of = "tiles", variant = "With trends",
        ) { _, _ ->
            WidgetSpec.Tiles(
                WidgetBase(title = "1 euro in"),
                listOf(
                    WidgetSpec.Tile("US dollar", "1.17", trend = "up", color = ColorRole.GOOD),
                    WidgetSpec.Tile("British pound", "0.87", trend = "down", color = ColorRole.BAD),
                    WidgetSpec.Tile("Japanese yen", "182.4", trend = "up", color = ColorRole.GOOD),
                    WidgetSpec.Tile("Swiss franc", "0.93", trend = "flat"),
                ),
            )
        },
        Widget(
            "columns-days", WidgetKind.COLUMNS, WidgetSize.S4X2, "Columns",
            lua = """
            -- A day a column: its high as the value and
            -- its low under it.
            widget.show{
              kind = "columns",
              title = "This week",
              items = {
                {
                  top = "Today",
                  icon = "sun",
                  color = "warn",
                  value = "11°",
                  detail = "4°",
                  now = true,
                },
                {
                  top = "Wed",
                  icon = "cloud",
                  color = "muted",
                  value = "9°",
                  detail = "3°",
                },
                {
                  top = "Thu",
                  icon = "rain",
                  color = "link",
                  value = "7°",
                  detail = "2°",
                },
                {
                  top = "Fri",
                  icon = "snow",
                  color = "info",
                  value = "2°",
                  detail = "-3°",
                },
                {
                  top = "Sat",
                  icon = "sun",
                  color = "warn",
                  value = "4°",
                  detail = "-1°",
                },
              },
            }
            """,
            js = """
            // A day a column: its high as the value and
            // its low under it.
            widget.show({
              kind: "columns",
              title: "This week",
              items: [
                {
                  top: "Today",
                  icon: "sun",
                  color: "warn",
                  value: "11°",
                  detail: "4°",
                  now: true,
                },
                {
                  top: "Wed",
                  icon: "cloud",
                  color: "muted",
                  value: "9°",
                  detail: "3°",
                },
                {
                  top: "Thu",
                  icon: "rain",
                  color: "link",
                  value: "7°",
                  detail: "2°",
                },
                {
                  top: "Fri",
                  icon: "snow",
                  color: "info",
                  value: "2°",
                  detail: "-3°",
                },
                {
                  top: "Sat",
                  icon: "sun",
                  color: "warn",
                  value: "4°",
                  detail: "-1°",
                },
              ],
            });
            """,
            of = "columns", variant = "Days",
        ) { _, _ ->
            WidgetSpec.Columns(
                WidgetBase(title = "This week"),
                listOf(
                    WidgetSpec.Moment("Today", "sun", "11°", "4°", color = ColorRole.WARN, now = true),
                    WidgetSpec.Moment("Wed", "cloud", "9°", "3°", color = ColorRole.MUTED),
                    WidgetSpec.Moment("Thu", "rain", "7°", "2°", color = ColorRole.LINK),
                    WidgetSpec.Moment("Fri", "snow", "2°", "-3°", color = ColorRole.INFO),
                    WidgetSpec.Moment("Sat", "sun", "4°", "-1°", color = ColorRole.WARN),
                ),
            )
        },
        Widget(
            "columns-levels", WidgetKind.COLUMNS, WidgetSize.S4X2, "Columns",
            lua = """
            -- How busy the pool is by the hour, as part
            -- of its busiest. This hour is filled.
            local busy = {
              0.2, 0.3, 0.5, 0.4, 0.6, 0.9, 1, 0.7,
            }
            local items = {}
            for i, level in ipairs(busy) do
              items[i] = {
                top = tostring(11 + i),
                level = level,
                now = i == 4,
              }
            end

            widget.show{
              kind = "columns",
              title = "Pool",
              items = items,
            }
            """,
            js = """
            // How busy the pool is by the hour, as part
            // of its busiest. This hour is filled.
            const busy = [
              0.2, 0.3, 0.5, 0.4, 0.6, 0.9, 1, 0.7,
            ];

            widget.show({
              kind: "columns",
              title: "Pool",
              items: busy.map((level, i) => ({
                top: String(12 + i),
                level: level,
                now: i === 3,
              })),
            });
            """,
            of = "columns", variant = "Bars alone",
        ) { _, _ ->
            WidgetSpec.Columns(
                WidgetBase(title = "Pool"),
                listOf(0.2f, 0.3f, 0.5f, 0.4f, 0.6f, 0.9f, 1f, 0.7f).mapIndexed { i, level ->
                    WidgetSpec.Moment("${12 + i}", level = level, now = i == 3)
                },
            )
        },
        Widget(
            "table-plain", WidgetKind.TABLE, WidgetSize.S4X2, "Table",
            lua = """
            -- Opening hours, with today's row marked.
            -- wday counts from 1, a Sunday.
            local day = os.date("*t").wday

            widget.show{
              kind = "table",
              title = "Library",
              align = "lr",
              mark = (day + 5) % 7 + 1,
              rows = {
                { "Monday", "10:00–18:00" },
                { "Tuesday", "10:00–18:00" },
                { "Wednesday", "10:00–20:00" },
                { "Thursday", "10:00–18:00" },
                { "Friday", "10:00–16:00" },
                { "Saturday", "11:00–15:00" },
                { "Sunday", "Closed" },
              },
            }
            """,
            js = """
            // Opening hours, with today's row marked.
            // getDay counts from 0, a Sunday.
            const day = new Date().getDay();

            widget.show({
              kind: "table",
              title: "Library",
              align: "lr",
              mark: (day + 6) % 7 + 1,
              rows: [
                ["Monday", "10:00–18:00"],
                ["Tuesday", "10:00–18:00"],
                ["Wednesday", "10:00–20:00"],
                ["Thursday", "10:00–18:00"],
                ["Friday", "10:00–16:00"],
                ["Saturday", "11:00–15:00"],
                ["Sunday", "Closed"],
              ],
            });
            """,
            of = "table", variant = "Without a header",
        ) { now, zone ->
            WidgetSpec.Table(
                WidgetBase(title = "Library"),
                listOf(
                    listOf("Monday", "10:00–18:00"),
                    listOf("Tuesday", "10:00–18:00"),
                    listOf("Wednesday", "10:00–20:00"),
                    listOf("Thursday", "10:00–18:00"),
                    listOf("Friday", "10:00–16:00"),
                    listOf("Saturday", "11:00–15:00"),
                    listOf("Sunday", "Closed"),
                ),
                align = "lr",
                // Monday is 1.
                mark = java.time.Instant.ofEpochSecond(now).atZone(zone).dayOfWeek.value,
            )
        },
        Widget(
            "table-colors", WidgetKind.TABLE, WidgetSize.S4X2, "Table",
            lua = """
            widget.show{
              kind = "table",
              title = "Departures",
              header = true,
              align = "llr",
              rows = {
                { "Line", "To", "At", "Status" },
                {
                  "12", "Harbor", "14:05",
                  fmt.color("good", "On time"),
                },
                {
                  "7", "Airport", "14:12",
                  fmt.color("warn", "4 min late"),
                },
                {
                  "31", "Old Town", fmt.strike("14:20"),
                  fmt.color("bad", "Canceled"),
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "table",
              title: "Departures",
              header: true,
              align: "llr",
              rows: [
                ["Line", "To", "At", "Status"],
                [
                  "12", "Harbor", "14:05",
                  fmt.color("good", "On time"),
                ],
                [
                  "7", "Airport", "14:12",
                  fmt.color("warn", "4 min late"),
                ],
                [
                  "31", "Old Town", fmt.strike("14:20"),
                  fmt.color("bad", "Canceled"),
                ],
              ],
            });
            """,
            of = "table", variant = "With colors",
        ) { _, _ ->
            WidgetSpec.Table(
                WidgetBase(title = "Departures"),
                listOf(
                    listOf("Line", "To", "At", "Status"),
                    listOf("12", "Harbor", "14:05", StyledText.color(ColorRole.GOOD, "On time")),
                    listOf("7", "Airport", "14:12", StyledText.color(ColorRole.WARN, "4 min late")),
                    listOf(
                        "31",
                        "Old Town",
                        StyledText.wrap(StyledText.Style.STRIKE, "14:20"),
                        StyledText.color(ColorRole.BAD, "Canceled")
                    ),
                ),
                header = true,
                align = "llr",
            )
        },
        Widget(
            "terminal-failed", WidgetKind.TERMINAL, WidgetSize.S4X2, "Terminal",
            lua = """
            -- @uses internet
            -- Without running there is no cursor: the
            -- program has ended.
            widget.show{
              kind = "terminal",
              title = "Nightly backup",
              badge = "Failed",
              color = "bad",
              lines = {
                fmt.color("muted", "$ backup photos"),
                "Copied 312 of 480 files",
                fmt.color("bad", "The drive is full"),
                fmt.bold("Stopped after 4m 12s"),
              },
              tap = {
                url = "https://example.com/backups",
                label = "open the backups",
              },
            }
            """,
            js = """
            // @uses internet
            // Without running there is no cursor: the
            // program has ended.
            widget.show({
              kind: "terminal",
              title: "Nightly backup",
              badge: "Failed",
              color: "bad",
              lines: [
                fmt.color("muted", "$ backup photos"),
                "Copied 312 of 480 files",
                fmt.color("bad", "The drive is full"),
                fmt.bold("Stopped after 4m 12s"),
              ],
              tap: {
                url: "https://example.com/backups",
                label: "open the backups",
              },
            });
            """,
            of = "terminal", variant = "Finished with a failure",
        ) { _, _ ->
            WidgetSpec.Terminal(
                WidgetBase(
                    title = "Nightly backup",
                    color = ColorRole.BAD,
                    badge = "Failed",
                    tap = WidgetTap(url = "https://example.com/backups", label = "open the backups"),
                ),
                listOf(
                    StyledText.color(ColorRole.MUTED, "$ backup photos"),
                    "Copied 312 of 480 files",
                    StyledText.color(ColorRole.BAD, "The drive is full"),
                    StyledText.wrap(StyledText.Style.BOLD, "Stopped after 4m 12s"),
                ),
            )
        },
        Widget(
            "terminal-live", WidgetKind.TERMINAL, WidgetSize.S4X2, "Terminal",
            lua = """
            -- The card shows each line while the plugin
            -- still runs. Put your own work in place of
            -- each sleep.
            local lines = {}
            local function say(line, running)
              lines[#lines + 1] = line
              widget.show{
                kind = "terminal",
                title = "Photos",
                running = running,
                lines = lines,
              }
            end

            say("Looking for new photos", true)
            sleep(1000)
            say("48 found, copying", true)
            sleep(1000)
            say(fmt.color("good", "48 copied"), false)
            """,
            js = """
            // The card shows each line while the plugin
            // still runs. Put your own work in place of
            // each sleep.
            const lines = [];
            function say(line, running) {
              lines.push(line);
              widget.show({
                kind: "terminal",
                title: "Photos",
                running: running,
                lines: lines,
              });
            }

            say("Looking for new photos", true);
            await sleep(1000);
            say("48 found, copying", true);
            await sleep(1000);
            say(fmt.color("good", "48 copied"), false);
            """,
            of = "terminal", variant = "Lines as they come",
        ) { _, _ ->
            // The card at the end of the run.
            WidgetSpec.Terminal(
                WidgetBase(title = "Photos"),
                listOf(
                    "Looking for new photos",
                    "48 found, copying",
                    StyledText.color(ColorRole.GOOD, "48 copied"),
                ),
            )
        },
        Widget(
            "choice-plain", WidgetKind.CHOICE, WidgetSize.S4X1, "Choice",
            lua = """
            -- The choice is kept by its name.
            local ways = { "Walk", "Bike", "Bus" }
            if args[1] == "way" then
              store.set("way", args[2])
            end
            local way = store.get("way") or "Bike"

            local items, selected = {}, nil
            for i, name in ipairs(ways) do
              items[i] = {
                label = name,
                tap = { args = "way " .. name },
              }
              if name == way then selected = i end
            end

            widget.show{
              kind = "choice",
              title = "To work",
              selected = selected,
              items = items,
            }
            """,
            js = """
            // The choice is kept by its name.
            const ways = ["Walk", "Bike", "Bus"];
            if (args[0] === "way") {
              store.set("way", args[1]);
            }
            const way = store.get("way") || "Bike";

            widget.show({
              kind: "choice",
              title: "To work",
              selected: ways.indexOf(way) + 1,
              items: ways.map((name) => ({
                label: name,
                tap: { args: "way " + name },
              })),
            });
            """,
            of = "choice", variant = "Words alone",
        ) { _, _ ->
            WidgetSpec.Choice(
                WidgetBase(title = "To work"),
                listOf("Walk", "Bike", "Bus").map { WidgetSpec.Option(it, WidgetTap(args = "way $it")) },
                selected = 2,
            )
        },
        Widget(
            "choice-none", WidgetKind.CHOICE, WidgetSize.S4X1, "Choice",
            lua = """
            -- One answer a day: until there is one,
            -- selected is nil and no option is filled.
            local today = os.date("%Y-%m-%d")
            if args[1] == "mood" then
              store.set(today, args[2])
            end

            widget.show{
              kind = "choice",
              title = "How was today?",
              selected = tonumber(store.get(today)),
              items = {
                {
                  label = "Bad",
                  icon = "rain",
                  tap = { args = "mood 1" },
                },
                {
                  label = "Fine",
                  icon = "cloud",
                  tap = { args = "mood 2" },
                },
                {
                  label = "Good",
                  icon = "sun",
                  tap = { args = "mood 3" },
                },
              },
            }
            """,
            js = """
            // One answer a day: until there is one,
            // selected is null and no option is filled.
            const today = new Date().toDateString();
            if (args[0] === "mood") {
              store.set(today, args[1]);
            }

            widget.show({
              kind: "choice",
              title: "How was today?",
              selected: Number(store.get(today)) || null,
              items: [
                {
                  label: "Bad",
                  icon: "rain",
                  tap: { args: "mood 1" },
                },
                {
                  label: "Fine",
                  icon: "cloud",
                  tap: { args: "mood 2" },
                },
                {
                  label: "Good",
                  icon: "sun",
                  tap: { args: "mood 3" },
                },
              ],
            });
            """,
            of = "choice", variant = "None chosen yet",
        ) { _, _ ->
            WidgetSpec.Choice(
                WidgetBase(title = "How was today?"),
                listOf(
                    WidgetSpec.Option("Bad", WidgetTap(args = "mood 1"), icon = "rain"),
                    WidgetSpec.Option("Fine", WidgetTap(args = "mood 2"), icon = "cloud"),
                    WidgetSpec.Option("Good", WidgetTap(args = "mood 3"), icon = "sun"),
                ),
            )
        },
        Widget(
            "counter-plain", WidgetKind.COUNTER, WidgetSize.S2X2, "Counter",
            lua = """
            -- No goal, so no bar. A long-press starts
            -- the count again.
            local n = tonumber(store.get("rows")) or 0
            if args[1] == "set" then
              n = tonumber(args[2]) or n
            elseif args[1] == "reset" then
              n = 0
            end
            store.set("rows", tostring(n))

            widget.show{
              kind = "counter",
              title = "Knitting",
              label = "Rows done",
              value = n,
              min = 0,
              tap = { args = "set" },
              menu = {
                {
                  label = "Start again",
                  args = "reset",
                  danger = true,
                },
              },
            }
            """,
            js = """
            // No goal, so no bar. A long-press starts
            // the count again.
            let n = Number(store.get("rows"));
            if (args[0] === "set") {
              n = Number(args[1]);
            } else if (args[0] === "reset") {
              n = 0;
            }
            store.set("rows", String(n));

            widget.show({
              kind: "counter",
              title: "Knitting",
              label: "Rows done",
              value: n,
              min: 0,
              tap: { args: "set" },
              menu: [
                {
                  label: "Start again",
                  args: "reset",
                  danger: true,
                },
              ],
            });
            """,
            of = "counter", variant = "Without a goal",
        ) { _, _ ->
            // 34 rows so far.
            WidgetSpec.Counter(
                WidgetBase(
                    title = "Knitting",
                    tap = WidgetTap(args = "set"),
                    menu = listOf(WidgetTap(args = "reset", label = "Start again", danger = true)),
                ),
                value = 34.0,
                min = 0.0,
                label = "Rows done",
            )
        },
        Widget(
            "counter-half", WidgetKind.COUNTER, WidgetSize.S2X2, "Counter",
            lua = """
            local temp = tonumber(store.get("temp"))
              or 20.5
            if args[1] == "heat" then
              temp = tonumber(args[2]) or temp
              store.set("temp", tostring(temp))
            end

            widget.show{
              kind = "counter",
              title = "Heating",
              label = "Living room",
              value = temp,
              unit = "°C",
              step = 0.5,
              min = 16,
              max = 24,
              tap = { args = "heat" },
            }
            """,
            js = """
            let temp = Number(
              store.get("temp") ?? 20.5,
            );
            if (args[0] === "heat") {
              temp = Number(args[1]);
              store.set("temp", String(temp));
            }

            widget.show({
              kind: "counter",
              title: "Heating",
              label: "Living room",
              value: temp,
              unit: "°C",
              step: 0.5,
              min: 16,
              max: 24,
              tap: { args: "heat" },
            });
            """,
            of = "counter", variant = "Half steps",
        ) { _, _ ->
            WidgetSpec.Counter(
                WidgetBase(title = "Heating", tap = WidgetTap(args = "heat")),
                value = 20.5,
                step = 0.5,
                min = 16.0,
                max = 24.0,
                unit = "°C",
                label = "Living room",
            )
        },
        Widget(
            "share-storage", WidgetKind.SHARE, WidgetSize.S4X2, "Share",
            lua = """
            widget.show{
              kind = "share",
              title = "Phone storage",
              label = "105 of 128 GB used",
              value = 23,
              unit = "GB free",
              items = {
                {
                  label = "Photos",
                  value = 48,
                  text = "48 GB",
                  color = "link",
                },
                {
                  label = "Apps",
                  value = 31,
                  text = "31 GB",
                  color = "good",
                },
                {
                  label = "System",
                  value = 14,
                  text = "14 GB",
                  color = "warn",
                },
                {
                  label = "Music",
                  value = 12,
                  text = "12 GB",
                  color = "info",
                },
                {
                  label = "Free",
                  value = 23,
                  text = "23 GB",
                  color = "muted",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "share",
              title: "Phone storage",
              label: "105 of 128 GB used",
              value: 23,
              unit: "GB free",
              items: [
                {
                  label: "Photos",
                  value: 48,
                  text: "48 GB",
                  color: "link",
                },
                {
                  label: "Apps",
                  value: 31,
                  text: "31 GB",
                  color: "good",
                },
                {
                  label: "System",
                  value: 14,
                  text: "14 GB",
                  color: "warn",
                },
                {
                  label: "Music",
                  value: 12,
                  text: "12 GB",
                  color: "info",
                },
                {
                  label: "Free",
                  value: 23,
                  text: "23 GB",
                  color: "muted",
                },
              ],
            });
            """,
            of = "share", variant = "Storage, with colors",
        ) { _, _ ->
            WidgetSpec.Share(
                WidgetBase(title = "Phone storage"),
                listOf(
                    WidgetSpec.Part("Photos", 48f, "48 GB", ColorRole.LINK),
                    WidgetSpec.Part("Apps", 31f, "31 GB", ColorRole.GOOD),
                    WidgetSpec.Part("System", 14f, "14 GB", ColorRole.WARN),
                    WidgetSpec.Part("Music", 12f, "12 GB", ColorRole.INFO),
                    WidgetSpec.Part("Free", 23f, "23 GB", ColorRole.MUTED),
                ),
                value = "23",
                unit = "GB free",
                label = "105 of 128 GB used",
            )
        },
        Widget(
            "share-sums", WidgetKind.SHARE, WidgetSize.S4X2, "Share",
            lua = """
            -- Each payment adds to the part it is of.
            local payments = {
              { "Food", 42 },
              { "Travel", 30 },
              { "Food", 18 },
              { "Fun", 25 },
              { "Travel", 15 },
            }
            local items, parts, total = {}, {}, 0
            for _, payment in ipairs(payments) do
              local name, sum = payment[1], payment[2]
              local part = parts[name]
              if not part then
                part = { label = name, value = 0 }
                parts[name] = part
                items[#items + 1] = part
              end
              part.value = part.value + sum
              part.text = "€" .. part.value
              total = total + sum
            end

            widget.show{
              kind = "share",
              title = "Spent this week",
              label = #payments .. " payments",
              value = "€" .. total,
              items = items,
            }
            """,
            js = """
            // Each payment adds to the part it is of.
            const payments = [
              ["Food", 42],
              ["Travel", 30],
              ["Food", 18],
              ["Fun", 25],
              ["Travel", 15],
            ];
            const items = [];
            let total = 0;
            for (const [name, sum] of payments) {
              let part = items.find(
                (p) => p.label === name,
              );
              if (!part) {
                part = { label: name, value: 0 };
                items.push(part);
              }
              part.value += sum;
              part.text = "€" + part.value;
              total += sum;
            }

            widget.show({
              kind: "share",
              title: "Spent this week",
              label: payments.length + " payments",
              value: "€" + total,
              items: items,
            });
            """,
            of = "share", variant = "Added up from a list",
        ) { _, _ ->
            WidgetSpec.Share(
                WidgetBase(title = "Spent this week"),
                listOf(
                    WidgetSpec.Part("Food", 60f, "€60"),
                    WidgetSpec.Part("Travel", 45f, "€45"),
                    WidgetSpec.Part("Fun", 25f, "€25"),
                ),
                value = "€130",
                label = "5 payments",
            )
        },
        Widget(
            "shader-sliders", WidgetKind.SHADER, WidgetSize.S4X4, "Sine",
            lua = """
            widget.show{
              kind = "shader",
              shader = "wave",
              params = { amp = 0.8, omega = 2 },
              data = { marks = { 0, 1.57, 3.14 } },
              alt = "A sine wave",
              value = "y = A sin(ωt)",
              label = "Sine",
              moves = true,
              sliders = {
                {
                  param = "amp",
                  label = "A, height",
                  min = 0.3,
                  max = 1,
                  step = 0.1,
                },
                {
                  param = "omega",
                  label = "ω, speed",
                  min = 1,
                  max = 4,
                  value = 2,
                  unit = "rad/s",
                  color = "info",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "shader",
              shader: "wave",
              params: { amp: 0.8, omega: 2 },
              data: { marks: [0, 1.57, 3.14] },
              alt: "A sine wave",
              value: "y = A sin(ωt)",
              label: "Sine",
              moves: true,
              sliders: [
                {
                  param: "amp",
                  label: "A, height",
                  min: 0.3,
                  max: 1,
                  step: 0.1,
                },
                {
                  param: "omega",
                  label: "ω, speed",
                  min: 1,
                  max: 4,
                  value: 2,
                  unit: "rad/s",
                  color: "info",
                },
              ],
            });
            """,
            of = "shader", variant = "With sliders",
        ) { _, _ ->
            // No shader of the Shaders tab's: the card has its words alone.
            WidgetSpec.Shader(
                WidgetBase(),
                shader = "wave",
                alt = "A sine wave",
                params = mapOf("amp" to "0.8", "omega" to "2"),
                data = mapOf("marks" to listOf(0f, 1.57f, 3.14f)),
                value = "y = A sin(ωt)",
                label = "Sine",
                sliders = listOf(
                    WidgetSpec.ShaderSlider("amp", "A, height", 0.3f, 1f, step = 0.1f),
                    WidgetSpec.ShaderSlider("omega", "ω, speed", 1f, 4f, value = 2f, unit = "rad/s", color = ColorRole.INFO),
                ),
            )
        },
        Widget(
            "web-file", WidgetKind.WEB, WidgetSize.S4X4, "Sine",
            lua = """
            page.show{
              title = "Sine",
              cards = { {
                kind = "web",
                file = "sine.html",
                data = { steps = { 0, 30, 90, 180 } },
                alt = "How a point on a circle draws a sine wave",
              } },
            }
            """,
            js = """
            page.show({
              title: "Sine",
              cards: [{
                kind: "web",
                file: "sine.html",
                data: { steps: [0, 30, 90, 180] },
                alt: "How a point on a circle draws a sine wave",
              }],
            });
            """,
            of = "web", variant = "With a file",
        ) { _, _ ->
            WidgetSpec.Web(WidgetBase(), alt = "How a point on a circle draws a sine wave", file = "sine.html", data = """{"steps":[0,30,90,180]}""")
        },
        Widget(
            "deck-words", WidgetKind.DECK, WidgetSize.S4X1, "Deck",
            lua = """
            widget.show{
              kind = "deck",
              title = "Portuguese",
              items = {
                {
                  title = "a janela",
                  back = "the window",
                },
                {
                  title = "a chave",
                  back = "the key",
                },
                {
                  title = "o comboio",
                  text = "In Brazil: o trem",
                  back = "the train",
                },
              },
            }
            """,
            js = """
            widget.show({
              kind: "deck",
              title: "Portuguese",
              items: [
                {
                  title: "a janela",
                  back: "the window",
                },
                {
                  title: "a chave",
                  back: "the key",
                },
                {
                  title: "o comboio",
                  text: "In Brazil: o trem",
                  back: "the train",
                },
              ],
            });
            """,
            of = "deck", variant = "With a back",
        ) { _, _ ->
            WidgetSpec.Deck(
                WidgetBase(title = "Portuguese"),
                listOf(
                    WidgetSpec.DeckCard("a janela", back = "the window"),
                    WidgetSpec.DeckCard("a chave", back = "the key"),
                    WidgetSpec.DeckCard("o comboio", "In Brazil: o trem", "the train"),
                ),
            )
        },
        Widget(
            "code-barcode", WidgetKind.CODE, WidgetSize.S2X2, "Code",
            lua = """
            widget.show{
              kind = "code",
              title = "Library card",
              format = "ean13",
              value = "4006381333931",
            }
            """,
            js = """
            widget.show({
              kind: "code",
              title: "Library card",
              format: "ean13",
              value: "4006381333931",
            });
            """,
            of = "code", variant = "A barcode",
        ) { _, _ ->
            WidgetSpec.Code(WidgetBase(title = "Library card"), "4006381333931", format = "ean13")
        },
        Widget(
            "code-ticket", WidgetKind.CODE, WidgetSize.S2X2, "Code",
            lua = """
            -- code128 takes letters and signs too.
            widget.show{
              kind = "code",
              title = "Museum ticket",
              format = "code128",
              value = "MUSEUM-0417",
              label = "Friday, 11:00",
            }
            """,
            js = """
            // code128 takes letters and signs too.
            widget.show({
              kind: "code",
              title: "Museum ticket",
              format: "code128",
              value: "MUSEUM-0417",
              label: "Friday, 11:00",
            });
            """,
            of = "code", variant = "Letters in a barcode",
        ) { _, _ ->
            WidgetSpec.Code(
                WidgetBase(title = "Museum ticket"),
                "MUSEUM-0417",
                format = "code128",
                label = "Friday, 11:00",
            )
        },
        Widget(
            "trip-parcel", WidgetKind.TRIP, WidgetSize.S4X2, "Trip",
            lua = """
            widget.show{
              kind = "trip",
              title = "Parcel",
              icon = "parcel",
              from = { name = "Porto" },
              to = { name = "Home" },
              progress = 0.8,
              left = "3 stops away",
              status = "Out for delivery",
            }
            """,
            js = """
            widget.show({
              kind: "trip",
              title: "Parcel",
              icon: "parcel",
              from: { name: "Porto" },
              to: { name: "Home" },
              progress: 0.8,
              left: "3 stops away",
              status: "Out for delivery",
            });
            """,
            of = "trip", variant = "A parcel, by its progress",
        ) { _, _ ->
            WidgetSpec.Trip(
                WidgetBase(title = "Parcel", icon = "parcel"),
                from = WidgetSpec.Stop("Porto"),
                to = WidgetSpec.Stop("Home"),
                progress = 0.8f,
                left = "3 stops away",
                status = "Out for delivery",
            )
        },
    )
}
