#!/usr/bin/env python3
# Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
"""Draws the Outline and Minimal icon styles, one icon and its _dark variant per Material icon name.

The shapes and the label font are drawn here; from each Material icon only its main color is read, so a kind keeps
its color across styles. Run from the plugin folder: python3 -I tools/generate-style-icons.py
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

# Short labels for the common kinds; others are abbreviated from the icon name.
LABELS = {
    "kotlin": "kt", "java": "java", "json": "json", "javascript": "js", "typescript": "ts", "react": "jsx",
    "react_ts": "tsx", "python": "py", "go": "go", "rust": "rs", "ruby": "rb", "php": "php", "c": "c", "cpp": "c++",
    "h": "h", "hpp": "h++", "csharp": "c#", "fsharp": "f#", "swift": "sw", "scala": "sc", "groovy": "gy",
    "gradle": "gr", "maven": "mvn", "xml": "xml", "html": "html", "css": "css", "sass": "sass", "less": "less",
    "markdown": "md", "readme": "i", "yaml": "yml", "toml": "toml", "console": "sh", "powershell": "ps",
    "database": "sql", "docker": "dk", "git": "git", "svg": "svg", "image": "img", "pdf": "pdf", "zip": "zip",
    "document": "txt", "settings": "cfg", "tune": "env", "lock": "lck", "log": "log", "http": "http", "vue": "vue",
    "svelte": "sv", "angular": "ng", "dart": "dt", "lua": "lua", "perl": "pl", "r": "r", "haskell": "hs",
    "elixir": "ex", "erlang": "erl", "clojure": "clj", "julia": "jl", "kotlin_kts": "kts", "nodejs": "npm",
    "npm": "npm", "yarn": "yarn", "proto": "pb", "graphql": "gql", "terraform": "tf", "certificate": "crt",
    "key": "key", "font": "ttf", "audio": "mp3", "video": "mp4", "table": "csv", "license": "lic", "changelog": "chg",
    "test-js": "test", "test-ts": "test", "test-jsx": "test", "jar": "jar", "properties": "prop", "word": "doc",
    "excel": "xls", "powerpoint": "ppt", "zig": "zig", "nim": "nim", "ocaml": "ml", "objective-c": "m", "assembly": "asm",
    "makefile": "make", "cmake": "cmk", "jupyter": "nb", "kubernetes": "k8s", "nginx": "ngx", "editorconfig": "ec",
    "eslint": "es", "prettier": "pr", "babel": "bbl", "webpack": "wp", "vite": "vite", "jest": "jest",
    "folder-src": "src", "folder-test": "test", "folder-resource": "res", "folder-packages": "mod", "folder-git": "git",
    "folder-github": "gh", "folder-idea": "ij", "folder-node": "npm", "folder-docs": "doc", "folder-dist": "out",
    "folder-config": "cfg", "folder-images": "img", "folder-lib": "lib", "folder-scripts": "sh", "folder-gradle": "gr",
    "folder-docker": "dk", "folder-kubernetes": "k8s", "folder-include": "inc", "folder-log": "log",
}
NO_LABEL = {"file", "folder", "folder-root"}


def label(name):
    base = name[:-6] if name.endswith("_light") else name
    if base in NO_LABEL:
        return ""
    if base in LABELS:
        return LABELS[base]
    word = re.sub(r"^folder-", "", base)
    word = re.sub(r"[^a-z0-9]", "", word.lower())
    if len(word) <= 3:
        return word
    # first letter, then consonants: "typescript" -> "tys" is unreadable, "tsc" less so
    rest = [ch for ch in word[1:] if ch not in "aeiou"]
    return (word[0] + "".join(rest))[:3] if len(rest) >= 2 else word[:3]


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
    units = n * 4 + (n - 1) * 1.2
    scale = min(max_w / units, max_h / 6)
    x0 = cx - units * scale / 2
    y0 = cy - 3 * scale
    parts = []
    for i, ch in enumerate(label_text):
        glyph = GLYPHS.get(ch)
        if glyph:
            parts.append(f'<path transform="translate({x0 + i * 5.2 * scale:.2f} {y0:.2f}) scale({scale:.3f})" d="{glyph}"/>')
    sw = width / scale
    return (f'<g fill="none" stroke="{color}" stroke-width="{sw:.2f}" stroke-linecap="round" '
            f'stroke-linejoin="round">{"".join(parts)}</g>')


def svg(body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16">{body}</svg>\n'


FOLDER_PATH = "M1.5 3.5Q1.5 2.5 2.5 2.5H6L7.5 4H13.5Q14.5 4 14.5 5V12.5Q14.5 13.5 13.5 13.5H2.5Q1.5 13.5 1.5 12.5Z"


def outline(name, color, dark):
    fg = "#CED0D6" if dark else "#6C707E"
    accent = readable(shade(color, 0.08 if dark else 0), dark)
    first = label(name)[:1]
    if name.startswith("folder"):
        body = (f'<path d="{FOLDER_PATH}" fill="none" stroke="{fg}"/>'
                f'<path d="M2 3.4Q2 3 2.5 3H5.8L7 4.5H2Z" fill="{accent}"/>')
        if name.startswith("folder-root"):
            body += f'<circle cx="8" cy="9" r="2" fill="{accent}"/>'
        body += text(first, 8, 9.2, 5, 5, accent, 1.4)
    else:
        body = (f'<path d="M3.5 1.5H9.5L12.5 4.5V14.5H3.5Z" fill="none" stroke="{fg}" stroke-linejoin="round"/>'
                f'<path d="M9.5 1.5V4.5H12.5Z" fill="{accent}" stroke="{accent}" stroke-linejoin="round"/>')
        body += text(first, 8, 10, 6, 5.6, accent, 1.4) if first else f'<path d="M5.5 8.5H10.5M5.5 11H9" stroke="{accent}" stroke-linecap="round"/>'
    return svg(body)


def minimal(name, color, dark):
    fill = shade(color, -0.06, 0.9) if dark else color
    ink = "#1E1F22" if luminance(fill) > 0.62 else "#FFFFFF"
    lab = label(name)
    if name.startswith("folder"):
        body = f'<path d="M1 3Q1 2 2 2H6L7.5 3.5H14Q15 3.5 15 4.5V13Q15 14 14 14H2Q1 14 1 13Z" fill="{fill}"/>'
        body += text(lab, 8, 9, 11, 5, ink, 1.2)
    else:
        body = f'<rect x="1" y="1" width="14" height="14" rx="3" fill="{fill}"/>'
        body += text(lab, 8, 8.2, 12, 6.4, ink, 1.25)
    return svg(body)


def main():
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
