#!/usr/bin/env python3
# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
"""Draws the Outline and Minimal icon styles, one icon and its _dark variant per Material icon name.

Outline draws a line pictogram per kind (folders: an outline folder with the pictogram as a corner badge); Minimal a
rounded square with a label of at most two letters. The pictograms and the label font are drawn here; from each
Material icon only its main color is read, so a kind keeps its color across styles. Also draws the tool window stripe icons in all three styles (icons/toolwindows/<style>/). Run from the plugin folder: python3 -I tools/generate-style-icons.py
"""
import colorsys
import os
import re
from collections import Counter

RES = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "icons")
MATERIAL = os.path.join(RES, "material")

# Stroke glyphs on a 4-wide grid: x-height 2..6, ascender 0, baseline 6, descender 8.
GLYPHS = {
    "a": "M4 2V6M4 4A2 2 0 1 1 0 4A2 2 0 1 1 4 4",
    "b": "M0 0V6M0 4A2 2 0 1 0 4 4A2 2 0 1 0 0 4",
    "c": "M3.9 2.7A2.1 2.1 0 1 0 3.9 5.3",
    "d": "M4 0V6M4 4A2 2 0 1 1 0 4A2 2 0 1 1 4 4",
    "e": "M0.1 4H4A2 2 0 1 0 3.5 5.4",
    "f": "M3.6 0.4Q3.2 0 2.6 0Q1.6 0 1.6 1.3V6M0.3 2.4H3.3",
    "g": "M4 2V7Q4 8 2 8Q1 8 0.4 7.6M4 4A2 2 0 1 1 0 4A2 2 0 1 1 4 4",
    "h": "M0 0V6M0 4Q0 2 2 2Q4 2 4 4V6",
    "i": "M2 2.6V6M2 0.5V0.7",
    "j": "M2.6 2.6V7Q2.6 8 1 8M2.6 0.5V0.7",
    "k": "M0.4 0V6M3.8 2L0.4 4.6M1.7 3.6L4 6",
    "l": "M1.6 0V4.8Q1.6 6 3 6",
    "m": "M0 6V2M0 3.4Q0 2 1 2Q2 2 2 3.4V6M2 3.4Q2 2 3 2Q4 2 4 3.4V6",
    "n": "M0 6V2M0 4Q0 2 2 2Q4 2 4 4V6",
    "o": "M0 4A2 2 0 1 0 4 4A2 2 0 1 0 0 4",
    "p": "M0 2V8M0 4A2 2 0 1 0 4 4A2 2 0 1 0 0 4",
    "q": "M4 2V8M4 4A2 2 0 1 1 0 4A2 2 0 1 1 4 4",
    "r": "M0.6 6V2M0.6 4Q0.6 2 2.6 2H3.6",
    "s": "M3.7 2.4Q3 2 2 2Q0.3 2 0.3 3Q0.3 4 2 4Q3.7 4 3.7 5Q3.7 6 2 6Q1 6 0.3 5.6",
    "t": "M1.8 0.4V4.8Q1.8 6 3.4 6M0.3 2.2H3.5",
    "u": "M0 2V4Q0 6 2 6Q4 6 4 4M4 2V6",
    "v": "M0 2L2 6L4 2",
    "w": "M0 2L1 6L2 3.4L3 6L4 2",
    "x": "M0.2 2L3.8 6M3.8 2L0.2 6",
    "y": "M0 2L2 6M4 2L1.1 8",
    "z": "M0.2 2H3.8L0.2 6H3.8",
    "0": "M2 0Q0 0 0 3Q0 6 2 6Q4 6 4 3Q4 0 2 0Z",
    "1": "M0.8 1.2L2.4 0V6",
    "2": "M0.2 1Q0.8 0 2 0Q4 0 4 1.7Q4 3 0 6H4",
    "3": "M0.3 0.5Q1 0 2 0Q3.8 0 3.8 1.5Q3.8 3 1.6 3Q4 3 4 4.5Q4 6 2 6Q1 6 0.2 5.5",
    "4": "M3 6V0L0 4.2H4",
    "5": "M3.8 0H0.6L0.3 2.8Q1 2.4 2 2.4Q4 2.4 4 4.2Q4 6 2 6Q1 6 0.2 5.5",
    "6": "M3.5 0.3Q3 0 2 0Q0 0 0 3.6Q0 6 2 6Q4 6 4 4.2Q4 2.4 2 2.4Q0.6 2.4 0 3.4",
    "7": "M0 0H4L1.4 6",
    "8": "M2 3Q0.3 3 0.3 1.5Q0.3 0 2 0Q3.7 0 3.7 1.5Q3.7 3 2 3Q0 3 0 4.5Q0 6 2 6Q4 6 4 4.5Q4 3 2 3Z",
    "9": "M0.5 5.7Q1 6 2 6Q4 6 4 2.4Q4 0 2 0Q0 0 0 1.8Q0 3.6 2 3.6Q3.4 3.6 4 2.6",
    "+": "M2 2.2V5.8M0.2 4H3.8",
    "#": "M1.4 1.6L0.9 6.4M3.1 1.6L2.6 6.4M0.1 3.2H3.9M0.1 4.8H3.9",
}

