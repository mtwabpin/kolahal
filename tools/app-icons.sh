#!/usr/bin/env bash
# Makes the icons of Kolahal's own screens (app/src/main/res/drawable/ic_*.xml) from the Material
# Symbols Rounded fonts in app/src/main/assets/material-symbols (tools/material-symbols.sh), so they
# have the weight and the corners of the icons plugins draw. Apache License 2.0:
# app/src/main/assets/licenses/material-icons-NOTICE.txt.
# A new icon is one line in the table: run this script and add the file it makes to git.
#   file     the drawable's name; a filled one that has an outline twin ends in _fill
#   glyph    the Material Symbols name, one of codepoints.txt
#   style    outline, or filled: for what is on or selected (the open tab, a starred line, a
#            favorite, a pinned item), and for play, pause, stop and skip on a media control
#   options  mirrored: turned around in a right-to-left language; width=14: cut to that width
# The app's own drawings (ic_launcher_*, ic_stat_terminal) are not made here.
# AppIconsTest checks that the drawables and this table agree. Needs nix (fontTools is in nixpkgs).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

table() {
    cat <<'TABLE'
ic_add                   add                    outline
ic_alarm                 alarm                  outline
ic_apps                  apps                   outline
ic_arrow_back            arrow_back             outline  mirrored
ic_arrow_down            arrow_downward         outline
ic_arrow_forward         arrow_forward          outline
ic_arrow_up              arrow_upward           outline
ic_backspace             backspace              outline
ic_battery               battery_full           outline
ic_bolt                  bolt                   outline
ic_book                  menu_book              outline
ic_bug                   bug_report             outline
ic_calendar              calendar_today         outline
ic_call                  call                   outline
ic_check                 check                  outline
ic_checklist             checklist              outline
ic_chevron_right         chevron_right          outline  mirrored
ic_clear_all             clear_all              outline
ic_clipboard             content_paste          outline
ic_close                 close                  outline
ic_cloud_off             cloud_off              outline
ic_code                  code                   outline
ic_content_copy          content_copy           outline
ic_cursor_left           arrow_back             outline
ic_delete                delete                 outline
ic_do_not_disturb        do_not_disturb_on      outline
ic_done_all              done_all               outline
ic_download              download               outline
ic_drag_handle           drag_handle            outline
ic_edit                  edit                   outline
ic_error                 error                  outline
ic_expand_more           expand_more            outline
ic_experiment            science                outline
ic_extension             extension              outline
ic_favorite              favorite               outline
ic_favorite_fill         favorite               filled
ic_file_copy             file_copy              outline
ic_filter_list           filter_list            outline
ic_find_replace          find_replace           outline
ic_folder                folder                 outline
ic_format_list_bulleted  format_list_bulleted   outline
ic_format_list_numbered  format_list_numbered   outline
ic_forum                 forum                  outline
ic_forward_10_fill       forward_10             filled
ic_fullscreen            fullscreen             outline
ic_headset               headphones             outline
ic_help                  help                   outline
ic_home                  home                   outline
ic_image                 image                  outline
ic_info                  info                   outline
ic_key                   key                    outline
ic_keyboard              keyboard               outline
ic_keyboard_return       keyboard_return        outline
ic_keyboard_tab          keyboard_tab           outline
ic_lock                  lock                   outline
ic_lock_open             lock_open              outline
ic_mail                  mail                   outline
ic_memory                memory                 outline
ic_more_vert             more_vert              outline
ic_music_note            music_note             outline
ic_nav_extension         extension              outline
ic_nav_extension_fill    extension              filled
ic_nav_gradient          gradient               outline
ic_nav_gradient_fill     gradient               filled
ic_nav_rss_feed          rss_feed               outline
ic_nav_settings          settings               outline
ic_nav_settings_fill     settings               filled
ic_north                 north                  outline  width=14
ic_note_add              note_add               outline
ic_notifications         notifications          outline
ic_notifications_off     notifications_off      outline
ic_open_in_new           open_in_new            outline
ic_palette               palette                outline
ic_pause_fill            pause                  filled
ic_person                person                 outline
ic_picture_in_picture    picture_in_picture     outline
ic_play                  play_arrow             outline
ic_play_fill             play_arrow             filled
ic_power                 power_settings_new     outline
ic_privacy_tip           privacy_tip            outline
ic_public                public                 outline
ic_push_pin              push_pin               outline
ic_push_pin_fill         push_pin               filled
ic_redo                  redo                   outline
ic_refresh               refresh                outline
ic_remove                remove                 outline
ic_repeat                repeat                 outline
ic_replay_10_fill        replay_10              filled
ic_restart               restart_alt            outline
ic_rss                   rss_feed               outline
ic_rule                  rule                   outline
ic_save                  save                   outline
ic_schedule              schedule               outline
ic_sd_storage            sd_card                outline
ic_search                search                 outline
ic_send                  send                   outline
ic_settings              settings               outline
ic_shader                gradient               outline
ic_share                 share                  outline
ic_shield                security               outline
ic_shortcut              shortcut               outline
ic_signal                signal_cellular_4_bar  outline
ic_skip_next_fill        skip_next              filled
ic_sort                  sort                   outline
ic_south                 south                  outline  width=14
ic_space_bar             space_bar              outline
ic_star                  star                   outline
ic_star_fill             star                   filled
ic_stop_fill             stop                   filled
ic_swap_vert             swap_vert              outline
ic_table                 table_view             outline
ic_terminal              terminal               outline
ic_thermostat            device_thermostat      outline
ic_timer                 timer                  outline
ic_touch                 touch_app              outline
ic_tune                  tune                   outline
ic_undo                  undo                   outline
ic_upload                upload                 outline
ic_vertical_align_top    vertical_align_top     outline
ic_visibility            visibility             outline
ic_visibility_off        visibility_off         outline
ic_volume                volume_up              outline
ic_wallpaper             wallpaper              outline
ic_widgets               widgets                outline
ic_wifi                  wifi                   outline
ic_work                  work                   outline
TABLE
}

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/icons.py" <<'PY'
import sys
from pathlib import Path
from fontTools.pens.basePen import BasePen
from fontTools.ttLib import TTFont

