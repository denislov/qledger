"""Pixel-level audits for things that "look a bit off" in a screenshot.

Every rule here turns a visual judgement into a number you can compare, and every
rule wants the same two inputs: the screenshot *before* the fix and the one after.
A single reading proves nothing -- 4 offending rows is only good news next to the
24 it used to be.

Usage
-----
    python tools/screen_audit.py pill  shot.png [shot2.png ...]
    python tools/screen_audit.py edges shot.png [shot2.png ...]
    python tools/screen_audit.py ink   shot.png --from 2000 --to 2200

    # full pass, the default
    python tools/screen_audit.py check shot.png --nav-inset 63

Rules
-----
pill   Content drawn underneath the system gesture bar. We locate the bar from
       its own pixels (a dark run, horizontally centred, in the bottom ~15% of
       the screen), then count rows where *app* ink shares those rows outside
       the bar's own span. The bar is not an app element; the app must not paint
       there. Judgement: count must drop to 0 (or to the bar's own anti-aliased
       column, which we report separately and exclude).

edges  Content clipped by the screen edge, or a horizontal scroll region. Counts
       rows whose ink runs into the outermost 1px column of the display. A
       well-behaved full-width layout keeps a gutter; a LazyRow / horizontal
       scroll indicator does not. Judgement: 0 on any screen that is not
       deliberately a horizontal carousel.

gap    Redundant padding at the bottom (e.g. a screen that adds
       navigationBarsPadding() while the Scaffold already applied the inset).
       Measures pill-top minus last-content-row. With --nav-inset it also prints
       gap / inset: an integer ratio >= 2 is the signature of a doubled inset,
       a non-integer is the signature of ordinary list padding.

Output is one line per image so it can be diffed across runs, plus a final
FAIL/PASS summary. Exit code 1 when a rule fails.
"""

import argparse
import sys

try:
    from PIL import Image
except ImportError:  # pragma: no cover - the message is the whole point
    sys.exit("Pillow is required:  python -m pip install pillow")

# --- what the system gesture bar looks like on an Android emulator ------------
# Measured on 1080x2400 @ 420dpi, Android 14: RGB (98, 97, 100), ~10px tall,
# x 402..678, y 2360..2383. Only the *shape* of that is assumed here: darkish,
# nearly neutral, wide, and near the bottom. Colours are matched with a
# tolerance so a themed bar or a different OEM image still gets found.
PPI_REFERENCE_WIDTH = 1080


def load(path):
    return Image.open(path).convert("RGB")


def row_span(im):
    return im.width, im.height


def is_bar_colour(px, tol=26):
    r, g, b = px
    if max(r, g, b) > 150:  # the bar is dark
        return False
    return max(r, g, b) - min(r, g, b) <= tol  # and nearly neutral


MAX_PILL_HEIGHT_FRAC = 0.02  # a bar is ~10px on a 2400px screen; a scrim is not


def find_pill(im):
    """Locate the gesture bar as (top, bottom, left, right) or None.

    Scans the bottom 20% of the screen for the widest horizontal run of
    bar-coloured pixels that is short (a bar, not a panel) and horizontally
    centred. Returns None when there is nothing bar-shaped there: 3-button
    navigation, a screenshot cropped to a dialog, or a dimmed scrim behind a
    dialog. A scrim is exactly as dark and as neutral as the bar, so the
    height check is what tells them apart.
    """
    w, h = row_span(im)
    px = im.load()
    start = int(h * 0.80)
    max_height = max(6, int(h * MAX_PILL_HEIGHT_FRAC))
    best = None
    for y in range(start, h):
        # find every run on this row, keep the longest one that is centred: a
        # stray dark mark on the same row must not hide the bar next to it
        runs = []
        run_start = None
        for x in range(w):
            if is_bar_colour(px[x, y]):
                if run_start is None:
                    run_start = x
            elif run_start is not None:
                runs.append((x - run_start, run_start, x - 1))
                run_start = None
        if run_start is not None:
            runs.append((w - run_start, run_start, w - 1))
        for length, left, right in runs:
            # a bar: wide enough to be deliberate, narrow enough not to be a panel,
            # and centred on the display
            if length < w * 0.15 or length > w * 0.85:
                continue
            centre = (left + right) / 2
            if abs(centre - w / 2) > w * 0.05:
                continue
            if best is None or length > best[0]:
                best = (length, y, left, right)
    if best is None:
        return None
    length, top_y, left, right = best
    # grow vertically: the bar is a few pixels tall, and its anti-aliased top and
    # bottom rows are bar-coloured too. Stop at the height cap -- if the dark
    # area keeps going, this is a dialog scrim, not a bar.
    mid = (left + right) // 2
    bottom_y = top_y
    while bottom_y + 1 < h and is_bar_colour(px[mid, bottom_y + 1]):
        bottom_y += 1
        if bottom_y - top_y > max_height:
            return None
    while top_y - 1 >= 0 and is_bar_colour(px[mid, top_y - 1]):
        top_y -= 1
        if bottom_y - top_y > max_height:
            return None
    # widen to the anti-aliased ends of the bar so the excluded span is honest
    return top_y, bottom_y, max(0, left - 3), min(w - 1, right + 3)