# Short labels for the common kinds, two letters at most so they stay legible at 16 px; others are abbreviated
# from the icon name.
LABELS = {
    "kotlin": "kt", "java": "jv", "json": "jn", "javascript": "js", "typescript": "ts", "react": "jx",
    "react_ts": "tx", "python": "py", "go": "go", "rust": "rs", "ruby": "rb", "php": "ph", "c": "c", "cpp": "c+",
    "h": "h", "hpp": "h+", "csharp": "c#", "fsharp": "f#", "swift": "sw", "scala": "sc", "groovy": "gy",
    "gradle": "gr", "maven": "mv", "xml": "xm", "html": "ht", "css": "cs", "sass": "sa", "less": "ls",
    "markdown": "md", "readme": "i", "yaml": "ym", "toml": "tm", "console": "sh", "powershell": "ps",
    "database": "db", "docker": "dk", "git": "gt", "svg": "sv", "image": "im", "pdf": "pd", "zip": "zp",
    "document": "tx", "settings": "cf", "tune": "en", "lock": "lk", "log": "lg", "http": "ap", "vue": "vu",
    "svelte": "sl", "angular": "ng", "dart": "dt", "lua": "lu", "perl": "pl", "r": "r", "haskell": "hs",
    "elixir": "ex", "erlang": "er", "clojure": "cj", "julia": "jl", "kotlin_kts": "ks", "nodejs": "nd", "npm": "np",
    "yarn": "yn", "proto": "pb", "graphql": "gq", "terraform": "tf", "certificate": "ct", "key": "ky", "font": "ft",
    "audio": "au", "video": "vd", "table": "cv", "license": "li", "changelog": "ch", "test-js": "te",
    "test-ts": "te", "test-jsx": "te", "jar": "jr", "properties": "pp", "word": "dc", "excel": "xl",
    "powerpoint": "pt", "zig": "zg", "nim": "nm", "ocaml": "ml", "objective-c": "m", "assembly": "as",
    "makefile": "mk", "cmake": "cm", "jupyter": "nb", "kubernetes": "k8", "nginx": "nx", "editorconfig": "ec",
    "eslint": "es", "prettier": "pr", "babel": "bb", "webpack": "wp", "vite": "vi", "jest": "jt",
    "folder-src": "sr", "folder-test": "te", "folder-resource": "re", "folder-packages": "pk", "folder-git": "gt",
    "folder-github": "gh", "folder-idea": "ij", "folder-node": "np", "folder-docs": "dc", "folder-dist": "ot",
    "folder-config": "cf", "folder-images": "im", "folder-lib": "lb", "folder-scripts": "sh", "folder-gradle": "gr",
    "folder-docker": "dk", "folder-kubernetes": "k8", "folder-include": "in", "folder-log": "lg",
}
NO_LABEL = {"file", "folder", "folder-root"}


def label(name):
    base = name[:-6] if name.endswith("_light") else name
    if base in NO_LABEL:
        return ""
    if base in LABELS:
        return LABELS[base][:2]
    word = re.sub(r"^folder-", "", base)
    word = re.sub(r"[^a-z0-9]", "", word.lower())
    if len(word) <= 2:
        return word
    # first letter, then the next consonant: "typescript" -> "tp" reads better than "ty"
    rest = [ch for ch in word[1:] if ch not in "aeiou"]
    return word[0] + rest[0] if rest else word[:2]


def hex_rgb(h):
    h = h.lstrip("#")
    if len(h) == 3:
        h = "".join(c * 2 for c in h)
    return tuple(int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))


def rgb_hex(rgb):
    return "#" + "".join(f"{round(max(0, min(1, c)) * 255):02X}" for c in rgb)


def main_color(svg):
    colors = Counter(c.lower() for c in re.findall(r'fill="(#[0-9a-fA-F]{3,6})"', svg))
    best, score = "#90a4ae", -1.0
    for color, count in colors.items():
        r, g, b = hex_rgb(color)
        _, lightness, saturation = colorsys.rgb_to_hls(r, g, b)
        if lightness > 0.92 or lightness < 0.08:
            continue
        weight = count * (0.4 + saturation)
        if weight > score:
            best, score = color, weight
    return rgb_hex(hex_rgb(best))


def shade(color, lightness_delta, saturation_scale=1.0):
    h, l, s = colorsys.rgb_to_hls(*hex_rgb(color))
    return rgb_hex(colorsys.hls_to_rgb(h, max(0, min(1, l + lightness_delta)), s * saturation_scale))


def luminance(color):
    return sum(w * c for w, c in zip((0.2126, 0.7152, 0.0722), hex_rgb(color)))


def readable(color, dark):
    """Darkens a pale color on a light background and lightens a dim one on a dark background."""
    for _ in range(20):
        lum = luminance(color)
        if (dark and lum >= 0.28) or (not dark and lum <= 0.5):
            break
        color = shade(color, 0.04 if dark else -0.04)
    return color


def text(label_text, cx, cy, max_w, max_h, color, width):
    """The label as stroked paths centered on (cx, cy), scaled to fit max_w x max_h."""
    if not label_text:
        return ""
    n = len(label_text)
    units = n * 4 + (n - 1) * 0.9
    scale = min(max_w / units, max_h / 6)
    x0 = cx - units * scale / 2
    y0 = cy - 3 * scale
    parts = []
    for i, ch in enumerate(label_text):
        glyph = GLYPHS.get(ch)
        if glyph:
            parts.append(f'<path transform="translate({x0 + i * 4.9 * scale:.2f} {y0:.2f}) scale({scale:.3f})" d="{glyph}"/>')
    sw = width / scale
    return (f'<g fill="none" stroke="{color}" stroke-width="{sw:.2f}" stroke-linecap="round" '
            f'stroke-linejoin="round">{"".join(parts)}</g>')


