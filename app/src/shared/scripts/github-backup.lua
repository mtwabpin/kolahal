-- github-backup.lua — your full backup, kept in a private GitHub repository, once a day.
-- @command
-- @desc Keeps your full backup in a private GitHub repository once a day, or now with github-backup: each backup is a commit. It has your notes, to-dos, reminders, the log, settings, and other plugins' data and databases
-- @usage [replace]
-- @title GitHub backup
-- @icon cloud_upload
-- @author Kolahal
-- @version 1.3
-- @requires 1.13.0
-- @every 1d
-- @notify
-- @uses internet, backup
-- @option repo "" Your private repository for the backup, as owner/name, such as you/kolahal-backup
-- @option folder kolahal-backup The backup's folder in the repository
-- @secret GITHUB_TOKEN api.github.com A fine-grained token with Contents read and write on that repository only
-- @connects api.github.com
-- @service GitHub
-- @terms https://docs.github.com/en/site-policy/github-terms/github-terms-of-service
-- @tags backup, github
--
-- Sends what Settings → Backup → Export everything saves to a private repository on GitHub, as files
-- in one folder: kolahal.json, and databases/<plugin>.db for each plugin that has a database. Each
-- backup is a commit, so the repository's history keeps the older ones. The backup has your notes,
-- to-dos, reminders, the log (without notifications and calls), settings and what other plugins keep:
-- it refuses a repository that isn't private, and a company's internal one, which every member can
-- read. Talks to: api.github.com only.
--
-- A database that is no longer in your backup is removed from the folder. Everything else in the
-- repository stays as it is. When nothing has changed, there is no new commit. A database that can't
-- be read stays in the folder as the last backup has it, and the plugin says so.
--
-- It replaces only a backup that it sent from this phone. When the folder has another one, such as the
-- backup of the phone you had before, it sends nothing and says so. On a new phone, import that backup
-- first, then run github-backup replace. Two phones need a folder each: set the folder option.
--
-- To restore it: on GitHub, open the repository, then Code → Download ZIP. In Kolahal, Settings →
-- Backup → Import a backup takes that file as it is. For an older backup, open its commit first and
-- choose Browse files. Kolahal 1.12 and older can't import it.
--
-- Version 1.1 and older kept one file, kolahal-backup.json. The first backup of this version removes
-- it, and the history keeps it. A file name you had set isn't used any more: delete that file on
-- GitHub yourself.
--
-- To set it up:
--   1. On GitHub, make a new private repository, such as kolahal-backup, with a README
--      (Add a README file), so that it isn't empty.
--   2. plugin set github-backup repo you/kolahal-backup
--   3. Make a token: GitHub → Settings → Developer settings → Fine-grained tokens → Generate new
--      token. Repository access: Only select repositories, that one. Permissions: Contents, Read
--      and write. Set it as GITHUB_TOKEN: Plugins → github-backup → Secrets.
--   4. Switch the plugin on, with Your full backup. It runs once a day.
--
--   github-backup           send the backup now
--   github-backup replace   the same, over a backup this phone didn't send
--
-- A run by its timer says in a notification when the backup couldn't be made or sent; a run you start
-- says it in the log. A token has an expiry date: when it runs out, make a new one.
--
-- GitHub takes files up to 100 MB. The plugin uses GitHub's Git data API: a blob for each file, then a
-- tree, a commit, and the branch last. If a run fails before that, the branch stays as it was.

local TOKEN = "GITHUB_TOKEN"
local API = "https://api.github.com"
local SET_REPO = "plugin set github-backup repo you/kolahal-backup"
-- The one file that version 1.1 and older wrote.
local OLD_FILE = "kolahal-backup.json"
-- GitHub refuses a file over the first and advises against one over the second.
local MB = 1024 * 1024
local MOST, LARGE = 100 * MB, 50 * MB

-- Started by its timer (event.name "every"), or by you (nil).
local byTimer = event ~= nil and event.name == "every"

-- A failure: a line in the log, and a notification when nobody is looking at the log.
-- [hints] go under the first line, one to a line; Copy gives [copy].
local function fail(what, hints, copy)
  log(fmt.color("bad", what), table.concat(hints, "\n"), copy and { copy = copy } or nil)
  if byTimer then notify("Backup not sent", what .. "\n" .. table.concat(hints, "\n")) end
end

