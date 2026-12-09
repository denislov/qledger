"""Negative control for tools/screen_audit.py -- prove the rules can fail.

A check that never fails is not a check. This script fabricates the two defects
the audit is supposed to catch, out of real screenshots, and asserts that the
audit reports them. If someone loosens a rule until it always passes, this
script goes red.

Run:  python tools/screen_audit_selftest.py <path to a 1080x2400 screenshot>
"""

import subprocess
import sys
import tempfile
import os

from PIL import Image

AUDIT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "screen_audit.py")

# content pasted into the navigation bar's rows, deliberately clipped at x=0
CLIP = (300, 300, 780, 340)  # a w x h box of dark ink on a light background


def run(rule, path):
    out = subprocess.run(
        [sys.executable, AUDIT, rule, path, "--nav-inset", "63"],
        capture_output=True, text=True,
    )
    return out.stdout + out.stderr, out.returncode


def make_clipped(source, dest):
    """Paint glyph-like marks flush to x=0, so text is cut by the screen edge.

    Marks are short (20px) and separated, i.e. glyphs, not a band: the edges rule
    ignores tall runs because those are backgrounds rather than clipped content.
    """
    im = Image.open(source).convert("RGB")
    px = im.load()
    w, h = im.size
    for i in range(6):
        top = 1100 + i * 40
        for y in range(top, top + 20):
            for x in range(0, 220):  # starts at the very edge, like a cut glyph
                px[x, y] = (27, 28, 34)
    im.save(dest)


def make_under_bar(source, dest):
    """Paint dark ink across the gesture bar's rows, outside the bar's own span."""
    im = Image.open(source).convert("RGB")
    px = im.load()
    w, h = im.size
    for y in range(h - 36, h - 26):
        for x in range(60, 360):
            px[x, y] = (27, 28, 34)
    im.save(dest)


def main():
    if len(sys.argv) < 2:
        sys.exit("usage: screen_audit_selftest.py <1080x2400 screenshot>")
    source = sys.argv[1]
    tmp = tempfile.mkdtemp(prefix="audit-selftest-")
    failures = []

    clean, rc = run("check", source)
    print(f"clean    rc={rc}\n{clean}")
    if rc != 0:
        failures.append("a real, accepted screenshot does not pass the audit")

    clipped = os.path.join(tmp, "clipped.png")
    make_clipped(source, clipped)
    out, rc = run("edges", clipped)
    print(f"clipped  rc={rc}\n{out}")
    if rc == 0:
        failures.append("edges rule did not fire on text clipped at x=0")

    under = os.path.join(tmp, "under-bar.png")
    make_under_bar(source, under)
    out, rc = run("pill", under)
    print(f"underbar rc={rc}\n{out}")
    if rc == 0:
        failures.append("pill rule did not fire on ink painted in the bar's rows")

    if failures:
        print("SELFTEST FAIL")
        for f in failures:
            print("  -", f)
        return 1
    print("SELFTEST PASS (clean passes, both fabricated defects are caught)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