def svg(body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16">{body}</svg>\n'


# Outline pictograms on the 16 px grid, drawn with 1.5 px strokes: (theme foreground strokes, accent strokes, accent fills).
PICTOGRAMS = {
    "page": ("M4 1.75H9.5L12.25 4.5V14.25H4ZM9.5 1.75V4.5H12.25", "M6.5 8.5H10M6.5 11.25H9", ""),
    "code": ("M4 1.75H9.5L12.25 4.5V14.25H4ZM9.5 1.75V4.5H12.25", "M7 7.75L5.5 9.75L7 11.75M9.5 7.75L11 9.75L9.5 11.75", ""),
    "gear": ("M8 1.75V3.25M8 12.75V14.25M1.75 8H3.25M12.75 8H14.25M3.6 3.6L4.65 4.65M11.35 11.35L12.4 12.4"
             "M3.6 12.4L4.65 11.35M11.35 4.65L12.4 3.6M3.5 8A4.5 4.5 0 1 0 12.5 8A4.5 4.5 0 1 0 3.5 8", "",
             "M6.25 8A1.75 1.75 0 1 0 9.75 8A1.75 1.75 0 1 0 6.25 8"),
    "lock": ("M5 7V5A3 3 0 0 1 11 5V7M3.25 8.25Q3.25 7 4.5 7H11.5Q12.75 7 12.75 8.25V13Q12.75 14.25 11.5 14.25H4.5"
             "Q3.25 14.25 3.25 13Z", "M8 9.75V11.5", ""),
    "database": ("M3 4A5 2 0 1 0 13 4A5 2 0 1 0 3 4M3 4V12A5 2 0 0 0 13 12V4", "M3 8A5 2 0 0 0 13 8", ""),
    "image": ("M3.25 2.75H12.75Q14 2.75 14 4V12Q14 13.25 12.75 13.25H3.25Q2 13.25 2 12V4Q2 2.75 3.25 2.75Z",
              "M2.5 12L6.25 8.25L9 11L10.5 9.5L13.5 12.5", "M9.5 6A1.25 1.25 0 1 0 12 6A1.25 1.25 0 1 0 9.5 6"),
    "globe": ("M2 8A6 6 0 1 0 14 8A6 6 0 1 0 2 8M2.25 8H13.75", "M8 2Q5 5 5 8Q5 11 8 14Q11 11 11 8Q11 5 8 2", ""),
    "terminal": ("M3.25 2.75H12.75Q14 2.75 14 4V12Q14 13.25 12.75 13.25H3.25Q2 13.25 2 12V4Q2 2.75 3.25 2.75ZM8.25 10.5H11",
                 "M4.75 6.25L7 8.25L4.75 10.25", ""),
    "braces": ("M5.25 2.25Q3.5 2.25 3.5 4V6.25Q3.5 8 1.75 8Q3.5 8 3.5 9.75V12Q3.5 13.75 5.25 13.75"
               "M10.75 2.25Q12.5 2.25 12.5 4V6.25Q12.5 8 14.25 8Q12.5 8 12.5 9.75V12Q12.5 13.75 10.75 13.75",
               "M6.6 8H6.7M9.3 8H9.4", ""),
    "angle": ("M5 3.75L1.75 8L5 12.25M11 3.75L14.25 8L11 12.25", "M9.25 2.75L6.75 13.25", ""),
    "cup": ("M2.75 5.75H11V9.25A3.25 3.25 0 0 1 7.75 12.5H6A3.25 3.25 0 0 1 2.75 9.25Z"
            "M11 6.75H12.25A1.5 1.5 0 0 1 12.25 9.75H10.75M2 14.25H11.75", "M5.25 1.75Q4.5 2.75 5.25 4M8.25 1.75Q7.5 2.75 8.25 4", ""),
    "kotlin": ("M3.5 2.25V13.75M3.5 8.5H6.75", "M12.5 2.25L6.75 8L12.5 13.75", ""),
    "container": ("M2.75 4.25H13.25Q14.25 4.25 14.25 5.25V11.25Q14.25 12.25 13.25 12.25H2.75Q1.75 12.25 1.75 11.25V5.25"
                  "Q1.75 4.25 2.75 4.25Z", "M5 6.5V10M8 6.5V10M11 6.5V10", ""),
    "branch": ("M3 3.5A1.5 1.5 0 1 0 6 3.5A1.5 1.5 0 1 0 3 3.5M3 12.5A1.5 1.5 0 1 0 6 12.5A1.5 1.5 0 1 0 3 12.5"
               "M10 4.5A1.5 1.5 0 1 0 13 4.5A1.5 1.5 0 1 0 10 4.5M4.5 5V11", "M11.5 6Q11.5 10 5.75 11.5", ""),
    "markdown": ("M3 3.75H13Q14.25 3.75 14.25 5V11Q14.25 12.25 13 12.25H3Q1.75 12.25 1.75 11V5Q1.75 3.75 3 3.75Z",
                 "M4.25 10V6L6.25 8.25L8.25 6V10M11.25 6V10M9.75 8.5L11.25 10L12.75 8.5", ""),
    "info": ("M2 8A6 6 0 1 0 14 8A6 6 0 1 0 2 8", "M8 7.25V11.25M8 4.75V4.85", ""),
    "blocks": ("M2.25 9.25H7.25V14H2.25ZM8.75 9.25H13.75V14H8.75Z", "M5.5 2.5H10.5V7.25H5.5Z", ""),
    "package": ("M8 1.75L13.75 4.75V11.25L8 14.25L2.25 11.25V4.75ZM2.5 4.9L8 7.75L13.5 4.9M8 7.75V14", "M5 3.3L10.75 6.3", ""),
    "flask": ("M5.75 1.75H10.25M6.75 1.75V6.25L2.75 13Q2.5 14.25 3.75 14.25H12.25Q13.5 14.25 13.25 13L9.25 6.25V1.75",
              "M4.5 10.75H11.5", ""),
    "audio": ("M5.75 12V3.5L13.25 2V10.5", "", "M2.25 12A1.75 1.75 0 1 0 5.75 12A1.75 1.75 0 1 0 2.25 12"
              "M9.75 10.5A1.75 1.75 0 1 0 13.25 10.5A1.75 1.75 0 1 0 9.75 10.5"),
    "video": ("M3 3.75H9.25Q10.5 3.75 10.5 5V11Q10.5 12.25 9.25 12.25H3Q1.75 12.25 1.75 11V5Q1.75 3.75 3 3.75Z",
              "M10.5 7L14.25 5V11L10.5 9", ""),
    "archive": ("M4 1.75H12Q13.25 1.75 13.25 3V13Q13.25 14.25 12 14.25H4Q2.75 14.25 2.75 13V3Q2.75 1.75 4 1.75Z",
                "M8 2V4.25M8 5.75V7.25M7 8.75H9V11.5H7Z", ""),
    "table": ("M3 2.75H13Q14.25 2.75 14.25 4V12Q14.25 13.25 13 13.25H3Q1.75 13.25 1.75 12V4Q1.75 2.75 3 2.75ZM6 6.5V13",
              "M2 6.5H14", ""),
    "key": ("M2 8A3 3 0 1 0 8 8A3 3 0 1 0 2 8M8 8H14.25M12.25 8V10.5", "M14.25 8V10.25", ""),
    "font": ("M2.75 13.75L8 2.25L13.25 13.75", "M5 9.5H11", ""),
    "lines": ("M5.5 4H13.75M5.5 8H13.75M5.5 12H13.75", "M2.25 4H2.35M2.25 8H2.35M2.25 12H2.35", ""),
    "ribbon": ("M4 6.25A4 4 0 1 0 12 6.25A4 4 0 1 0 4 6.25", "M5.5 9.5L4.5 14.25L8 12.5L11.5 14.25L10.5 9.5", ""),
    "clock": ("M2 8A6 6 0 1 0 14 8A6 6 0 1 0 2 8", "M8 4.5V8L10.5 9.5", ""),
    "drop": ("M8 1.75Q3.25 7.25 3.25 10A4.75 4.75 0 0 0 12.75 10Q12.75 7.25 8 1.75Z", "M5.75 10.25A2.25 2.25 0 0 0 8 12.5", ""),
    "pen": ("M3 13Q4.5 4.5 13 3", "M1.75 11.75H4.25V14.25H1.75ZM11.75 1.75H14.25V4.25H11.75Z", ""),
    "sliders": ("M2 4.5H14M2 11.5H14", "", "M3.75 4.5A1.75 1.75 0 1 0 7.25 4.5A1.75 1.75 0 1 0 3.75 4.5"
                "M8.75 11.5A1.75 1.75 0 1 0 12.25 11.5A1.75 1.75 0 1 0 8.75 11.5"),
    "js": ("M3.25 2H12.75Q14 2 14 3.25V12.75Q14 14 12.75 14H3.25Q2 14 2 12.75V3.25Q2 2 3.25 2Z",
           "M9.5 5.5V10Q9.5 11.75 7.75 11.75Q6.5 11.75 5.75 10.75", ""),
    "python": ("M11 2.75Q11 1.75 9.5 1.75H6.5Q5 1.75 5 3.25V5.5Q5 7.5 7 7.5H9Q11 7.5 11 9.5V12.75Q11 14.25 9.5 14.25H6.5"
               "Q5 14.25 5 13.25", "", "M7 4A0.75 0.75 0 1 0 8.5 4A0.75 0.75 0 1 0 7 4"),
    "go": ("M6.25 8A3.75 3.75 0 1 0 13.75 8A3.75 3.75 0 1 0 6.25 8", "M1.75 5.5H4.5M1 8H4M1.75 10.5H4.5", ""),
    "rust": ("M8 1.75L13.5 4.9V11.1L8 14.25L2.5 11.1V4.9Z", "M5.75 8A2.25 2.25 0 1 0 10.25 8A2.25 2.25 0 1 0 5.75 8", ""),
    "home": ("M2.25 7.75L8 2.5L13.75 7.75M3.75 6.5V13.75H12.25V6.5", "M6.75 13.75V10H9.25V13.75", ""),
    "export": ("M8 2.25V10.25M4.75 7L8 10.25L11.25 7", "M2.5 13.75H13.5", ""),
}

# The first rule whose pattern matches part of the icon name picks its pictogram; the order settles overlaps.
PICTOGRAM_RULES = [
    (r"^(file|document|word|pdf|powerpoint|text)$", "page"),
    (r"test|spec|jest|mocha|cypress|vitest|karma|playwright|benchmark", "flask"),
    (r"^(folder-root)$", "home"),
    (r"^(java|javaclass|jar|folder-java)$", "cup"),
    (r"kotlin", "kotlin"),
    (r"docker|container|podman", "container"),
    (r"^(git|folder-git|folder-github|folder-gitlab|github|gitlab)$|git", "branch"),
    (r"lock|secure|auth|security|private|shield", "lock"),
    (r"key|cert|certificate", "key"),
    (r"database|sql|prisma|mongo|redis|folder-db|migration|graphql", "database"),
    (r"image|img|picture|photo|icon|favicon|images", "image"),
    (r"svg|vector|figma|sketch|design", "pen"),
    (r"audio|music|sound|mp3", "audio"),
    (r"video|movie|animation", "video"),
    (r"zip|archive|tar|compressed", "archive"),
    (r"table|csv|excel|sheet", "table"),
    (r"font|typography", "font"),
    (r"^log$|logs?$|folder-log", "lines"),
    (r"license|legal", "ribbon"),
    (r"changelog|history|cron|time|clock", "clock"),
    (r"readme|info|help|contributing", "info"),
    (r"markdown|^md$|mdx|docs?$|folder-docs|asciidoc|restructuredtext|^tex$|latex", "markdown"),
    (r"http|api|url|server|network|web|www|public|cloud|netlify|vercel|nginx", "globe"),
    (r"console|shell|bash|zsh|^folder-scripts?$|command|^bat$|powershell|terminal|makefile", "terminal"),
    (r"json|jsonl|json5", "braces"),
    (r"xml|html|xsl|xaml|vue|svelte|angular|template|views?$|layout", "angle"),
    (r"css|sass|scss|less|stylus|tailwind|postcss|style|theme", "drop"),
    (r"gradle|maven|build|make|cmake|bazel|webpack|vite|rollup|babel|gulp|grunt|^ant$|dist$|folder-out$", "blocks"),
    (r"npm|node|yarn|pnpm|package|bower|module|lib|vendor|dependencies|nuget|composer|resource", "package"),
    (r"export|download|upload|deploy|release", "export"),
    (r"env|tune|yaml|yml|toml|properties|ini|dotenv|editorconfig", "sliders"),
    (r"config|settings|lint|prettier|tool|admin|ci$|ci-", "gear"),
    (r"^folder-(src|source|app|core)$", "code"),
    (r"^(javascript|javascript-map|folder-javascript)$", "js"),
    (r"^(python|python-misc|folder-python)$", "python"),
    (r"^(go|go-mod|folder-go)$", "go"),
    (r"^(rust|folder-rust)$", "rust"),
]


def pictogram(name):
    base = name[:-6] if name.endswith("_light") else name
    for pattern, key in PICTOGRAM_RULES:
        if re.search(pattern, base):
            return key
    if base.startswith("folder"):
        return None
    return "code"


def strokes(d, color, width, extra=""):
    if not d:
        return ""
    return (f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width:g}" stroke-linecap="round" '
            f'stroke-linejoin="round"{extra}/>')


