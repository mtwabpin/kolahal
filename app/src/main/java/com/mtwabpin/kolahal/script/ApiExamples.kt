// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang

/**
 * A short example of each function and value of the API, for the reference page, in both languages.
 * - Each runs as it is in a saved plugin: the `@` lines it needs are in it.
 * - Functions used together share one (`store.get` and `store.set`).
 * - The `fmt` functions whose sample the page draws have their code there
 *   ([com.mtwabpin.kolahal.ui.reference.ReferenceExamples.fmt]), so it isn't repeated here.
 *
 * ApiExamplesTest checks that none is missing and that the editor finds nothing wrong in them.
 */
object ApiExamples {
    private class Example(val lua: String?, val js: String?)

    private val byName: Map<String, Example> = buildMap {
        fun add(vararg names: String, lua: String? = null, js: String? = null) {
            val example = Example(lua?.trimIndent(), js?.trimIndent())
            for (name in names) put(name, example)
        }

        add(
            "log",
            lua = """
            -- @uses internet
            log(
              "Tokyo",
              "Today: clear, 24–31°C\nTomorrow: rain",
              { url = "https://example.com/tokyo" }
            )
            """,
            js = """
            // @uses internet
            log(
              "Tokyo",
              "Today: clear, 24–31°C\nTomorrow: rain",
              { url: "https://example.com/tokyo" },
            );
            """,
        )
        add(
            "logs",
            lua = """
            local list = { "milk", "bread", "eggs" }
            table.sort(list)
            logs(list)
            """,
            js = """
            const list = ["milk", "bread", "eggs"];
            list.sort();
            logs(list);
            """,
        )
        add(
            "md.log",
            lua = """
            md.log(
              "**2** new releases",
              "- neovim `v0.11.4`\n"
                .. "- termux ~~v0.118~~ v0.119"
            )
            """,
            js = """
            md.log(
              "**2** new releases",
              "- neovim `v0.11.4`\n"
                + "- termux ~~v0.118~~ v0.119",
            );
            """,
        )
        add(
            "md.escape",
            lua = """
            -- A title from the web, with marks in it.
            local title = "5 * 3 * 2, a puzzle"
            md.log("**New** " .. md.escape(title))
            """,
            js = """
            // A title from the web, with marks in it.
            const title = "5 * 3 * 2, a puzzle";
            md.log("**New** " + md.escape(title));
            """,
        )
        add(
            "fmt.plain",
            lua = """
            local line = "Rent " .. fmt.bold("due today")
            log(line)
            -- Kept in the store without the style.
            store.set("last-line", fmt.plain(line))
            """,
            js = """
            const line = "Rent " + fmt.bold("due today");
            log(line);
            // Kept in the store without the style.
            store.set("last-line", fmt.plain(line));
            """,
        )
        add(
            "fmt.clock",
            lua = """
            local ends = os.time() + 25 * 60
            log("Focus until " .. fmt.clock(ends))
            """,
            js = """
            const ends = Date.now() / 1000 + 25 * 60;
            log("Focus until " + fmt.clock(ends));
            """,
        )
        add(
            "fmt.day",
            lua = """
            local due = os.time() + 2 * 86400
            log("Library books", "Due " .. fmt.day(due))
            """,
            js = """
            const due = Date.now() / 1000 + 2 * 86400;
            log("Library books", "Due " + fmt.day(due));
            """,
        )
        add(
            "fmt.ago",
            lua = """
            local last = tonumber(store.get("last-run"))
            if last then
              log("Last run: " .. fmt.ago(last))
            end
            store.set("last-run", tostring(os.time()))
            """,
            js = """
            const last = Number(store.get("last-run"));
            if (last) log("Last run: " + fmt.ago(last));
            const now = Math.floor(Date.now() / 1000);
            store.set("last-run", String(now));
            """,
        )
        add(
            "fmt.duration",
            lua = """
            local walks = { 1500, 4320, 2700 } -- seconds
            local total = 0
            for _, s in ipairs(walks) do
              total = total + s
            end
            log("Walked", fmt.duration(total)) -- 2h 22m
            """,
            js = """
            const walks = [1500, 4320, 2700]; // seconds
            const total = walks.reduce((a, s) => a + s, 0);
            log("Walked", fmt.duration(total)); // 2h 22m
            """,
        )
        add(
            "notify",
            lua = """
            -- @uses internet
            -- @notify
            local posted = notify(
              "Bins",
              "Glass goes out tonight",
              {
                url = "https://example.com/bins",
                actions = { { label = "Done", args = "done" } },
              }
            )
            if not posted then
              log("Bins", "Glass goes out tonight")
            end
            """,
            js = """
            // @uses internet
            // @notify
            const posted = notify(
              "Bins",
              "Glass goes out tonight",
              {
                url: "https://example.com/bins",
                actions: [{ label: "Done", args: "done" }],
              },
            );
            if (!posted) {
              log("Bins", "Glass goes out tonight");
            }
            """,
        )
        add(
            "status",
            lua = """
            local steps, goal = 6200, 8000
            status(steps .. " of " .. goal .. " steps", {
              progress = steps / goal,
              color = steps >= goal and "good" or "accent",
            })
            """,
            js = """
            const steps = 6200, goal = 8000;
            status(`${'$'}{steps} of ${'$'}{goal} steps`, {
              progress: steps / goal,
              color: steps >= goal ? "good" : "accent",
            });
            """,
        )
        add(
            "allowed",
            lua = """
            local text = "Tokyo: 24°C"
            if allowed("header") then
              status(text) -- pinned at the top of home
            else
              log(text)
            end
            """,
            js = """
            const text = "Tokyo: 24°C";
            if (allowed("header")) {
              status(text); // pinned at the top of home
            } else {
              log(text);
            }
            """,
        )
        add(
            "widget.show",
            lua = """
            -- @widget stat 2x1
            widget.show{
              kind = "stat",
              value = "6,200",
              label = "Steps today",
              progress = 6200 / 8000,
            }
            """,
            js = """
            // @widget stat 2x1
            widget.show({
              kind: "stat",
              value: "6,200",
              label: "Steps today",
              progress: 6200 / 8000,
            });
            """,
        )
        add(
            "widget.clear",
            lua = """
            -- @widget countdown
            -- @uses reminders
            local r = reminders.list()[1]
            if r then
              widget.show{
                kind = "countdown",
                to = r.at,
                label = r.text,
              }
            else
              widget.clear()
            end
            """,
            js = """
            // @widget countdown
            // @uses reminders
            const r = reminders.list()[0];
            if (r) {
              widget.show({
                kind: "countdown",
                to: r.at,
                label: r.text,
              });
            } else {
              widget.clear();
            }
            """,
        )
        add(
            "page.show", "page.log",
            lua = """
            -- @page
            local p = {
              title = "Weight",
              subtitle = "December",
              cards = { { kind = "list", items = {
                { title = "12 Dec", trailing = "78.4 kg" },
                { title = "10 Dec", trailing = "78.6 kg" },
                { title = "8 Dec", trailing = "78.9 kg" },
              } } },
              buttons = { { label = "Add", args = "add" } },
              previous = {
                label = "November",
                args = "month 11",
              },
              pager = "names",
            }
            -- A typed command opens no page.
            if not page.show(p) then page.log(p) end
            """,
            js = """
            // @page
            const p = {
              title: "Weight",
              subtitle: "December",
              cards: [{ kind: "list", items: [
                { title: "12 Dec", trailing: "78.4 kg" },
                { title: "10 Dec", trailing: "78.6 kg" },
                { title: "8 Dec", trailing: "78.9 kg" },
              ] }],
              buttons: [{ label: "Add", args: "add" }],
              previous: {
                label: "November",
                args: "month 11",
              },
              pager: "names",
            };
            // A typed command opens no page.
            if (!page.show(p)) page.log(p);
            """,
        )
        add(
            "form.error",
            lua = """
            -- In the run that a form's Save starts.
            local v = event and event.values
            if v then
              if v.goal < 1 then
                return form.error("At least 1", "goal")
              end
              store.set("goal", tostring(v.goal))
            end
            """,
            js = """
            // In the run that a form's Save starts.
            const v = event && event.values;
            if (v) {
              if (v.goal < 1) {
                return form.error("At least 1", "goal");
              }
              store.set("goal", String(v.goal));
            }
            """,
        )
        add(
            "shader.give",
            lua = """
            -- @gives battery
            -- @on charger, unplug
            local b = device.battery()
            if b.level then
              shader.give("battery", b.level / 100)
            end
            """,
            js = """
            // @gives battery
            // @on charger, unplug
            const b = device.battery();
            if (b.level !== null) {
              shader.give("battery", b.level / 100);
            }
            """,
        )
        add(
            "shader.play",
            lua = """
            -- @uses effects, todos
            local open = 0
            for _, t in ipairs(todos.list()) do
              if not t.done then open = open + 1 end
            end
            if open == 0 then
              shader.play("hearts", 3)
            end
            """,
            js = """
            // @uses effects, todos
            const open = todos.list().filter((t) => !t.done);
            if (open.length === 0) {
              shader.play("hearts", 3);
            }
            """,
        )
        add(
            "shader.redraw",
            lua = """
            -- @every 1h
            shader.redraw()
            """,
            js = """
            // @every 1h
            shader.redraw();
            """,
        )
        add(
            "shader.picture",
            lua = """
            -- @command
            -- @uses wallpaper
            local p, why = shader.picture{
              shader = "pond",
              value = "42 km",
              label = "Lisbon to Sintra",
              lines = { "Saturday, 08:00" },
            }
            if not p then return log(why) end
            wallpaper.set(p.file)
            """,
            js = """
            // @command
            // @uses wallpaper
            const p = shader.picture({
              shader: "pond",
              value: "42 km",
              label: "Lisbon to Sintra",
              lines: ["Saturday, 08:00"],
            });
            if (p) wallpaper.set(p.file);
            """,
        )
        add(
            "tty.screen",
            lua = """
            -- @uses tty
            tty.screen{
              fps = 1,
              frame = function(g)
                local now = os.date("%H:%M:%S")
                local col = (g.cols - #now) // 2
                g.clear()
                g.put(col, g.rows // 2, now, "accent")
              end,
            }
            """,
            js = """
            // @uses tty
            tty.screen({
              fps: 1,
              frame(g) {
                const now = new Date().toTimeString().slice(0, 8);
                const col = Math.floor((g.cols - 8) / 2);
                g.clear();
                g.put(col, Math.floor(g.rows / 2), now, "accent");
              },
            });
            """,
        )
        add(
            "sleep",
            lua = """
            local line = log("Starting…")
            for left = 3, 1, -1 do
              line.set("Starting in " .. left .. " s")
              sleep(1)
            end
            line.set("Started")
            """,
            js = """
            const line = log("Starting…");
            for (let left = 3; left > 0; left--) {
              line.set(`Starting in ${'$'}{left} s`);
              await sleep(1);
            }
            line.set("Started");
            """,
        )
        add(
            "print",
            lua = """
            local b = device.battery()
            print("Battery", b.level, b.charging)
            """,
        )
        add(
            "require",
            lua = """
            -- @modules forecast
            -- forecast.lua ends with: return { today = … }
            local forecast = require("forecast")
            log(forecast.today("Tokyo"))
            """,
            js = """
            // @modules forecast
            // forecast.js ends with: exports.today = …
            const forecast = require("forecast");
            log(forecast.today("Tokyo"));
            """,
        )
        add(
            "console.log",
            js = """
            const b = device.battery();
            console.log("Battery", b.level, b.charging);
            """,
        )
        add(
            "console.error",
            js = """
            // @option goal 8 Glasses a day
            const goal = Number(options.goal);
            if (goal > 0) {
              log(`${'$'}{goal} glasses a day`);
            } else {
              console.error("The goal must be above 0");
            }
            """,
        )
        add(
            "args",
            lua = """
            -- @command
            -- @usage [add <text>]
            if args[1] == "add" then
              local idea = table.concat(args, " ", 2)
              store.set("idea", idea)
              log("Saved", idea)
            else
              log("Last idea", store.get("idea") or "None")
            end
            """,
            js = """
            // @command
            // @usage [add <text>]
            if (args[0] === "add") {
              const idea = args.slice(1).join(" ");
              store.set("idea", idea);
              log("Saved", idea);
            } else {
              log("Last idea", store.get("idea") ?? "None");
            }
            """,
        )
        add(
            "argline",
            lua = """
            -- @command
            -- @usage [<city>]
            local city = argline ~= "" and argline
              or "London"
            log("The weather in " .. city)
            """,
            js = """
            // @command
            // @usage [<city>]
            const city = argline || "London";
            log("The weather in " + city);
            """,
        )
        add(
            "event",
            lua = """
            -- @on charger, unplug
            if event and event.name == "charger" then
              log("Charging from " .. event.level .. "%")
            elseif event and event.name == "unplug" then
              log("Unplugged at " .. event.level .. "%")
            end
            """,
            js = """
            // @on charger, unplug
            if (event && event.name === "charger") {
              log(`Charging from ${'$'}{event.level}%`);
            } else if (event && event.name === "unplug") {
              log(`Unplugged at ${'$'}{event.level}%`);
            }
            """,
        )
        add(
            "options",
            lua = """
            -- @option city Tokyo The city to show
            -- @option days 3 How many days
            local days = tonumber(options.days) or 3
            log(options.city, days .. " days")
            """,
            js = """
            // @option city Tokyo The city to show
            // @option days 3 How many days
            const days = Number(options.days) || 3;
            log(options.city, `${'$'}{days} days`);
            """,
        )
        add(
            "http.get",
            lua = """
            -- @uses internet
            local ok, r = pcall(http.get,
              "https://api.github.com/repos/neovim/neovim")
            if not ok then
              return log("Couldn't load it", r)
            end
            if not r.ok then
              return log("Couldn't load it",
                "HTTP " .. r.status)
            end
            local repo = json.decode(r.body)
            log("neovim", repo.stargazers_count .. " stars")
            """,
            js = """
            // @uses internet
            try {
              const r = await http.get(
                "https://api.github.com/repos/neovim/neovim",
              );
              if (!r.ok) throw new Error("HTTP " + r.status);
              const repo = JSON.parse(r.body);
              log("neovim", `${'$'}{repo.stargazers_count} stars`);
            } catch (e) {
              log("Couldn't load it", e.message);
            }
            """,
        )
        add(
            "http.cached",
            lua = """
            -- @uses internet
            -- One request every 6 hours at most.
            local r = http.cached(
              "https://open.er-api.com/v6/latest/USD",
              6 * 3600
            )
            if not r.ok then error("HTTP " .. r.status) end
            local rates = json.decode(r.body).rates
            log("1 USD", rates.JPY .. " JPY")
            """,
            js = """
            // @uses internet
            // One request every 6 hours at most.
            const r = await http.cached(
              "https://open.er-api.com/v6/latest/USD",
              6 * 3600,
            );
            if (!r.ok) throw new Error("HTTP " + r.status);
            const { rates } = JSON.parse(r.body);
            log("1 USD", `${'$'}{rates.JPY} JPY`);
            """,
        )
        add(
            "http.request",
            lua = """
            -- @uses internet
            local r = http.request{
              url = "https://httpbin.org/post",
              method = "POST",
              body = { text = "Backup done" }, -- as JSON
              timeout = 30,
            }
            if not r.ok then error("HTTP " .. r.status) end
            log("Sent", json.decode(r.body).json.text)
            """,
            js = """
            // @uses internet
            const r = await http.request({
              url: "https://httpbin.org/post",
              method: "POST",
              body: { text: "Backup done" }, // as JSON
              timeout: 30,
            });
            if (!r.ok) throw new Error("HTTP " + r.status);
            log("Sent", JSON.parse(r.body).json.text);
            """,
        )
        add(
            "rss.fetch",
            lua = """
            -- @uses internet
            local ok, feed = pcall(rss.fetch,
              "https://lobste.rs/rss")
            if not ok then
              return log("Couldn't load the feed", feed)
            end
            for i, item in ipairs(feed.items) do
              if i > 5 then break end
              log(item.title, { url = item.link })
            end
            """,
            js = """
            // @uses internet
            try {
              const feed = await rss.fetch(
                "https://lobste.rs/rss",
              );
              for (const item of feed.items.slice(0, 5)) {
                log(item.title, { url: item.link });
              }
            } catch (e) {
              log("Couldn't load the feed", e.message);
            }
            """,
        )
        add(
            "rss.fresh",
            lua = """
            -- @uses internet
            -- @every 1h
            -- @notify
            local feed = rss.fresh("https://lobste.rs/rss")
            local n = #feed.items
            if n > 0 then
              notify(n .. " new stories",
                feed.items[1].title,
                { url = feed.items[1].link })
            end
            """,
            js = """
            // @uses internet
            // @every 1h
            // @notify
            const feed = await rss.fresh("https://lobste.rs/rss");
            const n = feed.items.length;
            if (n > 0) {
              const first = feed.items[0];
              notify(`${'$'}{n} new stories`, first.title,
                { url: first.link });
            }
            """,
        )
        add(
            "rss.parse",
            lua = """
            -- @uses internet
            -- The feed, loaded once an hour at most.
            local r = http.cached(
              "https://lobste.rs/rss", 3600)
            if not r.ok then error("HTTP " .. r.status) end
            local feed = rss.parse(r.body)
            log(feed.title, #feed.items .. " stories")
            """,
            js = """
            // @uses internet
            // The feed, loaded once an hour at most.
            const r = await http.cached(
              "https://lobste.rs/rss", 3600);
            if (!r.ok) throw new Error("HTTP " + r.status);
            const feed = rss.parse(r.body);
            log(feed.title, `${'$'}{feed.items.length} stories`);
            """,
        )
        add(
            "http.base64",
            lua = """
            -- @uses internet
            -- @connects httpbin.org
            local zip = files.zip(true, {
              { name = "hello.txt", text = "Hello" },
            })
            local r = http.request{
              url = "https://httpbin.org/post",
              method = "POST",
              body = { name = "hello.zip",
                content = http.base64(zip) },
            }
            log(r.ok and "Sent" or "HTTP " .. r.status)
            """,
            js = """
            // @uses internet
            // @connects httpbin.org
            const zip = files.zip(true, [
              { name: "hello.txt", text: "Hello" },
            ]);
            const r = await http.request({
              url: "https://httpbin.org/post",
              method: "POST",
              body: { name: "hello.zip",
                content: http.base64(zip) },
            });
            log(r.ok ? "Sent" : "HTTP " + r.status);
            """,
        )
        add(
            "db.query", "db.exec",
            lua = """
            db.exec("CREATE TABLE IF NOT EXISTS weight" ..
              " (day TEXT PRIMARY KEY, kg REAL)")
            db.exec("INSERT OR REPLACE INTO weight" ..
              " VALUES (?, ?)", { os.date("%Y-%m-%d"), 71.4 })
            local rows = db.query("SELECT day, kg FROM weight" ..
              " ORDER BY day DESC LIMIT ?", { 7 })
            for _, r in ipairs(rows) do
              log(r.day, r.kg .. " kg")
            end
            """,
            js = """
            db.exec("CREATE TABLE IF NOT EXISTS weight" +
              " (day TEXT PRIMARY KEY, kg REAL)");
            const day = new Date().toISOString().slice(0, 10);
            db.exec("INSERT OR REPLACE INTO weight" +
              " VALUES (?, ?)", [day, 71.4]);
            const rows = db.query("SELECT day, kg FROM weight" +
              " ORDER BY day DESC LIMIT ?", [7]);
            for (const r of rows) log(r.day, r.kg + " kg");
            """,
        )
        add(
            "db.batch",
            lua = """
            db.exec("CREATE TABLE IF NOT EXISTS steps" ..
              " (day TEXT PRIMARY KEY, n INTEGER)")
            local n = db.batch(
              "INSERT OR REPLACE INTO steps VALUES (?, ?)",
              { { "2026-12-20", 8120 },
                { "2026-12-21", 6540 } })
            log(n .. " days saved")
            """,
            js = """
            db.exec("CREATE TABLE IF NOT EXISTS steps" +
              " (day TEXT PRIMARY KEY, n INTEGER)");
            const n = db.batch(
              "INSERT OR REPLACE INTO steps VALUES (?, ?)",
              [["2026-12-20", 8120], ["2026-12-21", 6540]]);
            log(n + " days saved");
            """,
        )
        add(
            "db.transaction",
            lua = """
            -- Changes a table once, for a newer version.
            local v = db.query("PRAGMA user_version")[1]
            if v.user_version < 1 then
              db.transaction(function()
                db.exec("CREATE TABLE rides (km REAL)")
                db.exec("PRAGMA user_version = 1")
              end)
            end
            log("Ready")
            """,
            js = """
            // Changes a table once, for a newer version.
            const v = db.query("PRAGMA user_version")[0];
            if (v.user_version < 1) {
              db.transaction(() => {
                db.exec("CREATE TABLE rides (km REAL)");
                db.exec("PRAGMA user_version = 1");
              });
            }
            log("Ready");
            """,
        )
        add(
            "db.load", "setup.step",
            lua = """
            -- @data words.json
            -- @setup
            if event and event.name == "setup" then
              db.exec("CREATE TABLE data.words" ..
                " (word TEXT PRIMARY KEY, meaning TEXT)")
              setup.step("Reading words")
              local n = db.load("words.json",
                "INSERT INTO data.words VALUES (?, ?)",
                { "word", "meaning" })
              log(n .. " words")
            end
            """,
            js = """
            // @data words.json
            // @setup
            if (event?.name === "setup") {
              db.exec("CREATE TABLE data.words" +
                " (word TEXT PRIMARY KEY, meaning TEXT)");
              setup.step("Reading words");
              const n = db.load("words.json",
                "INSERT INTO data.words VALUES (?, ?)",
                ["word", "meaning"]);
              log(n + " words");
            }
            """,
        )
        add(
            "db.read",
            lua = """
            -- @command
            -- @data tips.json
            local tips = json.decode(db.read("tips.json"))
            log(tips[1])
            """,
            js = """
            // @command
            // @data tips.json
            const tips = JSON.parse(db.read("tips.json"));
            log(tips[0]);
            """,
        )
        add(
            "db.size", "db.export",
            lua = """
            -- @command
            -- @uses files
            db.exec("CREATE TABLE IF NOT EXISTS seen (id TEXT)")
            db.export("seen.db")
            log("Saved seen.db", db.size() .. " bytes")
            """,
            js = """
            // @command
            // @uses files
            db.exec("CREATE TABLE IF NOT EXISTS seen (id TEXT)");
            db.export("seen.db");
            log("Saved seen.db", db.size() + " bytes");
            """,
        )
        add(
            "store.get", "store.set",
            lua = """
            local runs = tonumber(store.get("runs")) or 0
            runs = runs + 1
            store.set("runs", tostring(runs))
            log("Run " .. runs)
            """,
            js = """
            const runs = Number(store.get("runs") ?? 0) + 1;
            store.set("runs", String(runs));
            log(`Run ${'$'}{runs}`);
            """,
        )
        add(
            "secrets.get",
            lua = """
            -- @uses internet
            -- @secret API_KEY api.example.com Your key
            local key = secrets.get("API_KEY")
            if not key then
              return log("Set API_KEY in the plugin's sheet")
            end
            local r = http.get(
              "https://api.example.com/me",
              { Authorization = "Bearer " .. key }
            )
            log(r.ok and "Signed in" or "HTTP " .. r.status)
            """,
            js = """
            // @uses internet
            // @secret API_KEY api.example.com Your key
            const key = secrets.get("API_KEY");
            if (!key) {
              return log("Set API_KEY in the plugin's sheet");
            }
            const r = await http.get(
              "https://api.example.com/me",
              { Authorization: "Bearer " + key },
            );
            log(r.ok ? "Signed in" : "HTTP " + r.status);
            """,
        )
        add(
            "clipboard.get", "clipboard.set",
            lua = """
            -- @command
            -- @uses clipboard
            local text = clipboard.get()
            if not text then
              return log("Copy a text first")
            end
            clipboard.set(text:upper())
            log("Copied in capitals")
            """,
            js = """
            // @command
            // @uses clipboard
            const text = clipboard.get();
            if (!text) {
              return log("Copy a text first");
            }
            clipboard.set(text.toUpperCase());
            log("Copied in capitals");
            """,
        )
        add(
            "device.battery",
            lua = """
            local b = device.battery()
            log(
              "Battery " .. (b.level or "?") .. "%",
              b.charging and "Charging" or "On battery"
            )
            """,
            js = """
            const b = device.battery();
            log(
              `Battery ${'$'}{b.level ?? "?"}%`,
              b.charging ? "Charging" : "On battery",
            );
            """,
        )
        add(
            "device.network",
            lua = """
            if device.network() == "wifi" then
              log("On Wi-Fi", "Loading the pictures too")
            else
              log("Not on Wi-Fi", "Loading the text only")
            end
            """,
            js = """
            if (device.network() === "wifi") {
              log("On Wi-Fi", "Loading the pictures too");
            } else {
              log("Not on Wi-Fi", "Loading the text only");
            }
            """,
        )
        add(
            "device.vpn",
            lua = """
            if device.vpn() then
              log("The VPN is on", "Over " .. device.network())
            else
              log("The VPN is off")
            end
            """,
            js = """
            if (device.vpn()) {
              log("The VPN is on", `Over ${'$'}{device.network()}`);
            } else {
              log("The VPN is off");
            }
            """,
        )
        add(
            "device.unlocks",
            lua = """
            local week, total = device.unlocks(7), 0
            for _, n in ipairs(week) do
              total = total + n
            end
            log(
              device.unlocks() .. " unlocks today",
              total .. " in the last " .. #week .. " days"
            )
            """,
            js = """
            const week = device.unlocks(7);
            const total = week.reduce((a, n) => a + n, 0);
            log(
              `${'$'}{device.unlocks()} unlocks today`,
              `${'$'}{total} in the last ${'$'}{week.length} days`,
            );
            """,
        )
        add(
            "device.unlockLimit",
            lua = """
            local limit = device.unlockLimit()
            if limit then
              local left = limit - device.unlocks()
              log(math.max(left, 0) .. " unlocks left today")
            else
              log("No unlock limit is set")
            end
            """,
            js = """
            const limit = device.unlockLimit();
            if (limit !== null) {
              const left = limit - device.unlocks();
              log(`${'$'}{Math.max(left, 0)} unlocks left today`);
            } else {
              log("No unlock limit is set");
            }
            """,
        )
        add(
            "device.dnd", "device.setDnd",
            lua = """
            -- @uses dnd
            local on = device.dnd() ~= "off"
            if device.setDnd(on and "off" or "priority") then
              log("Do Not Disturb " .. (on and "off" or "on"))
            else
              log("No access", "Type allow dnd first")
            end
            """,
            js = """
            // @uses dnd
            const on = device.dnd() !== "off";
            if (device.setDnd(on ? "off" : "priority")) {
              log("Do Not Disturb " + (on ? "off" : "on"));
            } else {
              log("No access", "Type allow dnd first");
            }
            """,
        )
        add(
            "device.work", "device.setWork",
            lua = """
            -- @uses work
            local state = device.work()
            if not state then
              return log("No work profile")
            end
            local resume = state == "paused"
            if device.setWork(resume) then
              log(resume and "Work resumed" or "Work paused")
            else
              log("Android refused")
            end
            """,
            js = """
            // @uses work
            const state = device.work();
            if (!state) return log("No work profile");
            const resume = state === "paused";
            if (device.setWork(resume)) {
              log(resume ? "Work resumed" : "Work paused");
            } else {
              log("Android refused");
            }
            """,
        )
        add(
            "apps.list",
            lua = """
            -- @uses apps
            local all, other = apps.list(), 0
            for _, app in ipairs(all) do
              if app.profile == "other" then
                other = other + 1
              end
            end
            log(#all .. " apps", other .. " in other profiles")
            """,
            js = """
            // @uses apps
            const all = apps.list();
            const other = all.filter(
              (app) => app.profile === "other",
            );
            log(
              `${'$'}{all.length} apps`,
              `${'$'}{other.length} in other profiles`,
            );
            """,
        )
        add(
            "notifications.recent",
            lua = """
            -- @uses notifications
            for _, n in ipairs(notifications.recent(5)) do
              local at = fmt.clock(n.time)
              log(at .. " " .. n.app, n.title)
            end
            """,
            js = """
            // @uses notifications
            for (const n of notifications.recent(5)) {
              const at = fmt.clock(n.time);
              log(`${'$'}{at} ${'$'}{n.app}`, n.title);
            }
            """,
        )
        add(
            "todos.list",
            lua = """
            -- @uses todos
            for _, t in ipairs(todos.list()) do
              if not t.done then
                log(t.text, t.due and fmt.day(t.due))
              end
            end
            """,
            js = """
            // @uses todos
            for (const t of todos.list()) {
              if (!t.done) {
                log(t.text, t.due ? fmt.day(t.due) : null);
              }
            }
            """,
        )
        add(
            "todos.setDone",
            lua = """
            -- @uses todos
            -- @widget list
            if args[1] == "tick" then -- a tap on a row
              todos.setDone(args[2], true)
            end
            local rows = {}
            for i, t in ipairs(todos.list()) do
              rows[i] = { title = t.text, done = t.done,
                tap = { args = "tick " .. t.id } }
            end
            widget.show{ kind = "list", items = rows }
            """,
            js = """
            // @uses todos
            // @widget list
            if (args[0] === "tick") { // a tap on a row
              todos.setDone(args[1], true);
            }
            const rows = todos.list().map((t) => ({
              title: t.text,
              done: t.done,
              tap: { args: `tick ${'$'}{t.id}` },
            }));
            widget.show({ kind: "list", items: rows });
            """,
        )
        add(
            "todos.add",
            lua = """
            -- @uses add
            local tomorrow = os.time() + 86400
            todos.add("Pay the water bill", {
              due = tomorrow, allDay = true, tags = { "home" },
            })
            log("Added", fmt.day(tomorrow))
            """,
            js = """
            // @uses add
            const tomorrow = Date.now() / 1000 + 86400;
            todos.add("Pay the water bill", {
              due: tomorrow, allDay: true, tags: ["home"],
            });
            log("Added", fmt.day(tomorrow));
            """,
        )
        add(
            "notes.list",
            lua = """
            -- @uses notes
            for _, n in ipairs(notes.list(3)) do
              local first = n.text:match("[^\n]+")
              log(first or "Empty", fmt.day(n.created))
            end
            """,
            js = """
            // @uses notes
            for (const n of notes.list(3)) {
              const first = n.text.split("\n")[0];
              log(first || "Empty", fmt.day(n.created));
            }
            """,
        )
        add(
            "notes.add",
            lua = """
            -- @uses add
            local text = "- release is out\n- docs next"
            notes.add(text, { title = "Standup" })
            log("Note added")
            """,
            js = """
            // @uses add
            const text = "- release is out\n- docs next";
            notes.add(text, { title: "Standup" });
            log("Note added");
            """,
        )
        add(
            "reminders.list",
            lua = """
            -- @uses reminders
            for _, r in ipairs(reminders.list()) do
              local at = fmt.day(r.at) .. " "
                .. fmt.clock(r.at)
              if r.repeats then
                at = at .. ", " .. r.repeats
              end
              log(r.text, at)
            end
            """,
            js = """
            // @uses reminders
            for (const r of reminders.list()) {
              let at = `${'$'}{fmt.day(r.at)} ${'$'}{fmt.clock(r.at)}`;
              if (r.repeats) at += ", " + r.repeats;
              log(r.text, at);
            }
            """,
        )
        add(
            "reminders.add",
            lua = """
            -- @uses add
            local at = os.time() + 3600
            reminders.add("Take the bread out", at)
            log("Reminder set", fmt.clock(at))
            """,
            js = """
            // @uses add
            const at = Date.now() / 1000 + 3600;
            reminders.add("Take the bread out", at);
            log("Reminder set", fmt.clock(at));
            """,
        )
        add(
            "calendar.events",
            lua = """
            -- @uses calendar
            for _, e in ipairs(calendar.events(2)) do
              local at = e.allDay and "all day"
                or fmt.clock(e.starts)
              log(e.title, fmt.day(e.starts) .. ", " .. at)
            end
            """,
            js = """
            // @uses calendar
            for (const e of calendar.events(2)) {
              const at = e.allDay ? "all day"
                : fmt.clock(e.starts);
              log(e.title, `${'$'}{fmt.day(e.starts)}, ${'$'}{at}`);
            }
            """,
        )
        add(
            "feeds.unread",
            lua = """
            -- @uses internet, feeds
            for _, item in ipairs(feeds.unread(5)) do
              log(item.title, item.feed, { url = item.link })
            end
            """,
            js = """
            // @uses internet, feeds
            for (const item of feeds.unread(5)) {
              log(item.title, item.feed, { url: item.link });
            }
            """,
        )
        add(
            "usage.today",
            lua = """
            -- @uses usage
            local today = usage.today(3)
            if not today then
              return log("No usage access")
            end
            local rows = {}
            for i, a in ipairs(today.apps) do
              rows[i] = { a.app, a.seconds,
                fmt.duration(a.seconds) }
            end
            log(fmt.duration(today.total), fmt.bars(rows))
            """,
            js = """
            // @uses usage
            const today = usage.today(3);
            if (!today) return log("No usage access");
            const rows = today.apps.map(
              (a) => [a.app, a.seconds, fmt.duration(a.seconds)],
            );
            log(fmt.duration(today.total), fmt.bars(rows));
            """,
        )
        add(
            "usage.days",
            lua = """
            -- @uses usage
            local days = usage.days(7)
            if not days or #days == 0 then
              return log("No usage data")
            end
            local total = 0
            for _, seconds in ipairs(days) do
              total = total + seconds
            end
            log("Screen time a day",
              fmt.duration(total // #days))
            """,
            js = """
            // @uses usage
            const days = usage.days(7);
            if (!days || days.length === 0) {
              return log("No usage data");
            }
            const total = days.reduce((a, s) => a + s, 0);
            log(
              "Screen time a day",
              fmt.duration(total / days.length),
            );
            """,
        )
        add(
            "usage.data",
            lua = """
            -- @uses usage
            local today = usage.data()
            if not today then
              return log("No usage access")
            end
            local function gb(bytes)
              return string.format("%.2f GB", (bytes or 0) / 1e9)
            end
            log("Data today", "Mobile " .. gb(today.mobile)
              .. ", Wi-Fi " .. gb(today.wifi))
            """,
            js = """
            // @uses usage
            const today = usage.data();
            if (!today) return log("No usage access");
            const gb = (bytes) =>
              ((bytes ?? 0) / 1e9).toFixed(2) + " GB";
            log("Data today", `Mobile ${'$'}{gb(today.mobile)}`
              + `, Wi-Fi ${'$'}{gb(today.wifi)}`);
            """,
        )
        add(
            "usage.unused",
            lua = """
            -- @uses usage
            local unused = usage.unused(60)
            if not unused then
              return log("No usage access")
            end
            for _, a in ipairs(unused) do
              log(a.app, a.days
                and "Not opened for " .. a.days .. " days"
                or "No use recorded")
            end
            """,
            js = """
            // @uses usage
            const unused = usage.unused(60);
            if (!unused) return log("No usage access");
            for (const a of unused) {
              log(a.app, a.days !== null
                ? `Not opened for ${'$'}{a.days} days`
                : "No use recorded");
            }
            """,
        )
        add(
            "usage.summary",
            lua = """
            -- @uses usage
            local s = usage.summary("month")
            if not s then
              return log("No usage access")
            end
            local rows = {}
            for i, r in ipairs(s.rows) do
              rows[i] = { fmt.day(r.from), r.perDay,
                fmt.duration(r.perDay) }
            end
            log("Screen time a day, by month",
              fmt.bars(rows))
            """,
            js = """
            // @uses usage
            const s = usage.summary("month");
            if (!s) return log("No usage access");
            const rows = s.rows.map(
              (r) => [
                fmt.day(r.from), r.perDay,
                fmt.duration(r.perDay),
              ],
            );
            log(
              "Screen time a day, by month",
              fmt.bars(rows),
            );
            """,
        )
        add(
            "launcher.run",
            lua = """
            -- @command
            -- @uses commands
            if launcher.run("weather") then
              launcher.run("agenda")
            end
            """,
            js = """
            // @command
            // @uses commands
            if (launcher.run("weather")) {
              launcher.run("agenda");
            }
            """,
        )
        add(
            "termux.run",
            lua = """
            -- @uses termux
            local ok, r = pcall(termux.run,
              "df -h /sdcard", { timeout = 20 })
            if not ok then
              return log("Termux didn't run it", r)
            end
            if r.code ~= 0 then
              return log("It failed", r.stderr)
            end
            log("Storage", r.stdout, { mono = "1" })
            """,
            js = """
            // @uses termux
            try {
              const r = await termux.run(
                "df -h /sdcard", { timeout: 20 });
              if (r.code !== 0) throw new Error(r.stderr);
              log("Storage", r.stdout, { mono: "1" });
            } catch (e) {
              log("Termux didn't run it", e.message);
            }
            """,
        )
        add(
            "backup.text",
            lua = """
            -- @uses internet, backup
            -- @secret DAV_PASSWORD dav.example.com Password
            local r = http.request{
              url = "https://dav.example.com/backup.json",
              method = "PUT",
              body = backup.text(),
              auth = { user = "me",
                password = secrets.get("DAV_PASSWORD") },
              timeout = 60,
            }
            if not r.ok then error("HTTP " .. r.status) end
            log("Backup uploaded")
            """,
            js = """
            // @uses internet, backup
            // @secret DAV_PASSWORD dav.example.com Password
            const r = await http.request({
              url: "https://dav.example.com/backup.json",
              method: "PUT",
              body: backup.text(),
              auth: { user: "me",
                password: secrets.get("DAV_PASSWORD") },
              timeout: 60,
            });
            if (!r.ok) throw new Error("HTTP " + r.status);
            log("Backup uploaded");
            """,
        )
        add(
            "backup.zip",
            lua = """
            -- @uses internet, backup
            -- @secret DAV_PASSWORD dav.example.com Password
            local r = http.request{
              url = "https://dav.example.com/backup.zip",
              method = "PUT",
              file = backup.zip().file,
              auth = { user = "me",
                password = secrets.get("DAV_PASSWORD") },
              timeout = 60,
            }
            if not r.ok then error("HTTP " .. r.status) end
            log("Backup uploaded")
            """,
            js = """
            // @uses internet, backup
            // @secret DAV_PASSWORD dav.example.com Password
            const r = await http.request({
              url: "https://dav.example.com/backup.zip",
              method: "PUT",
              file: backup.zip().file,
              auth: { user: "me",
                password: secrets.get("DAV_PASSWORD") },
              timeout: 60,
            });
            if (!r.ok) throw new Error("HTTP " + r.status);
            log("Backup uploaded");
            """,
        )
        add(
            "backup.files",
            lua = """
            -- @command
            -- @uses backup
            local b = backup.files()
            for _, f in ipairs(b.files) do
              log(f.name, f.size .. " bytes")
            end
            for _, name in ipairs(b.left) do
              log("Not in the backup", name)
            end
            """,
            js = """
            // @command
            // @uses backup
            const b = backup.files();
            for (const f of b.files) {
              log(f.name, f.size + " bytes");
            }
            for (const name of b.left) {
              log("Not in the backup", name);
            }
            """,
        )
        add(
            "schedule.at",
            lua = """
            -- @command
            -- @uses schedule
            -- @notify
            if event and event.name == "schedule" then
              return notify("Laundry", "The machine is done")
            end
            local at = os.time() + 45 * 60
            local ok, why = pcall(schedule.at, at,
              { id = "laundry" })
            log(ok and "Laundry at " .. fmt.clock(at) or why)
            """,
            js = """
            // @command
            // @uses schedule
            // @notify
            if (event && event.name === "schedule") {
              return notify("Laundry", "The machine is done");
            }
            const at = Date.now() / 1000 + 45 * 60;
            try {
              schedule.at(at, { id: "laundry" });
              log("Laundry at " + fmt.clock(at));
            } catch (e) {
              log(e.message);
            }
            """,
        )
        add(
            "schedule.list",
            lua = """
            -- @uses schedule
            for _, run in ipairs(schedule.list()) do
              log(run.id, fmt.day(run.at) .. " "
                .. fmt.clock(run.at))
            end
            """,
            js = """
            // @uses schedule
            for (const run of schedule.list()) {
              log(run.id,
                `${'$'}{fmt.day(run.at)} ${'$'}{fmt.clock(run.at)}`);
            }
            """,
        )
        add(
            "schedule.cancel",
            lua = """
            -- @command
            -- @uses schedule
            if args[1] == "stop" then
              local was = schedule.cancel("laundry")
              log(was and "Canceled" or "Nothing was set")
            end
            """,
            js = """
            // @command
            // @uses schedule
            if (args[0] === "stop") {
              const was = schedule.cancel("laundry");
              log(was ? "Canceled" : "Nothing was set");
            }
            """,
        )
        add(
            "files.list",
            lua = """
            -- @command
            -- @uses files
            for _, file in ipairs(files.list()) do
              log(file.name, "Changed "
                .. fmt.ago(file.changed))
            end
            """,
            js = """
            // @command
            // @uses files
            for (const file of files.list()) {
              log(file.name,
                "Changed " + fmt.ago(file.changed));
            }
            """,
        )
        add(
            "files.read",
            lua = """
            -- @command
            -- @uses files
            local ok, text = pcall(files.read, "list.txt")
            log(ok and text or "No list yet")
            """,
            js = """
            // @command
            // @uses files
            try {
              log(files.read("list.txt"));
            } catch (e) {
              log("No list yet");
            }
            """,
        )
        add(
            "files.write",
            lua = """
            -- @command
            -- @uses files
            local level = device.battery().level
            files.write("battery.txt", level .. "%")
            log("Saved battery.txt")
            """,
            js = """
            // @command
            // @uses files
            const level = device.battery().level;
            files.write("battery.txt", level + "%");
            log("Saved battery.txt");
            """,
        )
        add(
            "files.delete",
            lua = """
            -- @command
            -- @uses files
            local was = files.delete("battery.txt")
            log(was and "Deleted" or "It wasn't there")
            """,
            js = """
            // @command
            // @uses files
            const was = files.delete("battery.txt");
            log(was ? "Deleted" : "It wasn't there");
            """,
        )
        add(
            "files.zip",
            lua = """
            -- @command
            -- @uses files
            files.zip("notes.zip", {
              { name = "today.txt", text = "Water the plants" },
              { name = "old/list.txt", text = "Milk, bread" },
            })
            log("Saved notes.zip")
            """,
            js = """
            // @command
            // @uses files
            files.zip("notes.zip", [
              { name: "today.txt", text: "Water the plants" },
              { name: "old/list.txt", text: "Milk, bread" },
            ]);
            log("Saved notes.zip");
            """,
        )
        add(
            "wallpaper.set",
            lua = """
            -- @command
            -- @connects picsum.photos *.picsum.photos
            -- @uses internet, wallpaper
            local r = http.request{
              url = "https://picsum.photos/1080/2400",
              save = true, -- for this run only
            }
            if not r.ok then error("HTTP " .. r.status) end
            wallpaper.set(r.file, { where = "lock" })
            log("The lock screen has a new picture")
            """,
            js = """
            // @command
            // @connects picsum.photos *.picsum.photos
            // @uses internet, wallpaper
            const r = await http.request({
              url: "https://picsum.photos/1080/2400",
              save: true, // for this run only
            });
            if (!r.ok) throw new Error("HTTP " + r.status);
            wallpaper.set(r.file, { where: "lock" });
            log("The lock screen has a new picture");
            """,
        )
        add(
            "web.open",
            lua = """
            -- @uses internet
            -- @command
            -- @option page https://example.com Page to open
            if not web.open(options.page) then
              log("Open the page", { url = options.page })
            end
            """,
            js = """
            // @uses internet
            // @command
            // @option page https://example.com Page to open
            if (!web.open(options.page)) {
              log("Open the page", { url: options.page });
            }
            """,
        )
        add(
            "json.encode", "json.decode",
            lua = """
            local list = json.decode(
              store.get("list") or "[]")
            list[#list + 1] = "milk"
            store.set("list", json.encode(list))
            log("Shopping", fmt.list(list))
            """,
        )
    }

    /** The example of the function or value [name] in [lang], or null when it has none here. */
    fun of(name: String, lang: ScriptLang): String? =
        byName[name]?.let { if (lang == ScriptLang.LUA) it.lua else it.js }

    /** The names with an example here. */
    val names: Set<String> get() = byName.keys
}