def ink_rows(im, from_y=0, to_y=None):
    """Row indices that contain ink darker than 170 in any channel."""
    w, h = row_span(im)
    to_y = h if to_y is None else min(to_y, h)
    px = im.load()
    rows = []
    for y in range(from_y, to_y):
        for x in range(0, w, 2):
            r, g, b = px[x, y]
            if r < 170 and g < 170 and b < 170:
                rows.append(y)
                break
    return rows


def pill_overlap(path, nav_inset=None):
    """Rows of app ink sharing the gesture bar's own rows.

    Only the bar's rows are examined, not the whole navigation inset: the inset
    also covers the empty strip above the bar, and content there is legitimate.
    The bar's x-span is skipped, widened by 3px for its anti-aliased ends; ink
    that survives that is ours, drawn where the system gesture lives.

    nav_inset is accepted for symmetry with the other rules but not needed here;
    the bar is located from its own pixels.
    """
    im = load(path)
    pill = find_pill(im)
    if pill is None:
        return 0, [], None
    top, bottom, left, right = pill
    w, _ = row_span(im)
    px = im.load()
    hits = []
    for y in range(top, bottom + 1):
        for x in range(0, w, 2):
            if left - 4 <= x <= right + 4:
                continue
            r, g, b = px[x, y]
            if r < 170 and g < 170 and b < 170:
                hits.append((y, x, (r, g, b)))
                break
    return len(hits), hits[:3], pill


def is_uniform_dark_row(im, y, threshold=0.9):
    """True for a row that is one dark fill across its whole width.

    A dialog scrim, a full-bleed dark theme background and a letterbox are all
    uniform fills: their dark pixels reach x=0 because the whole row is dark,
    not because anything is clipped. Counting those rows would make every
    dialog screenshot look like a layout bug.
    """
    w, _ = row_span(im)
    px = im.load()
    dark = 0
    for x in range(0, w, 8):
        if is_bar_colour(px[x, y], tol=60) or max(px[x, y]) < 170:
            dark += 1
    return dark / max(1, len(range(0, w, 8))) >= threshold


def vertical_run(im, x, y, tolerance=24):
    """How many rows up and down from (x, y) hold the same colour.

    The point is to tell a clipped glyph (a few dozen rows) apart from a dialog
    scrim or a letterbox band (hundreds to thousands).
    """
    _, h = row_span(im)
    px = im.load()
    base = px[x, y]

    def same(yy):
        r, g, b = px[x, yy]
        return abs(r - base[0]) <= tolerance and abs(g - base[1]) <= tolerance and abs(b - base[2]) <= tolerance

    top = y
    while top - 1 >= 0 and same(top - 1):
        top -= 1
    bottom = y
    while bottom + 1 < h and same(bottom + 1):
        bottom += 1
    return bottom - top + 1


def horizontal_run(im, y, from_left=True, limit=None):
    """Length of the dark run that starts at the screen edge on row y.

    Zero when the edge pixel is not dark. A full-width run means a background
    fill (scrim, dark theme, letterbox), not a clipped glyph -- the caller can
    tell the two apart by comparing against the width.
    """
    w, _ = row_span(im)
    px = im.load()
    limit = limit or 40
    x = 0 if from_left else w - 1
    step = 1 if from_left else -1
    if max(px[x, y]) >= 170:
        return 0, 0
    length = 0
    while 0 <= x < w and max(px[x, y]) < 170:
        length += 1
        x += step
    return length, (0 if from_left else w - 1)


def dimmed_frame(im, threshold=0.35):
    """True when the screenshot sits behind a dim overlay (a dialog is open).

    A scrim paints the whole frame one dark colour before the dialog card is
    drawn on top, so x=0 is dark for most of the height and matches x=w-1. That
    is not clipped content and must not be reported as such: a dialog's card
    shadow sitting a few pixels in from the edge looks exactly like a glyph cut
    by the viewport, and only the surrounding scrim tells them apart.
    """
    w, h = row_span(im)
    px = im.load()
    dark_edges = 0
    sampled = 0
    for y in range(0, h, 4):
        sampled += 1
        left, right = px[0, y], px[w - 1, y]
        if max(left) < 170 and max(right) < 170:
            if max(abs(a - b) for a, b in zip(left, right)) <= 8:
                dark_edges += 1
    return sampled > 0 and dark_edges / sampled >= threshold