def draw_pictogram(key, fg, accent, width=1.5):
    lines, accents, fills = PICTOGRAMS[key]
    return strokes(lines, fg, width) + strokes(accents, accent, width) + (f'<path d="{fills}" fill="{accent}"/>' if fills else "")


# A folder with its lower right corner left open for the badge.
FOLDER_OPEN_CORNER = "M7 13.75H2.75Q1.75 13.75 1.75 12.75V3.25Q1.75 2.25 2.75 2.25H6L7.5 3.75H13.25Q14.25 3.75 14.25 4.75V7"
FOLDER_FULL = "M1.75 3.25Q1.75 2.25 2.75 2.25H6L7.5 3.75H13.25Q14.25 3.75 14.25 4.75V12.75Q14.25 13.75 13.25 13.75H2.75Q1.75 13.75 1.75 12.75Z"


def outline(name, color, dark):
    fg = "#CED0D6" if dark else "#6C707E"
    accent = readable(shade(color, 0.08 if dark else 0), dark)
    key = pictogram(name)
    if not name.startswith("folder"):
        return svg(draw_pictogram(key, fg, accent))
    if key is None:
        return svg(strokes(FOLDER_FULL, fg, 1.5) + f'<path d="M2.5 4.5H13.5" stroke="{accent}" stroke-width="1.5" stroke-linecap="round"/>')
    scale = 0.55
    badge = draw_pictogram(key, accent, accent, 1.4 / scale)
    return svg(strokes(FOLDER_OPEN_CORNER, fg, 1.5) + f'<g transform="translate(7 7) scale({scale})">{badge}</g>')


