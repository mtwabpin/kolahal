---
title: Web, calculator & units
description: Web search shortcuts, the = calculator, unit conversion and live currency rates.
---

## Web

```sh
search rust borrow checker   # web search (alias: g)
yt lofi                      # YouTube (alias: youtube)
wiki turing                  # Wikipedia
maps coffee near me          # your maps app (alias: map)
play termux                  # Play Store search (alias: store)
url example.com              # open a link; https:// is assumed (alias: web)
```

Each command opens in the app that handles it. It also adds a line to the log, which you can tap later to open it again.
If you use `maps` or `play` with no argument, it opens the app with that name instead.

### Search engine

```sh
config set search.engine brave
```

The choices are `duckduckgo` (default), `google`, `bing`, `brave`, `startpage`, `kagi` and `custom`.
For `custom`, set a URL with `%s` where the query goes:

```sh
config set search.engine custom
config set search.url https://search.example.org/?q=%s
```

## Calculator

Type a calculation after `=`. Kolahal calculates it on the phone right away, and the answer appears above the prompt while you type.

- Tap the answer to put it in the prompt and keep calculating from it.
- Press Enter to add it to the log.

```sh
= 2^10            # 1024
= 17 * 3 + 1      # 52
= 15% of 80       # 12
= 80 + 15%        # 92: a percent adds a share of what comes before it
= sqrt(2)         # 1.41421356237
= 10 mod 3        # 1 (10 % 3 too)
```

The calculator supports:

- operators: `+ - * /` (also `×`, `x` as in `3x4`, and `÷`), `^`, `mod`, `n!` and parentheses
- constants: `pi` (`π`) and `e`
- functions: `sqrt`, `cbrt`, `abs`, `round`, `floor`, `ceil`, `ln`, `log` (base 10), `log2`, `exp`, `min` and `max`
- `sin`, `cos`, `tan` and their inverses (`a…`). These use radians. `sin 30°` uses degrees.
- multiplication without a sign: `2pi` and `3(4+5)`

**The `%` sign:**

- Before a number, `%` is the remainder: `10 % 3` is 1.
- Before a minus or plus, `%` is a percent, as on a phone's calculator. So `10% - 3`, `10%-3` and `10 % - 3` are all -2.9.
- There is one exception: a space before the `%`, and a negative number with no space (`-3`). Then it's the remainder.
  `10 % -3` is -2, the same as `10 mod -3`.

**Commas:**

- Commas can group a number's digits, in Western or Indian style: `1,500`, `1,000,000`, `1,00,000`, `12,34,567`.
- Any other single comma is a decimal comma: `0,500` is 0.5 and `1,5` is 1.5.
- Amounts in a unit conversion work the same way.
- Inside a function's parentheses, a comma separates values. So `max(1,500)` is 500.

If the text after `=` is anything else, Kolahal evaluates it as a **Lua expression**:

```sh
= math.random(6)
= os.date("%A")
```

### Answers without the equals sign

The `=` can be left out: `5+3`, `5 km in mi` and `$100 in eur` are answered too. So are questions
about a day, such as `days until 14 march` and `what day is next fri`. An app, a command or an alias with that name comes first:
then it opens or runs, with instant launch (`launch.instant`) also as you type.

### More calculations

```sh
= 20% off 80      # 64
= 20 as % of 80   # 25
= 18:00 - 9:30    # 8h 30m (or 9:30 to 18:00)
= 9:30 + 1h45m    # 11:15
= now + 90 min    # the time in an hour and a half
= 255 in hex      # 0xFF (also binary, octal, and 0xff in decimal)
```

- A time is written `9:30`, `21:30`, `9:30 am`, `6pm` or `now`, a span `1h45m`, `90 min` or `2 hours`.
- From a later time to an earlier one goes over midnight: `22:15 to 6:40` is 8h 25m.

## Units

`= <amount> <unit> in|to|as|-> <unit>` converts between units of the same kind:

```sh
= 5 km in mi
= 72 f to c
= 3 cups in ml
= 1.5 gib to mb
= 90 kmh in mph
```

| Kind | Units |
| --- | --- |
| length | `mm` `cm` `m` `km` `in` `ft` `yd` `mi` `nmi` |
| mass | `mg` `g` `kg` `t` `oz` `lb` `st` |
| volume | `ml` `l` `tsp` `tbsp` `cup` `floz` `pt` `gal` |
| speed | `m/s` `km/h` (`kmh`, `kph`) `mph` `kn` |
| data | `b` `kb` `mb` `gb` `tb` `kib` `mib` `gib` |
| time | `ms` `s` `min` `h` `d` `wk` `yr` |
| area | `m2` `km2` `ft2` `acre` `ha` |
| temperature | `c` `f` `k` |

- Long names and plurals work too (`kilometers`, `pounds`, `celsius`, …).
- `in` is both a unit (inches) and a connecting word: `= 5 in to cm`, `= 12 cm in in`.
- Long-press a result to copy the number.

Answers up to 15 digits are written in full, with commas and at most four decimals.
For example, `= 1 gb in b` gives `1 GB = 1,000,000,000 B`.
Answers smaller than 0.0001, or bigger than 15 digits, are written like `1.000e+15`.

### More units

```sh
= 5 ft 10 in in cm    # or 5'10" in cm
= 12*3 km in mi       # the amount can be a calculation
= 5 km                # alone: the answer is in miles
= how many cm in a foot
```

These units work too:

| Kind | Units |
| --- | --- |
| length | `nm` `um` `ly` |
| mass | `ug` `tola` |
| volume | `cl` `dl` `cm3` (`cc`) `m3` `in3` `ft3` `qt`, and the imperial `uk pt` and `uk gal` |
| speed | `ft/s` |
| data | `bit` `tib` |
| data rate | `kbps` `mbps` `gbps` `kb/s` `mb/s` `gb/s` `mib/s` |
| time | `month` |
| area | `cm2` `in2` `yd2` `mi2` |
| pressure | `pa` `hpa` (`mbar`) `kpa` `bar` `atm` `psi` `mmhg` `inhg` |
| energy | `j` `kj` `mj` `cal` `kcal` `wh` `kwh` `btu` |
| power | `w` `kw` `mw` (megawatt) `hp` `ps` |
| fuel use | `mpg` `uk mpg` `km/l` `l/100km` |
| angle | `deg` `rad` |

- Names of two words work too: `sq ft`, `cubic meters`, `fl oz`, `miles per hour`.
- `calories` are the ones on a food label, which are `kcal`.

## Currency

Three-letter codes that aren't units are read as currencies:

```sh
= 100 usd in eur
= 2500 inr to gbp
```

Rates come from [open.er-api.com](https://open.er-api.com). Kolahal keeps them on the device and asks
for new ones after six hours, per base currency. Without internet, it converts with the last ones and says which day they are from. This is the only network request the calculator makes. For a
more complete converter, see the [`exchange` plugin](/scripting/library/#exchange).

### Currency signs and names

Currencies are also read by their sign or their name:

```sh
= $100 in euros
= $5k                # alone: in the currency of your phone's region
= usd to inr         # the rate of one
```

- `$` is the US dollar and `¥` the yen.
- `= 100 pounds` alone is a weight, and `= 100 pounds in dollars` is money.
- Without the `=`, a rate is asked for only when you press Enter.
