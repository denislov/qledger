# tools/

Small checks that run on a development machine, not on a device.

| script | what it answers |
|---|---|
| `contrast_audit.py` | Do the palette pairings meet their contrast floors, in light / dark / OLED? |
| `screen_audit.py` | Is the layout actually touching the system UI, clipping, or padding twice? |

## `screen_audit.py`

Three visual problems kept coming back in review, and each time the answer was
"looks a bit off" until someone measured it. This script measures them.

```
python tools/screen_audit.py check shot.png --nav-inset 63
```

`check` runs all three rules. Each rule can also be run alone: `pill`, `edges`,
`gap`. `inks --from 2000 --to 2200` prints the row blocks that contain ink, which
is useful when you need to know *where* something is before you know *what*.

Exit code is 1 if any rule fails, so it drops straight into CI.

### The three rules

**`pill` — content painted inside the system navigation area.**
The gesture bar is found from its own pixels: a short, wide, dark, horizontally
centred band in the bottom 20% of the screen. Everything bar-coloured and taller
than 2% of the screen is rejected, because a dialog scrim is exactly as dark and
as neutral as the bar and would otherwise be mistaken for it. The rule then
counts rows where app ink shares the bar's rows, outside the bar's own span:

```
app_rows_inside=0    PASS   nothing of ours is under the bar
app_rows_inside=24   FAIL   text/divider drawn into the gesture area
```

Rows belonging to the bar's own anti-aliased edge are excluded by widening the
excluded span by 3px on each side. If a hit survives that, it is ours.

**`edges` — content clipped by, or scrolled past, the screen edge.**
Counts rows whose ink reaches the outermost column. A row is skipped when it is a
uniform dark fill (a scrim, a letterbox, a dark theme background — dark at x=0
because the whole row is dark, not because anything was cut), when the edge pixel
has no contrast against its neighbour 24px inside, or when the edge colour runs
down more than 80 rows (a band, not a glyph). Without those three exclusions every
dialog screenshot reports hundreds of false "clipped" rows.

**`gap` — redundant bottom padding, i.e. an inset applied twice.**
Measures distance from the last app row *above* the navigation area to the top of
that area. Rows below it belong to the navigation bar's own furniture and are not
counted.

The judgement needs `--nav-inset` (the device's bottom navigation inset in px;
`adb shell dumpsys window | findstr overrideNonDecorInsets` gives it). For a
2400px tall screen at 420dpi, gesture navigation is 63px and the bar itself sits
at y≈2364..2373.

```
gap / inset is an integer >= 2   -> SUSPECT DOUBLED INSET (the same padding twice)
gap / inset is 1.x or a fraction -> ordinary list contentPadding
```

A fraction rules out a doubled inset arithmetically: if both the shell and the
screen added the inset, the gap would be a multiple of it, not 1.73× it.

### Always give the "before" screenshot

A single reading proves nothing. `app_rows_inside=4` is only reassuring next to
the 24 it used to be, which is why the script prints a bare number rather than a
verdict on the number's own merits: compare runs, not runs to zero. If you only
have the after-shot, say so — then the check is "nothing violates the rule", not
"the fix worked".

### Calibration samples

These are the values the rules were derived from, measured on a 1080×2400 @
420dpi Android 14 emulator with gesture navigation, light theme:

| sample | pill | edges | gap |
|---|---|---|---|
| detail page before `navigationBarsPadding()` | 24 rows (1.3×: 10) | 0 | — |
| detail page after the fix | 0 | 0 | 169 (2.68× inset, list padding) |
| dialog open (scrim) | not found | 0 | skipped |

If a differently sized screen produces `nav_area=not-found` on a page where you
can see the bar, the shape thresholds (`MAX_PILL_HEIGHT_FRAC`, the 15%–85% width
window, the 5% centring tolerance) need widening — they are constants at the top
of the file on purpose.

### What it cannot see

- Colour, typography, contrast (`contrast_audit.py` covers contrast).
- Whether a layout is *correct*, only whether it violates one of these three
  geometric rules. A screen can pass all three and still be ugly.
- Anything behind a dialog: the scrim removes the content edge, so `gap` reports
  `skipped` rather than a made-up number.