def minimal(name, color, dark):
    fill = shade(color, -0.06, 0.9) if dark else color
    ink = "#1E1F22" if luminance(fill) > 0.62 else "#FFFFFF"
    lab = label(name)
    if name.startswith("folder"):
        body = f'<path d="M1 3Q1 2 2 2H6L7.5 3.5H14Q15 3.5 15 4.5V13Q15 14 14 14H2Q1 14 1 13Z" fill="{fill}"/>'
        body += text(lab, 8, 9, 12, 6, ink, 1.6)
    else:
        body = f'<rect x="1" y="1" width="14" height="14" rx="3" fill="{fill}"/>'
        body += text(lab, 8, 8.2, 12, 7.5, ink, 1.7)
    return svg(body)


# Tool window stripe icons: platform icon path (as the IconPathPatcher sees it) -> (our name, pictogram, Material color).
# Pictograms use the same 16 px grid and 1.5 px strokes as the file pictograms above.
TOOL_WINDOW_PICTOGRAMS = {
    "project": (FOLDER_FULL, "M2.5 6H13.5", ""),
    "commit": ("M1.5 8H4.75M11.25 8H14.5", "M4.75 8A3.25 3.25 0 1 0 11.25 8A3.25 3.25 0 1 0 4.75 8", ""),
    "notifications": ("M3.75 7Q3.75 2.5 8 2.5Q12.25 2.5 12.25 7V11L13.5 12.5H2.5L3.75 11Z", "M6.5 14.5H9.5", ""),
    "problems": ("M8 1.75L14.5 13.75H1.5Z", "M8 6V9.25M8 11.5V11.6", ""),
    "structure": ("M2.25 2.75H5.75M4 2.75V12.25H7M4 7.5H7", "M8.5 2.75H13.75M9 7.5H13.75M9 12.25H13.75", ""),
    "bookmarks": ("M4 1.75H12V14.25L8 11L4 14.25Z", "M6.25 5.25H9.75", ""),
    "todo": ("M7 4H14M7 8H14M7 12H14", "M1.75 4L3 5.25L5 2.75M1.75 8L3 9.25L5 6.75M2 12H4.5", ""),
    "run": ("", "M4.25 2.75L13 8L4.25 13.25Z", ""),
    "debug": ("M4.75 6.5Q4.75 4.25 8 4.25Q11.25 4.25 11.25 6.5V10.5Q11.25 14 8 14Q4.75 14 4.75 10.5Z"
              "M6 4.5L5 2.25M10 4.5L11 2.25M1.75 8.25H4.75M11.25 8.25H14.25M2.25 12.5L4.75 11.25M13.75 12.5L11.25 11.25",
              "M8 7V11.5", ""),
    "services": ("M2.25 2.25H13.75V6.75H2.25ZM2.25 9.25H13.75V13.75H2.25Z", "M4.75 4.5H5M4.75 11.5H5M7.5 4.5H11.25M7.5 11.5H11.25", ""),
    "build": ("M2 14L8.25 7.75", "M6.75 4L9.5 1.75L14.25 6.5L12 9.25Z", ""),
    "find": ("M2.25 6.75A4.5 4.5 0 1 0 11.25 6.75A4.5 4.5 0 1 0 2.25 6.75", "M10.25 10.25L14 14", ""),
    "hierarchy": ("M5.75 1.75H10.25V5.25H5.75ZM8 5.25V8M3.5 8H12.5M3.5 8V10.75M12.5 8V10.75",
                  "M1.75 10.75H5.25V14.25H1.75ZM10.75 10.75H14.25V14.25H10.75Z", ""),
    "more": ("", "", "M1.75 8A1.25 1.25 0 1 0 4.25 8A1.25 1.25 0 1 0 1.75 8M6.75 8A1.25 1.25 0 1 0 9.25 8A1.25 1.25 0 1 0 6.75 8"
             "M11.75 8A1.25 1.25 0 1 0 14.25 8A1.25 1.25 0 1 0 11.75 8"),
    "messages": ("M2.75 2.5H13.25Q14.25 2.5 14.25 3.5V10.5Q14.25 11.5 13.25 11.5H7L3.75 14V11.5H2.75Q1.75 11.5 1.75 10.5V3.5"
                 "Q1.75 2.5 2.75 2.5Z", "M4.75 5.75H11.25M4.75 8.25H9", ""),
    "pullRequests": ("M2.5 3.25A1.5 1.5 0 1 0 5.5 3.25A1.5 1.5 0 1 0 2.5 3.25M2.5 12.75A1.5 1.5 0 1 0 5.5 12.75A1.5 1.5 0 1 0 2.5 12.75"
                     "M10.5 12.75A1.5 1.5 0 1 0 13.5 12.75A1.5 1.5 0 1 0 10.5 12.75M4 4.75V11.25",
                     "M12 11.25V6Q12 4 10 4H7.5M9 2.5L7.5 4L9 5.5", ""),
    "maven": ("M2.25 13V3.75L8 9.5L13.75 3.75V13", "M8 11.5V13", ""),
}