-- Tells of databases that the backup had to leave out: [lines] has a line for each name in [names]. The
-- log has the lines too. A run by its timer also notifies, once for each until it can be read again.
local function tellLeft(names, lines)
  local told, keep, new = "\n" .. (store.get("left") or "") .. "\n", {}, {}
  for i, plugin in ipairs(names) do
    local before = told:find("\n" .. plugin .. "\n", 1, true)
    if byTimer and not before then new[#new + 1] = lines[i] end
    if byTimer or before then keep[#keep + 1] = plugin end
  end
  store.set("left", table.concat(keep, "\n"))
  if #new > 0 then notify(#new == 1 and "A database couldn't be read" or "Databases couldn't be read", table.concat(new, "\n")) end
end

-- [n] bytes as people read them: 820 B, 34 KB, 1.4 MB.
local function size(n)
  if n < 1000 then return n .. " B" end
  if n < 1000 * 1000 then return string.format("%d KB", math.floor(n / 1000 + 0.5)) end
  return string.format("%.1f MB", n / (1000 * 1000))
end

-- A part of an address: letters, digits and - . _ ~ as they are, the rest %XX.
local function encoded(part)
  return (part:gsub("[^%w%-%._~]", function(c) return string.format("%%%02X", c:byte()) end))
end

-- A branch in a ref's path: each part encoded, the / between them kept (feature/x).
local function refPath(branch)
  return (branch:gsub("[^/]+", encoded))
end

local word = (argline or ""):match("^%s*(.-)%s*$")
if word ~= "" and word ~= "replace" then
  return log(fmt.color("muted", "Usage: github-backup [replace]"),
    "Sends your full backup now\nreplace: over a backup this phone didn't send")
end

-- ---------------------------------------------------------------- settings

local repo = (options.repo or ""):gsub("^%s+", ""):gsub("%s+$", "")
if repo == "" then
  return fail("No repository set", { "Set it: " .. SET_REPO }, SET_REPO)
end
local owner, name = repo:match("^([%w%-]+)/([%w%-%._]+)$")
if not owner then
  return fail(repo .. " isn't a repository", { "As owner/name: " .. SET_REPO }, SET_REPO)
end

local folder = (options.folder or ""):gsub("^%s+", ""):gsub("%s+$", "")
-- Empty only when you emptied it: the option's own default is the name.
if folder == "" then
  return fail("No folder set", { "Set the folder option: Plugins → github-backup → Options" })
end
if folder:find("[/\\]") then
  return fail("The folder's name can't have a / or \\", { "The folder goes at the top of the repository" })
end
if folder == "." or folder == ".." or folder:lower() == ".git" then
  return fail("The folder can't be named " .. folder, { "Set the folder option: Plugins → github-backup → Options" })
end

local token = secrets.get(TOKEN)
if not token then
  return fail("Set GITHUB_TOKEN", {
    "Plugins → github-backup → Secrets",
    "A fine-grained token with Contents read and write on " .. repo,
  }, "plugin secret github-backup " .. TOKEN)
end

-- ---------------------------------------------------------------- GitHub

local base = API .. "/repos/" .. encoded(owner) .. "/" .. encoded(name)

-- One call of GitHub's API: its answer, decoded, or nil and a line that says what went wrong.
local function call(method, path, body, timeout)
  local sent, r = pcall(http.request, {
    url = base .. path,
    method = method,
    body = body,
    headers = {
      Authorization = "Bearer " .. token,
      Accept = "application/vnd.github+json",
      ["X-GitHub-Api-Version"] = "2022-11-28",
    },
    timeout = timeout or 20,
  })
  if not sent then return nil, "Couldn't reach GitHub", tostring(r) end
  local ok, data = pcall(json.decode, r.body or "")
  if r.ok then
    if ok and type(data) == "table" then return data end
    return nil, "Couldn't read GitHub's answer"
  end
  local message = ok and type(data) == "table" and data.message or nil
  return nil, "HTTP " .. r.status .. " from GitHub", message, r.status
end

-- A failed call, with a hint for what its status usually means.
local function failed(what, line, message, status)
  local hints = {}
  if message then hints[#hints + 1] = message end
  if status == 401 then
    hints[#hints + 1] = "The token is wrong or has run out: set GITHUB_TOKEN again"
  elseif status == 403 or status == 404 then
    hints[#hints + 1] = "Check the repo option, and that the token has Contents read and write on " .. repo
  elseif status and status >= 300 and status < 400 then
    -- Kolahal doesn't follow a redirect with a change to the branch.
    hints[#hints + 1] = "The repository may have a new name: set the repo option to it"
  end
  fail(line .. " (" .. what .. ")", hints)
end

local info, line, message, status = call("GET", "")
if not info then return failed("the repository", line, message, status) end
-- A backup holds your notes and the rest: never in a repository anyone can read. An internal one,
-- which a company's members can read, counts as private too: only its visibility tells them apart.
if info.private ~= true or (info.visibility or "private") ~= "private" then
  return fail(repo .. " isn't private", { "Make it private on GitHub (Settings → Danger Zone), or pick another" })
end
local branch = info.default_branch or "main"

local ref
ref, line, message, status = call("GET", "/git/ref/heads/" .. refPath(branch))
if not ref then
  if status == 409 then
    return fail(repo .. " is empty", { "Add a file on GitHub first, such as a README" })
  end
  return failed("its branch " .. branch, line, message, status)
end
local parent = ref.object and ref.object.sha
local commit
commit, line, message, status = call("GET", "/git/commits/" .. tostring(parent))
if not commit then return failed("its last commit", line, message, status) end

-- The files and folders in the tree [sha], by name, each { type, sha }. Nil after saying what went wrong.
local function entries(what, sha)
  local tree, line, message, status = call("GET", "/git/trees/" .. tostring(sha))
  if not tree then return failed(what, line, message, status) end
  if type(tree.tree) ~= "table" or tree.truncated == true then
    return fail("Too many files in " .. what, { "Use a repository or a folder for the backup alone" })
  end
  local found = {}
  for _, e in ipairs(tree.tree) do found[e.path] = e end
  return found
end

-- A file where the backup needs a folder isn't this plugin's, so it isn't replaced.
local function isFile(path)
  return fail(path .. " is a file in " .. repo, { "Set another folder: plugin set github-backup folder my-phone" },
    "plugin set github-backup folder ")
end
local root = entries("the repository", commit.tree and commit.tree.sha)
if not root then return end
-- What the backup's folder has now: the sha of each file, by its name in the backup.
local there = {}
if root[folder] then
  if root[folder].type ~= "tree" then return isFile(folder) end
  local inside = entries(folder, root[folder].sha)
  if not inside then return end
  for name, e in pairs(inside) do
    if e.type == "blob" then there[name] = e.sha end
  end
  if inside.databases then
    if inside.databases.type ~= "tree" then return isFile(folder .. "/databases") end
    local databases = entries(folder .. "/databases", inside.databases.sha)
    if not databases then return end
    for name, e in pairs(databases) do
      if e.type == "blob" then there["databases/" .. name] = e.sha end
    end
  end
end

-- Kept before the branch moves: the repository, the folder, and the shas of kolahal.json there before and
-- of the one sent. The backup there now is this phone's when kolahal.json has one of the two: the first
-- when the branch didn't move, the second when it did, even if GitHub's answer never came. Other commits,
-- and files removed by hand, don't matter.
local keptRepo, keptFolder, keptBefore, keptSent =
  (store.get("sent") or ""):match("^([^\n]*)\n([^\n]*)\n([^\n]*)\n([^\n]*)$")
local main = there["kolahal.json"]
local ours = keptRepo == repo:lower() and keptFolder == folder
  and (not main or main == keptBefore or main == keptSent)
local function isDatabase(path) return path:find("^databases/.+%.db$") ~= nil end
local taken = main ~= nil
for path in pairs(there) do taken = taken or isDatabase(path) end
if taken and not ours and word ~= "replace" then
  return fail("The folder " .. folder .. " already has a backup", {
    "This phone didn't send it, so it isn't replaced",
    "On a new phone, import it first: Code → Download ZIP on GitHub",
    "To replace it: github-backup replace",
    "To keep it: plugin set github-backup folder my-phone",
  }, "github-backup replace")
end

-- Made fresh now. It fails when the backup is too big, or without the Your full backup switch.
-- The error ends the run, so that a run you start offers to allow the switch.
local ready, made = pcall(backup.files)
if not ready then
  -- Without the place in this file that an error may start with.
  if byTimer then notify("Backup not made", (tostring(made):gsub("^[%w_-]+:%d+: ", ""))) end
  error(made, 0)
end

-- Every size is checked before the first file goes out.
local parts, left = made.files, made.left
local total, notes = 0, {}
for _, part in ipairs(parts) do
  if part.size > MOST then
    return fail(part.name .. " is too large: " .. size(part.size), { "GitHub takes files up to 100 MB" })
  end
  if part.size > LARGE then
    notes[#notes + 1] = part.name .. " is " .. size(part.size) .. ": GitHub takes files up to 100 MB"
  end
  total = total + part.size
end

-- ---------------------------------------------------------------- the commit

-- Each file as a blob, then what differs from the folder: a tree on top of the last commit's, which
-- keeps everything it doesn't name. GitHub gives the same content the same sha, so an equal one is
-- a file that hasn't changed.
local changes, current = {}, {}
local sent
for _, part in ipairs(parts) do
  current[part.name] = true
  -- Kolahal puts the file in as Base64 while it sends it. A large one takes a while on a slow line:
  -- wait up to a minute.
  local blob
  blob, line, message, status = call("POST", "/git/blobs",
    { encoding = "base64", content = http.base64(part.file) }, 60)
  if not blob then
    if status == 413 or status == 422 then
      message = (message and message .. "\n" or "") .. "GitHub didn't take this file of " .. size(part.size)
    end
    return failed(part.name, line, message, status)
  end
  if part.name == "kolahal.json" then sent = blob.sha end
  if there[part.name] ~= blob.sha then
    changes[#changes + 1] = { path = folder .. "/" .. part.name, mode = "100644", type = "blob", sha = blob.sha }
  end
end

-- Takes [path] out of the repository: a sha of null, which 0/0 becomes in JSON, as Lua has no null in a table.
local function remove(path)
  changes[#changes + 1] = { path = path, mode = "100644", type = "blob", sha = 0 / 0 }
end
-- A database that couldn't be read isn't gone: the repository keeps the one it has.
local lines = {}
for i, plugin in ipairs(left) do
  local path = "databases/" .. plugin .. ".db"
  current[path] = true
  lines[i] = plugin .. "'s database couldn't be read: "
    .. (there[path] and "the repository keeps the last one" or "it isn't in the backup")
end
for path in pairs(there) do
  if isDatabase(path) and not current[path] then remove(folder .. "/" .. path) end
end
if root[OLD_FILE] and root[OLD_FILE].type == "blob" then
  remove(OLD_FILE)
  notes[#notes + 1] = "The older " .. OLD_FILE .. " is removed: the history keeps it"
end

-- The first backup into this folder: a .json file at the top may be an older backup, under a name set for
-- version 1.1. It may also be somebody's own, so it stays.
if not next(there) then
  for name, e in pairs(root) do
    if name ~= OLD_FILE and e.type == "blob" and name:lower():find("%.json$") then
      notes[#notes + 1] = "If " .. name .. " is an older backup, you can delete it on GitHub"
    end
  end
end

-- What the log says under its first line: where the backup is, then what to know about it.
local details = { repo .. ": " .. folder }
for _, more in ipairs{ lines, notes } do
  for _, text in ipairs(more) do details[#details + 1] = text end
end
local function remember()
  store.set("sent", table.concat({ repo:lower(), folder, main or "", sent or "" }, "\n"))
end

if #changes == 0 then
  remember()
  log(fmt.color("muted", "Nothing changed since the last backup"), table.concat(details, "\n"))
  return tellLeft(left, lines)
end

local tree
tree, line, message, status = call("POST", "/git/trees", { base_tree = commit.tree.sha, tree = changes })
if not tree then return failed("the tree", line, message, status) end
local new
new, line, message, status = call("POST", "/git/commits", {
  message = "Backup " .. os.date("%Y-%m-%d %H:%M"),
  tree = tree.sha,
  parents = { parent },
})
if not new then return failed("the commit", line, message, status) end
-- The last step, and the only one that changes the branch.
remember()
local moved
moved, line, message, status = call("PATCH", "/git/refs/heads/" .. refPath(branch), { sha = new.sha, force = false })
if not moved then
  if status == 422 then
    return fail("The branch moved meanwhile", { "Nothing was lost: the next run sends it again" })
  end
  return failed("the branch " .. branch, line, message, status)
end

log(fmt.color("good", "Backup sent") .. ", " .. size(total) .. " at " .. os.date("%H:%M"), table.concat(details, "\n"))
tellLeft(left, lines)
