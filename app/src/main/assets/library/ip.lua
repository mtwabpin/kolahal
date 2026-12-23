-- ip.lua — your public IP address (api.ipify.org, no API key).
-- @command
-- @desc Public IP address; long-press the line to copy it
-- @usage
-- @title Public IP
-- @icon globe
-- @author Kolahal
-- @version 1.3
-- @requires 0.5.0
-- @every 30m
-- @notify
-- @uses internet
-- @connects api.ipify.org
-- @service ipify
-- @content data
--
-- As a command it prints your IP. On a timer it logs and notifies only when the IP changes
-- (handy for spotting VPN drops), and stays quiet otherwise, also when there is no network.

-- A run on its timer has event.name "every" (from Kolahal 0.5.31). A run you start has none, or a
-- tap's "action".
local onTimer = event ~= nil and event.name == "every"

-- A failure: what didn't work, in the theme's bad colour, and why under it. On a timer it says
-- nothing: the next run tries again.
local function fail(what, why)
  if not onTimer then log(fmt.color("bad", what), why) end
end

local ok, r = pcall(http.get, "https://api.ipify.org?format=json")
if not ok then return fail("No IP address", "Network error: " .. tostring(r)) end
if not r.ok then return fail("No IP address", "api.ipify.org answered HTTP " .. tostring(r.status)) end

local okJson, data = pcall(json.decode, r.body or "")
if not okJson or type(data) ~= "table" or type(data.ip) ~= "string" then
  return fail("No IP address", "api.ipify.org sent something unexpected")
end

local ip = data.ip
local previous = store.get("last")
store.set("last", ip)

if previous ~= nil and previous ~= ip then
  notify("Public IP changed", previous .. " → " .. ip, { copy = ip })
  log(fmt.color("warn", "IP changed"), previous .. " → " .. fmt.bold(ip), { copy = ip })
elseif not onTimer then
  log(ip, { copy = ip })
end