def circle(cx, cy, r):
    return f"M{cx - r:g} {cy:g}A{r:g} {r:g} 0 1 0 {cx + r:g} {cy:g}A{r:g} {r:g} 0 1 0 {cx - r:g} {cy:g}Z"


def rounded(x, y, w, h, r):
    return (f"M{x + r:g} {y:g}H{x + w - r:g}Q{x + w:g} {y:g} {x + w:g} {y + r:g}V{y + h - r:g}Q{x + w:g} {y + h:g} {x + w - r:g} {y + h:g}"
            f"H{x + r:g}Q{x:g} {y + h:g} {x:g} {y + h - r:g}V{y + r:g}Q{x:g} {y:g} {x + r:g} {y:g}Z")


# Material tool window icons are filled two-tone shapes, unlike the platform's line icons, so the style is visible
# in the stripe at a glance. Each part: (path, tone, stroke width or 0 for a fill); tones are the kind's color, a
# lighter and a darker shade of it, and white.
MATERIAL_TOOL_WINDOWS = {
    "project": [("M1 3.5Q1 2.5 2 2.5H6L7.5 4H14Q15 4 15 5V12.5Q15 13.5 14 13.5H2Q1 13.5 1 12.5Z", "dark", 0),
                (rounded(1, 5.5, 14, 8, 1), "main", 0)],
    "commit": [("M1 7H15V9H1Z", "dark", 0), (circle(8, 8, 4.5) + circle(8, 8, 2), "main", 0)],
    "branch": [("M4.5 4V12M11.5 5.5Q11.5 9.5 5 11", "dark", 2),
               (circle(4.5, 3.5, 2) + circle(4.5, 12.5, 2) + circle(11.5, 4, 2), "main", 0)],
    "notifications": [(circle(8, 13.25, 1.75), "dark", 0), ("M8 1.5Q12.5 1.5 12.5 6.5V10L14 12H2L3.5 10V6.5Q3.5 1.5 8 1.5Z", "main", 0)],
    "problems": [("M8 1.25Q8.9 1.25 9.4 2.1L14.8 12.4Q15.4 14 13.6 14H2.4Q0.6 14 1.2 12.4L6.6 2.1Q7.1 1.25 8 1.25Z", "main", 0),
                 ("M7.1 5.5H8.9L8.6 9.5H7.4Z" + circle(8, 11.5, 1), "white", 0)],
    "structure": [("M3 5.5V12.75H6M3 7.75H6", "dark", 1.5), (rounded(1, 1.5, 7, 4, 1), "main", 0),
                  (rounded(6, 6, 9, 3.5, 1) + rounded(6, 11, 9, 3.5, 1), "light", 0)],
    "bookmarks": [("M3.5 2.5Q3.5 1 5 1H11Q12.5 1 12.5 2.5V15L8 11.5L3.5 15Z", "main", 0), ("M6 4H10", "white", 1.5)],
    "todo": [(rounded(1, 1, 14, 14, 3), "main", 0), ("M4.5 8.25L7 10.75L11.75 5.5", "white", 2)],
    "run": [("M4 2.6Q4 1.3 5.2 2L13.6 7Q14.6 8 13.6 9L5.2 14Q4 14.7 4 13.4Z", "main", 0)],
    "debug": [("M1.5 8.5H4M12 8.5H14.5M2 13L4.5 11.5M14 13L11.5 11.5M2.5 4.5L4.5 6M13.5 4.5L11.5 6", "dark", 1.5),
              ("M5.5 4.5Q5.5 2 8 2Q10.5 2 10.5 4.5Z", "dark", 0),
              ("M4 7Q4 5 6 5H10Q12 5 12 7V10.5Q12 15 8 15Q4 15 4 10.5Z", "main", 0), ("M8 6.75V13.25", "white", 1.25)],
    "services": [(rounded(1, 1.5, 14, 5.5, 1.5), "main", 0), (rounded(1, 9, 14, 5.5, 1.5), "dark", 0),
                 (circle(4, 4.25, 1) + circle(4, 11.75, 1), "white", 0), ("M7 4.25H12M7 11.75H12", "white", 1.5)],
    "build": [("M2.25 13.75L8.5 7.5", "dark", 2.5), ("M6 4.5L9 1.5L14.5 7L11.5 10Z", "main", 0)],
    "find": [(circle(6.5, 6.5, 4), "light", 0), (circle(6.5, 6.5, 4), "main", 2), ("M10 10L14 14", "main", 3)],
    "hierarchy": [("M8 5V8M3.5 8H12.5M3.5 8V11M12.5 8V11", "dark", 1.5), (rounded(5.5, 1, 5, 4, 1), "main", 0),
                  (rounded(1, 11, 5, 4, 1) + rounded(10, 11, 5, 4, 1), "light", 0)],
    "messages": [("M2.5 1.5H13.5Q15 1.5 15 3V10Q15 11.5 13.5 11.5H7L3.5 14.5V11.5H2.5Q1 11.5 1 10V3Q1 1.5 2.5 1.5Z", "main", 0),
                 ("M4.5 5H11.5M4.5 8H9", "white", 1.5)],
    "package": [("M8 1L15 4.5L8 8L1 4.5Z", "light", 0), ("M1 4.5L8 8V15L1 11.5Z", "main", 0), ("M15 4.5L8 8V15L15 11.5Z", "dark", 0)],
    "more": [(circle(2.5, 8, 1.75) + circle(8, 8, 1.75) + circle(13.5, 8, 1.75), "main", 0)],
    "terminal": [(rounded(1, 2, 14, 12, 2), "main", 0), ("M4 6L6.5 8.25L4 10.5M8 10.5H12", "white", 1.6)],
    "pullRequests": [("M4 4.5V11.5M12 11.5V6.5Q12 4 9.5 4H8", "dark", 2), ("M9 1.5V6.5L6 4Z", "main", 0),
                     (circle(4, 3.5, 2) + circle(4, 12.5, 2) + circle(12, 12.5, 2), "main", 0)],
    "blocks": [(rounded(1, 8.5, 6.5, 6.5, 1), "main", 0), (rounded(8.5, 8.5, 6.5, 6.5, 1), "dark", 0),
               (rounded(4.75, 1, 6.5, 6.5, 1), "light", 0)],
    "maven": [(rounded(1, 1, 14, 14, 3), "main", 0), ("M4.25 11.5V4.75L8 9L11.75 4.75V11.5", "white", 1.8)],
    "database": [("M2 3.5V12.5Q2 14.75 8 14.75Q14 14.75 14 12.5V3.5Z", "main", 0),
                 ("M2 3.5A6 2.25 0 1 0 14 3.5A6 2.25 0 1 0 2 3.5Z", "light", 0), ("M2 8.25Q2 10.5 8 10.5Q14 10.5 14 8.25", "dark", 1.2)],
}


