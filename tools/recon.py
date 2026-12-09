#!/usr/bin/env python3
"""NeoPlayer recon helper: dump a uiautomator XML as a readable tree summary.

Usage:
  recon.py tree <xml>              # all nodes with text/desc, showing clickable
  recon.py clickables <xml>        # clickable nodes only, with center coords
  recon.py token <xml> <text>      # center coords of first node matching text/desc
  recon.py rail <xml>              # nodes in the left rail column (x2 <= 240)
"""
import re
import sys
import xml.etree.ElementTree as ET


def center(bounds):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2, (x1, y1, x2, y2)


def label(n):
    t = (n.get("text") or "").strip()
    d = (n.get("content-desc") or "").strip()
    if t and d:
        return f"{t}|{d}"
    return t or d


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return
    cmd, path = sys.argv[1], sys.argv[2]
    root = ET.parse(path).getroot()
    nodes = list(root.iter("node"))

    if cmd == "tree":
        for n in nodes:
            lab = label(n)
            if not lab:
                continue
            c = center(n.get("bounds"))
            flag = "C" if n.get("clickable") == "true" else "-"
            where = f"@({c[0]},{c[1]}) {c[2]}" if c else "?"
            print(f"{flag} {where} {lab!r}")
    elif cmd == "clickables":
        for n in nodes:
            if n.get("clickable") != "true":
                continue
            c = center(n.get("bounds"))
            if not c:
                continue
            print(f"({c[0]},{c[1]})  bounds={c[2]}  {label(n)!r}")
    elif cmd == "rail":
        for n in nodes:
            c = center(n.get("bounds"))
            if not c or c[2][2] > 240 or n.get("clickable") != "true":
                continue
            print(f"({c[0]},{c[1]})  bounds={c[2]}  {label(n)!r}")
    elif cmd == "token":
        q = sys.argv[3].lower()
        for n in nodes:
            hay = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower()
            if q in hay:
                c = center(n.get("bounds"))
                if c:
                    print(f"{c[0]} {c[1]}")
                    return
        print("NOT_FOUND")
        sys.exit(1)
    else:
        print(__doc__)


if __name__ == "__main__":
    main()
