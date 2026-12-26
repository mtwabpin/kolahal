// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

/** A plugin with all that is pictured: a page, a widget and what its command prints. */
internal const val TALLY = """-- @title Tally
-- @version 1.2
-- @command
-- @widget stat 2x1
-- @page all
-- @uses todos
local n = tonumber(store.get('n') or '0')
if args[1] == 'add' then n = n + 1; store.set('n', tostring(n)) end
widget.show{ value = tostring(n), label = 'Counted' }
local shown = page.show{ title = 'All of it', cards = { { kind = 'stat', value = tostring(n) } } }
if not shown then log('Counted ' .. n) end
"""
