-- math.lua: nine ideas of mathematics, each a drawing you move with a finger. No network, no permissions.
-- @command
-- @desc Math you understand by moving it: nine short lessons, from the circle and Pythagoras to slope, area and chance, each with a drawing to drag and three questions
-- @usage [sine|circle|pythagoras|line|parabola|slope|area|growth|chance]
-- @title Math
-- @icon function
-- @author Kolahal
-- @version 2.0
-- @page
-- @web lesson.css, lesson.js, sine.html, circle.html, pythagoras.html, line.html, parabola.html, slope.html, area.html, growth.html, chance.html
-- @tags math, mathematics, formula, geometry, algebra, calculus, probability, learning, school
-- @requires 1.15.0
--
-- Usage:
--   gui math               the lessons on their page
--   gui math pythagoras    one lesson
--   math                   the lessons and their formulas in the log
--   math pythagoras        one formula and its letters in the log
--
-- Each lesson is a web card: one .html file in web/, on top of lesson.css and lesson.js, which all lessons
-- share. To add one, put its file there, name it on the @web line and add an entry to LESSONS. The colors of
-- the letters here are those they have in the lesson.

local LESSONS = {
  {
    id = "sine", title = "Sine wave", about = "A turning point draws a wave",
    formula = "y = A sin(2πft + φ)",
    alt = "y = A sin(2πft + φ). A point goes round a circle, and its height at each moment draws a wave. "
      .. "Three sliders change the wave.",
    letters = {
      { "y", "The height of the point, above or below the middle" },
      { fmt.color("warn", "A"), "Amplitude: how far the wave goes up and down" },
      { "sin", "Sine: the height of a point on a circle of radius 1, at an angle" },
      { "2π", "One whole turn in radians, the same as 360°" },
      { fmt.color("info", "f"), "Frequency: the turns in one second, in hertz (Hz)" },
      { fmt.color("muted", "t"), "Time, in seconds" },
      { fmt.color("bad", "φ"), "Phase: the angle at which the point starts" },
    },
  },
  {
    id = "circle", title = "Circle", about = "Roll a wheel, and cut it into slices",
    formula = "C = 2πr, A = πr²",
    alt = "C = 2πr and A = πr². A wheel that rolls once round goes a little more than 3 of its widths. "
      .. "Its slices, side by side, make almost a rectangle, r tall and πr wide.",
    letters = {
      { fmt.color("bad", "C"), "Circumference: the way round the circle" },
      { fmt.color("info", "A"), "Area: how much is inside the circle" },
      { fmt.color("warn", "r"), "Radius: from the middle to the edge, half of the width" },
      { "π", "Pi, about 3.14: how many widths make the way round, in every circle" },
    },
  },
  {
    id = "pythagoras", title = "Pythagoras", about = "Two squares that fill a third",
    formula = "a² + b² = c²",
    alt = "a² + b² = c². In a triangle with a right angle, the squares on the two short sides, cut into five pieces, "
      .. "fill the square on the long side exactly.",
    letters = {
      { fmt.color("info", "a"), "One of the two sides at the right angle" },
      { fmt.color("warn", "b"), "The other side at the right angle" },
      { fmt.color("bad", "c"), "The long side, across from the right angle" },
      { "²", "Squared: a number times itself. It is the area of a square with that side" },
      { "√", "Square root: the number whose square this is" },
    },
  },
  {
    id = "line", title = "Straight line", about = "Two points make a line, and m and b say which",
    formula = "y = mx + b",
    alt = "y = mx + b. A straight line through two points. m is how far it goes up for each 1 across, "
      .. "and b is where it crosses the y axis.",
    letters = {
      { "x", "How far across, to the right of the middle" },
      { "y", "How far up the line is there" },
      { fmt.color("warn", "m"), "Slope: how far up the line goes for each 1 across. Below 0 it goes down" },
      { fmt.color("info", "b"), "Where the line crosses the y axis" },
    },
  },
  {
    id = "parabola", title = "Parabola", about = "Move and bend the curve of a thrown ball",
    formula = "y = a(x − h)² + k",
    alt = "y = a(x − h)² + k. A curve like the path of a thrown ball. It turns at the point (h, k), "
      .. "a says how steep it is, and its roots are where it crosses the x axis.",
    letters = {
      { fmt.color("warn", "a"), "How steep the curve is. Above 0 it opens up, below 0 down" },
      { fmt.color("info", "h"), "How far across the turning point is" },
      { fmt.color("bad", "k"), "How far up the turning point is" },
      { "x, y", "Any point of the curve: how far across, and how far up" },
      { "Root", "A place where y is 0, so the curve is on the x axis" },
    },
  },
  {
    id = "slope", title = "Slope of a curve", about = "Two points meet, and the line only touches",
    formula = "m = (f(x + h) − f(x)) / h",
    alt = "m = (f(x + h) − f(x)) / h. A line through two points of a curve. As the points come together, "
      .. "it turns into the tangent, and its slope into that of the curve.",
    letters = {
      { fmt.color("warn", "m"), "Slope: how far up the line goes for each 1 across" },
      { "f(x)", "The height of the curve at x. Here it is x² ÷ 2" },
      { fmt.color("bad", "x"), "Where the first point is" },
      { fmt.color("info", "h"), "How far across it is to the second point" },
      { "Tangent", "The line that touches the curve at x. Its slope is the curve's own there" },
    },
  },
  {
    id = "area", title = "Area under a curve", about = "Thin bars measure a round shape",
    formula = "A ≈ Σ y · w",
    alt = "A ≈ Σ y · w. Bars side by side under a curve. Their areas are easy to add up. "
      .. "The more and the thinner the bars, the closer their sum comes to the area under the curve.",
    letters = {
      { fmt.color("info", "A"), "The area under the curve, from 0 to the right edge" },
      { "Σ", "Sum: do this for every bar, and add it all up" },
      { "y", "How high the bar is. The curve here is y = x² ÷ 4" },
      { fmt.color("warn", "w"), "How wide each bar is" },
      { "≈", "About. With ever thinner bars it gets as close as you like" },
    },
  },
  {
    id = "growth", title = "Growth", about = "Doubling each day leaves a straight line behind",
    formula = "y = a · bˣ",
    alt = "y = a · bˣ. Each day there are b times as many as the day before. The curve starts slowly "
      .. "and then leaves the straight line, which adds the same each day, far behind.",
    letters = {
      { "y", "How many there are" },
      { fmt.color("info", "a"), "How many there are at the start, on day 0" },
      { fmt.color("warn", "b"), "How many times as many there are each day. 2 doubles, and 0.5 halves" },
      { fmt.color("accent", "x"), "The days since the start: how many times it is multiplied by b" },
    },
  },
  {
    id = "chance", title = "Chance", about = "Falling balls build a bell",
    formula = "P = ways · pᵏ · (1 − p)ⁿ⁻ᵏ",
    alt = "P = ways · pᵏ · (1 − p)ⁿ⁻ᵏ. Balls fall through rows of pins, left or right by chance. "
      .. "Many of them fill the boxes below in the shape of a bell.",
    letters = {
      { "P", "The chance that a ball ends in box k" },
      { fmt.color("info", "n"), "How many rows of pins there are" },
      { fmt.color("warn", "p"), "The chance to go right at a pin. 1 − p is the chance to go left" },
      { fmt.color("bad", "k"), "The box: how many times the ball went right" },
      { "ways", "How many different ways through the pins lead to box k" },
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
    title = "Math",
    subtitle = #LESSONS .. " lessons",
    cards = { { kind = "list", items = items } },
    staleAfter = 604800, -- a lesson doesn't get old
  }
  if not shown then log("Math: " .. #LESSONS .. " lessons", fmt.table(rows)) end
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
  title = "Math",
  subtitle = lesson.title .. ", " .. at .. " of " .. #LESSONS,
  cards = {
    { kind = "web", file = lesson.id .. ".html", alt = lesson.alt },
    { kind = "table", title = "What the letters mean", rows = lesson.letters, strong = 1 },
  },
  previous = turn(LESSONS[at - 1]),
  next = turn(LESSONS[at + 1]),
  staleAfter = 604800,
}
if not shown then
  log(lesson.title .. ": " .. lesson.formula, fmt.table(lesson.letters))
end
