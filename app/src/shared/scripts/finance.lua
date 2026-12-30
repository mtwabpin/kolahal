-- finance.lua: how money grows and shrinks over the years, each a drawing you move with a finger. No network, no permissions.
-- @command
-- @desc Money over the years, by moving it: what inflation takes, how savings compound, and why the first years of a home loan are mostly interest
-- @usage [inflation|compounding|loan]
-- @title Finance
-- @icon savings
-- @author Kolahal
-- @version 1.0
-- @page
-- @web lesson.css, lesson.js, inflation.html, compounding.html, loan.html
-- @tags finance, money, inflation, savings, compound interest, loan, mortgage, emi, learning
-- @requires 1.15.0
--
-- Usage:
--   gui finance            the lessons on their page
--   gui finance loan       one lesson
--   finance                the lessons and their formulas in the log
--   finance loan           one formula and its letters in the log
--
-- Built as Math is: each lesson is a web card with an .html file in web/, on top of lesson.css and lesson.js, which are
-- the same files as Math's. To add a lesson, add its file to @web and an entry to LESSONS. The colors of the letters here
-- are those they have in the lesson.

local LESSONS = {
  {
    id = "inflation", title = "Inflation", about = "The same money buys less each year",
    formula = "y = 100 · (1 + s)ᵗ / (1 + i)ᵗ",
    alt = "y = 100 · (1 + s)ᵗ / (1 + i)ᵗ. Prices and savings over the years, and ten loaves of bread: "
      .. "those the money still buys are filled.",
    letters = {
      { "y", "What the savings buy, in today's money" },
      { fmt.color("warn", "i"), "Inflation: how much prices go up in a year. 6% is 0.06" },
      { fmt.color("info", "s"), "The interest on the savings in a year. For cash it is 0" },
      { fmt.color("accent", "t"), "The years" },
      { "72", "72 divided by the inflation is about the years until prices double" },
    },
  },
  {
    id = "compounding", title = "Compounding", about = "Interest that earns interest, month after month",
    formula = "y = m · ((1 + i)ⁿ − 1) / i",
    alt = "y = m · ((1 + i)ⁿ − 1) / i. What 1,000 a month becomes in 40 years, in three layers: what was put in, "
      .. "the interest on it, and the interest on interest.",
    letters = {
      { "y", "What it has become" },
      { fmt.color("info", "m"), "What is put in at the end of each month, here 1,000" },
      { fmt.color("warn", "i"), "The interest of one month: a twelfth of r, the interest of a year" },
      { fmt.color("accent", "n"), "The months: 12 for each year" },
      { "w", "How many years later the dashed curve starts" },
      { fmt.color("bad", "Top layer"), "Interest on interest. It is the reason why early money grows most" },
    },
  },
  {
    id = "loan", title = "Home loan", about = "Why the first years are mostly interest",
    formula = "EMI = I + R",
    alt = "EMI = I + R. A bar for each year of a loan, all equally high. The first ones are mostly interest, "
      .. "the last ones mostly pay back the loan.",
    letters = {
      { "EMI", "Equated monthly installment: the payment, the same each month" },
      { fmt.color("bad", "I"), "Interest: a month's rate, r ÷ 12, times what is still owed" },
      { fmt.color("info", "R"), "Repaid: the rest of the EMI, the only part that lowers the loan" },
      { "Why", "At first all of it is owed, so I is large and little is left for R" },
      { "Later", "Each month a little less is owed, so I gets smaller and R larger" },
      { "Extra EMI", "It all goes to the loan. Early on, it saves the interest of many years" },
    },
  },
}

local asked = table.concat(args or {}, " "):lower()

-- Without a lesson's name: all of them.
if asked == "" then
  local items, rows = {}, {}
  for i, l in ipairs(LESSONS) do
    items[i] = { title = l.title, detail = l.about, tap = { args = l.id, page = "plugin", label = "Open " .. l.title } }
    rows[i] = { l.id, l.formula }
  end
  local shown = page.show{
    title = "Finance",
    subtitle = #LESSONS .. " lessons",
    cards = { { kind = "list", items = items } },
    staleAfter = 604800, -- a lesson doesn't get old
  }
  if not shown then log("Finance: " .. #LESSONS .. " lessons", fmt.table(rows)) end
  return
end

local at
for i, l in ipairs(LESSONS) do
  if asked == l.id or asked == l.title:lower() then at = i end
end
if not at then
  local ids = {}
  for i, l in ipairs(LESSONS) do ids[i] = l.id end
  return log("There is no lesson called " .. asked, "Lessons: " .. table.concat(ids, ", "))
end

local lesson = LESSONS[at]
local function turn(l) return l and { label = l.title, args = l.id } or nil end
local shown = page.show{
  title = "Finance",
  subtitle = lesson.title .. ", " .. at .. " of " .. #LESSONS,
  cards = {
    { kind = "web", alt = lesson.alt, file = lesson.id .. ".html" },
    { kind = "table", title = "What the letters mean", rows = lesson.letters, strong = 1 },
  },
  previous = turn(LESSONS[at - 1]),
  next = turn(LESSONS[at + 1]),
  staleAfter = 604800,
}
if not shown then
  log(lesson.title .. ": " .. lesson.formula, fmt.table(lesson.letters))
end