def material_tool_window(key, color, dark):
    main = shade(color, 0.04) if dark else shade(color, -0.04)
    tones = {"main": main, "light": shade(main, 0.18), "dark": shade(main, -0.16), "white": "#FFFFFF"}
    parts = []
    for d, tone, width in MATERIAL_TOOL_WINDOWS[key]:
        if width:
            parts.append(strokes(d, tones[tone], width))
        else:
            parts.append(f'<path d="{d}" fill="{tones[tone]}" fill-rule="evenodd"/>')
    return "".join(parts)


TOOL_WINDOW_ICONS = {
    "/expui/toolwindows/project.svg": ("project", "project", "#42A5F5"),
    "/expui/toolwindows/commit.svg": ("commit", "commit", "#66BB6A"),
    "/expui/toolwindows/vcs.svg": ("vcs", "branch", "#F4511E"),
    "/expui/toolwindows/notifications.svg": ("notifications", "notifications", "#FFB300"),
    "/expui/toolwindows/problems.svg": ("problems", "problems", "#EF5350"),
    "/expui/toolwindows/structure.svg": ("structure", "structure", "#7E57C2"),
    "/expui/toolwindows/bookmarks.svg": ("bookmarks", "bookmarks", "#EC407A"),
    "/expui/toolwindows/todo.svg": ("todo", "todo", "#26A69A"),
    "/expui/toolwindows/run.svg": ("run", "run", "#43A047"),
    "/expui/toolwindows/debug.svg": ("debug", "debug", "#FF7043"),
    "/expui/toolwindows/services.svg": ("services", "services", "#5C6BC0"),
    "/expui/toolwindows/build.svg": ("build", "build", "#8D6E63"),
    "/expui/toolwindows/find.svg": ("find", "find", "#29B6F6"),
    "/expui/toolwindows/hierarchy.svg": ("hierarchy", "hierarchy", "#AB47BC"),
    "/expui/toolwindows/messages.svg": ("messages", "messages", "#26C6DA"),
    "/expui/toolwindows/dependencies.svg": ("dependencies", "package", "#FFA726"),
    "/expui/toolwindows/toolWindowOverflow.svg": ("more", "more", "#90A4AE"),
    "/icons/expui/toolwindow/terminal.svg": ("terminal", "terminal", "#78909C"),
    "/org/jetbrains/plugins/github/expui/pullRequests.svg": ("pullRequests", "pullRequests", "#9CCC65"),
    "/icons/expui/gradle.svg": ("gradle", "blocks", "#4DB6AC"),
    "/images/expui/toolwindow/maven.svg": ("maven", "maven", "#E57373"),
    "/icons/phantom/toolwindow/database.svg": ("database", "database", "#FFCA28"),
}