def edge_ink(path):
    """Rows where a dark run begins at the screen edge and ends inside it.

    That shape -- ink touching x=0 (or the right edge) with background after it
    -- is a glyph cut by the viewport, or the first cell of a horizontally
    scrollable row. A run that spans the whole width is a background fill and is
    ignored, which keeps dark themes clean.

    Dimmed frames are skipped entirely: behind a dialog, the card's drop shadow
    is a dark patch a few pixels in from the edge, which is the same shape as
    clipped text. See [dimmed_frame].
    """
    im = load(path)
    if dimmed_frame(im):
        return []
    w, h = row_span(im)
    hits = []
    for y in range(0, h, 2):
        for from_left in (True, False):
            length, edge_x = horizontal_run(im, y, from_left)
            if length == 0 or length >= w * 0.9:  # no ink, or a full-width fill
                continue
            # measure vertical extent in the middle of the run: a glyph is short,
            # a band (header strip, table rule) is tall
            mid_x = length // 2 if from_left else w - 1 - length // 2
            if vertical_run(im, mid_x, y) > 80:
                continue
            hits.append((y, edge_x, (length, )))
            break
    return hits


def bottom_gap(path, nav_inset=None):
    """(band_top, last_ink_above_band, gap) or (None, last, None).

    gap is the empty space between the last app row and the top of the
    navigation area. We only look *above* the band on purpose: rows below it
    belong to the navigation bar's own furniture (divider, hint), and counting
    them would turn every screenshot into a failure.

    Returns (None, None, None) behind a dialog, where the scrim leaves no honest
    content edge to read.
    """
    im = load(path)
    _, h = row_span(im)
    pill = find_pill(im)
    if pill is None and is_uniform_dark_row(im, h - 1):
        return None, None, None
    if pill is not None:
        limit = pill[0]
    elif nav_inset:
        limit = h - nav_inset
    else:
        return None, None, None
    rows = [y for y in ink_rows(im, 0, limit)]
    last = rows[-1] if rows else None
    return limit, last, (limit - last) if last is not None else None


def report_pill(path, nav_inset=None):
    count, sample, band = pill_overlap(path, nav_inset)
    if band is None:
        print(f"{name_of(path):44s} bar_rows=not-found  (no gesture bar: 3-button nav, dialog scrim, or clear)")
        return True
    ok = count == 0
    print(
        f"{name_of(path):44s} bar_rows=y{band[0]}..{band[1]}"
        f"  app_rows_inside={count}{'  PASS' if ok else '  FAIL'}"
        + (f"  first={sample[0]}" if sample else "")
    )
    return ok


def report_edges(path):
    hits = edge_ink(path)
    ok = not hits
    print(
        f"{name_of(path):44s} rows_touching_edge={len(hits)}"
        f"{'  PASS' if ok else '  FAIL (clipped or horizontally scrollable)'}"
        + (f"  first={hits[0]}" if hits else "")
    )
    return ok


def report_gap(path, nav_inset=None):
    limit, last, gap = bottom_gap(path, nav_inset)
    if gap is None:
        if limit is None:
            print(f"{name_of(path):44s} gap=skipped (dialog scrim or no nav area)")
            return True
        print(f"{name_of(path):44s} nav_top={limit} no_content")
        return True
    note = ""
    if nav_inset:
        ratio = gap / nav_inset
        doubled = ratio >= 1.8 and abs(ratio - round(ratio)) < 0.12
        note = f"  gap/inset={ratio:.2f}" + ("  SUSPECT DOUBLED INSET" if doubled else "  (list padding)")
    print(f"{name_of(path):44s} nav_top={limit} last_ink={last} gap={gap}{note}")
    return True


def report_ink_profile(path, from_y, to_y):
    im = load(path)
    rows = ink_rows(im, from_y, to_y)
    if not rows:
        print(f"{name_of(path)}: no ink in {from_y}..{to_y}")
        return
    print(f"{name_of(path)}: ink rows {rows[0]}..{rows[-1]} ({len(rows)} rows with ink)")
    # group contiguous runs so the caller can see the blocks on screen
    runs = []
    start = prev = rows[0]
    for y in rows[1:]:
        if y - prev > 2:
            runs.append((start, prev))
            start = y
        prev = y
    runs.append((start, prev))
    for a, b in runs:
        print(f"  block y{a}..{b}  ({b - a + 1}px)")


def name_of(path):
    return path.replace("\\", "/").rsplit("/", 1)[-1]


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("rule", choices=["pill", "edges", "gap", "inks", "check"])
    p.add_argument("images", nargs="+")
    p.add_argument("--nav-inset", type=int, default=None, help="device navigation-bar inset in px, e.g. 63")
    p.add_argument("--from", dest="from_y", type=int, default=0)
    p.add_argument("--to", dest="to_y", type=int, default=None)
    args = p.parse_args(argv)

    ok = True
    for path in args.images:
        if args.rule == "pill":
            ok &= report_pill(path, args.nav_inset)
        elif args.rule == "edges":
            ok &= report_edges(path)
        elif args.rule == "gap":
            ok &= report_gap(path, args.nav_inset)
        elif args.rule == "inks":
            report_ink_profile(path, args.from_y, args.to_y)
        else:
            ok &= report_pill(path, args.nav_inset)
            ok &= report_edges(path)
            report_gap(path, args.nav_inset)
    print("PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