fonts, out = Path(sys.argv[1]), Path(sys.argv[2])
codes = dict(line.split() for line in (fonts / "codepoints.txt").read_text().splitlines())
faces = {"outline": TTFont(fonts / "outline.ttf"), "filled": TTFont(fonts / "filled.ttf")}


def num(value):
    text = f"{value:.2f}".rstrip("0").rstrip(".")
    return "0" if text == "-0" else text


class Path24(BasePen):
    """The glyph as path data on a 24 x 24 field, y down: absolute, two decimals."""

    def __init__(self, glyphs, scale):
        super().__init__(glyphs)
        self.scale, self.data, self.part, self.points = scale, "", "", []

    def at(self, p):
        x, y = num(p[0] * self.scale), num(24 - p[1] * self.scale)
        self.points.append((float(x), float(y)))
        return x, y

    def _moveTo(self, p):
        self.points = []
        self.start = self.last = self.at(p)
        self.part = "M{} {}".format(*self.last)

    def _lineTo(self, p):
        x, y = self.at(p)
        if (x, y) == self.last:
            return
        self.part += f"H{x}" if y == self.last[1] else f"V{y}" if x == self.last[0] else f"L{x} {y}"
        self.last = x, y

    def _qCurveToOne(self, c, p):
        cx, cy = self.at(c)
        x, y = self.at(p)
        if (cx, cy) == self.last == (x, y):
            return
        self.part += f"Q{cx} {cy} {x} {y}"
        self.last = x, y

    def _closePath(self):
        # A part with no size draws nothing: the variable font folds unused corners into a point.
        if all(max(axis) - min(axis) > 0.05 for axis in zip(*self.points)):
            self.data += self.part + "Z"


count = 0
for line in sys.stdin:
    file, glyph, style, *options = line.split()
    font = faces[style]
    glyphs = font.getGlyphSet()
    pen = Path24(glyphs, 24 / font["head"].unitsPerEm)
    glyphs[font.getBestCmap()[int(codes[glyph], 16)]].draw(pen)
    if not pen.data:
        sys.exit(f"{file}: {glyph} is empty")
    width, mirrored, what = 24, "", f'"{glyph}"' + (", filled" if style == "filled" else "")
    for option in options:
        if option == "mirrored":
            mirrored = '\n    android:autoMirrored="true"'
        elif option.startswith("width="):
            width = int(option[6:])
        else:
            sys.exit(f"{file}: unknown option {option}")
    path = f'<path android:fillColor="#FFFFFFFF" android:pathData="{pen.data}" />'
    if width == 24:
        body = f"    {path}"
    else:
        body = f'    <group android:translateX="{num((width - 24) / 2)}">\n        {path}\n    </group>'
        what += ", cut to its width"
    (out / f"{file}.xml").write_text(
        f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Material Symbols Rounded {what} (Apache License 2.0), made by tools/app-icons.sh. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{width}dp" android:height="24dp" android:viewportWidth="{width}" android:viewportHeight="24"{mirrored}>
{body}
</vector>
"""
    )
    count += 1
print(f"{count} icons in {out}")
PY

table | nix shell --impure --expr 'with import <nixpkgs> {}; python3.withPackages (p: [ p.fonttools ])' \
    -c python3 -I "$work/icons.py" "$ROOT/app/src/main/assets/material-symbols" "$ROOT/app/src/main/res/drawable"