def tool_window_svg(body, size):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 16 16">{body}</svg>\n')


def tool_window(key, color, style, dark):
    """Material: a filled two-tone shape in its color; Outline: theme strokes with a colored accent; Minimal: a colored tile."""
    lines, accents, fills = {**PICTOGRAMS, **TOOL_WINDOW_PICTOGRAMS}[key]
    fg = "#CED0D6" if dark else "#6C707E"
    accent = readable(shade(color, 0.08 if dark else 0), dark)
    if style == "material":
        return material_tool_window(key, color, dark)
    if style == "outline":
        return strokes(lines, fg, 1.5) + strokes(accents, accent, 1.5) + (f'<path d="{fills}" fill="{accent}"/>' if fills else "")
    tile = shade(color, -0.06, 0.9) if dark else color
    ink = "#1E1F22" if luminance(tile) > 0.62 else "#FFFFFF"
    inner = strokes(lines, ink, 2) + strokes(accents, ink, 2) + (f'<path d="{fills}" fill="{ink}"/>' if fills else "")
    return f'<rect x="0.5" y="0.5" width="15" height="15" rx="3.5" fill="{tile}"/><g transform="translate(2.4 2.4) scale(0.7)">{inner}</g>'


def tool_windows():
    for style in ("material", "outline", "minimal"):
        out = os.path.join(RES, "toolwindows", style)
        os.makedirs(out, exist_ok=True)
        for old in os.listdir(out):
            os.remove(os.path.join(out, old))
        for name, key, color in TOOL_WINDOW_ICONS.values():
            for dark in (False, True):
                body = tool_window(key, color, style, dark)
                for size, suffix in ((16, ""), (20, "@20x20")):
                    path = os.path.join(out, name + suffix + ("_dark" if dark else "") + ".svg")
                    with open(path, "w", encoding="utf-8") as f:
                        f.write(tool_window_svg(body, size))
    with open(os.path.join(RES, "toolwindows", "mapping.txt"), "w", encoding="utf-8") as f:
        f.write("# Generated by tools/generate-style-icons.py: platform tool window icon path, icon name\n")
        for path, (name, _, _) in TOOL_WINDOW_ICONS.items():
            f.write(f"{path} {name}\n")
    print(f"{len(TOOL_WINDOW_ICONS)} tool window icons per style")


def main():
    tool_windows()
    names = sorted(f[:-4] for f in os.listdir(MATERIAL) if f.endswith(".svg"))
    for style, draw in (("outline", outline), ("minimal", minimal)):
        out = os.path.join(RES, style)
        os.makedirs(out, exist_ok=True)
        for old in os.listdir(out):
            os.remove(os.path.join(out, old))
        for name in names:
            with open(os.path.join(MATERIAL, name + ".svg"), encoding="utf-8") as f:
                color = main_color(f.read())
            if name in NO_LABEL:
                color = "#8C95A8" if name != "folder-root" else "#5C8DE8"
            for dark in (False, True):
                with open(os.path.join(out, name + ("_dark" if dark else "") + ".svg"), "w", encoding="utf-8") as f:
                    f.write(draw(name, color, dark))
    print(f"{len(names)} icons per style")


if __name__ == "__main__":
    main()
