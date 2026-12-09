"""Contrast audit for the QLedger palettes.

Checks the pairings that actually occur on screen, including the two-stop banner
gradients which blend primaryContainer 85% into secondaryContainer 55% on top of
the background. Run:  python tools/contrast_audit.py
"""

def hex_rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def srgb_channel(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4


def luminance(rgb):
    r, g, b = (srgb_channel(c) for c in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(fg, bg):
    l1, l2 = luminance(fg), luminance(bg)
    if l1 < l2:
        l1, l2 = l2, l1
    return (l1 + 0.05) / (l2 + 0.05)


def blend(fg, bg, alpha):
    return tuple(round(f * alpha + b * (1 - alpha)) for f, b in zip(fg, bg))


LIGHT = {
    "EMERALD": dict(
        primary="#0E7C66", on_primary="#FFFFFF", primary_container="#CFF5EA",
        on_primary_container="#00251C", secondary_container="#CBE4DB",
        on_secondary_container="#0B241E", background="#F6FAF8", surface="#F6FAF8",
        on_surface="#0F1513", on_surface_variant="#46534E", outline="#6F7B76",
        scl="#FFFFFF", scl2="#EFF5F2", sch="#DFE9E5",
        expense="#B81D1D", income="#0B6E5A", transfer="#1B5BBF",
    ),
    "SAPPHIRE": dict(
        primary="#1B5BBF", on_primary="#FFFFFF", primary_container="#D8E4FF",
        on_primary_container="#001A43", secondary_container="#CCDAF2",
        on_secondary_container="#111C2B", background="#F8F9FD", surface="#F8F9FD",
        on_surface="#111318", on_surface_variant="#44474F", outline="#74777F",
        scl="#FFFFFF", scl2="#EFF1F8", sch="#E0E4EF",
        expense="#B81D1D", income="#0B6E5A", transfer="#1B5BBF",
    ),
    "AMBER": dict(
        primary="#9A5B00", on_primary="#FFFFFF", primary_container="#FFDDB7",
        on_primary_container="#2E1500", secondary_container="#F7D3B3",
        on_secondary_container="#2A1706", background="#FFFBF7", surface="#FFFBF7",
        on_surface="#1E1913", on_surface_variant="#4E453C", outline="#80766A",
        scl="#FFFFFF", scl2="#FBF2E9", sch="#EFE5DA",
        expense="#B81D1D", income="#0B6E5A", transfer="#1B5BBF",
    ),
    "ROSE": dict(
        primary="#B52B4F", on_primary="#FFFFFF", primary_container="#FFD9DF",
        on_primary_container="#400014", secondary_container="#F3D4DC",
        on_secondary_container="#2C151A", background="#FFFBFA", surface="#FFFBFA",
        on_surface="#1F1517", on_surface_variant="#524347", outline="#837377",
        scl="#FFFFFF", scl2="#FDF1F2", sch="#F4E3E5",
        expense="#B81D1D", income="#0B6E5A", transfer="#1B5BBF",
    ),
}

DARK = {
    "EMERALD": dict(
        primary="#66DBBE", on_primary="#00382C", primary_container="#005141",
        on_primary_container="#CFF5EA", secondary_container="#334B44",
        on_secondary_container="#CDE8DF", background="#101413", surface="#101413",
        on_surface="#E1E8E5", on_surface_variant="#B7C4BF", outline="#899390",
        scl="#0A0D0C", scl2="#171D1B", sch="#262D2B",
        expense="#FF9A91", income="#5CE1BE", transfer="#8AB8FF",
    ),
    "SAPPHIRE": dict(
        primary="#AEC7FF", on_primary="#002E6E", primary_container="#00439B",
        on_primary_container="#D8E4FF", secondary_container="#3C4758",
        on_secondary_container="#D8E3F8", background="#111318", surface="#111318",
        on_surface="#E2E2E9", on_surface_variant="#C4C6D0", outline="#8E9099",
        scl="#0C0E13", scl2="#181B22", sch="#282C35",
        expense="#FF9A91", income="#5CE1BE", transfer="#8AB8FF",
    ),
    "AMBER": dict(
        primary="#FFBA68", on_primary="#532F00", primary_container="#6B3D00",
        on_primary_container="#FFDDB7", secondary_container="#5C4130",
        on_secondary_container="#FFDCC4", background="#15120F", surface="#15120F",
        on_surface="#EDE0D4", on_surface_variant="#D2C5B9", outline="#9A8F84",
        scl="#0F0D0B", scl2="#1D1915", sch="#2F2A24",
        expense="#FF9A91", income="#5CE1BE", transfer="#8AB8FF",
    ),
    "ROSE": dict(
        primary="#FFB2BF", on_primary="#670024", primary_container="#910E38",
        on_primary_container="#FFD9DF", secondary_container="#5B3C43",
        on_secondary_container="#FFD9DF", background="#171113", surface="#171113",
        on_surface="#EEDFE1", on_surface_variant="#D1C3C6", outline="#9C8C90",
        scl="#110C0E", scl2="#1F181A", sch="#31282B",
        expense="#FF9A91", income="#5CE1BE", transfer="#8AB8FF",
    ),
}

OLED_SURFACES = ["#000000", "#0B0C0E", "#121417", "#1A1D21", "#23272B"]

# (label, foreground key, background key, minimum comfortable ratio)
TEXT_RULES = [
    ("body text on page", "on_surface", "background", 7.0),
    ("body text on card", "on_surface", "scl", 7.0),
    ("secondary text on card", "on_surface_variant", "scl", 4.5),
    ("secondary text on tinted card", "on_surface_variant", "scl2", 4.5),
    ("secondary text on page", "on_surface_variant", "background", 4.5),
    ("hint text on page", "outline", "background", 3.0),
    ("label on primary chip", "on_primary", "primary", 4.5),
    ("label on primary container", "on_primary_container", "primary_container", 4.5),
    ("label on secondary container", "on_secondary_container", "secondary_container", 4.5),
    ("expense amount on card", "expense", "scl", 4.5),
    ("income amount on card", "income", "scl", 4.5),
    ("transfer amount on card", "transfer", "scl", 4.5),
    ("primary action text", "primary", "background", 4.5),
]

failures = []


def check(scheme_name, pal, banner_a, banner_b, surfaces):
    for label, fg_key, bg_key, minimum in TEXT_RULES:
        ratio = contrast(hex_rgb(pal[fg_key]), hex_rgb(pal[bg_key]))
        if ratio < minimum:
            failures.append(f"{scheme_name}/{label}: {ratio:.2f} < {minimum} ({pal[fg_key]} on {pal[bg_key]})")
    # banner gradient stops, and money colours drawn on top of them
    money_keys = ["on_surface", "on_surface_variant", "expense", "income"]
    for stop_name, stop in (("banner start", banner_a), ("banner end", banner_b)):
        for key in money_keys:
            ratio = contrast(hex_rgb(pal[key]), stop)
            if ratio < 4.5:
                failures.append(
                    f"{scheme_name}/{key} on {stop_name} #{''.join('%02X' % c for c in stop)}: {ratio:.2f} < 4.5"
                )
    # surfaces must stay distinguishable from one another in the OLED ramp
    for surface in surfaces:
        ratio = contrast(hex_rgb(pal["on_surface"]), hex_rgb(surface))
        if ratio < 7.0:
            failures.append(f"{scheme_name}/on_surface on {surface}: {ratio:.2f} < 7.0")


def banner_stops(pal):
    bg = hex_rgb(pal["background"])
    start = blend(hex_rgb(pal["primary_container"]), bg, 0.85)
    mid = blend(hex_rgb(pal["secondary_container"]), bg, 0.55)
    # worst case along a linearGradient is one of the two stops
    return start, mid


for name, pal in LIGHT.items():
    a, b = banner_stops(pal)
    check("light/" + name, pal, a, b, ["#FFFFFF", "#FDFDFD"])
    for extra in (["#FFFFFF", pal["scl2"]]):
        check("light/" + name, pal, a, b, [])

for name, pal in DARK.items():
    a, b = banner_stops(pal)
    check("dark/" + name, pal, a, b, [])

# OLED: keep the dark ink, replace surfaces with the black ramp
for name, pal in DARK.items():
    oled = dict(pal)
    oled["background"] = "#000000"
    oled["surface"] = "#000000"
    check("oled/" + name, oled, blend(hex_rgb(oled["primary_container"]), hex_rgb("#000000"), 0.85),
          blend(hex_rgb(oled["secondary_container"]), hex_rgb("#000000"), 0.55), OLED_SURFACES)

if failures:
    print("CONTRAST FAILURES (%d)" % len(failures))
    for f in failures:
        print("  -", f)
    raise SystemExit(1)

print("All contrast checks passed for 4 light, 4 dark and 4 OLED palettes.")
for name, pal in LIGHT.items():
    a, b = banner_stops(pal)
    print(f"  light/{name}: banner worst={min(contrast(hex_rgb(pal[k]), s) for k in ('on_surface','on_surface_variant','expense','income') for s in (a,b)):.2f}")
