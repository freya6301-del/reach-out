#!/usr/bin/env python3
"""给 AI 用的命令：伸手、动一下、说一句。要先设 HAND_TOKEN（和后端同一串）。

  python hand.py 来 "来捏" 样=云 从=右 戳="哎|再戳咬你" 揉="别停" 松=蹭:"怎么松手了" 化="化你手心里了" 甩="接住啦" 撞="哎呀" 偷看="还在吗" 赖="赖在这里"
  python hand.py 回 "听见了"

动作：来 拱 蹭 缩 走 甩 说。揣着的话用 | 隔开，碰一下用掉一句；松=动作:"话" 是松手后先动再说。
"""
import json
import os
import sys
import urllib.error
import urllib.request

EVENTS = {"戳": "poke", "捏": "pinch", "揉": "hold", "搓": "scrub", "拉": "pull", "按": "press", "松": "up", "化": "melt", "甩": "fling", "撞": "impact", "偷看": "peek", "赖": "stay", "敲": "busy", "拨": "busy"}
MOVES = ("来", "拱", "蹭", "缩", "走", "甩", "说")


def main(a: list[str]) -> None:
    if not a or a[0] not in (*MOVES, "回"):
        raise SystemExit(__doc__)
    if a[0] == "回":
        return post("say", {"text": " ".join(a[1:])})
    c = {"do": a[0], "then": {}}
    for x in a[1:]:
        k, eq, v = x.partition("=")
        if eq and k == "样":
            c["as"] = v
        elif eq and k == "从":
            c["at"] = v
        elif eq and k in EVENTS:
            lines = []
            for one in v.split("|"):
                d, colon, t = one.partition(":")
                lines.append({"do": d, "say": t} if colon and d in MOVES else {"do": "说", "say": one})
            c["then"][EVENTS[k]] = lines
        else:
            c["say"] = x
    post("move", c)


def post(path: str, data: dict) -> None:
    url = os.environ.get("HAND_URL", "http://127.0.0.1:8787") + "/hand/" + path
    req = urllib.request.Request(url, json.dumps(data).encode(), {
        "Authorization": "Bearer " + os.environ.get("HAND_TOKEN", ""), "Content-Type": "application/json"})
    try:
        r = json.load(urllib.request.urlopen(req, timeout=10))
    except urllib.error.HTTPError as e:
        raise SystemExit(json.loads(e.read()).get("detail", e.reason))
    except urllib.error.URLError as e:
        raise SystemExit(f"连不上后端：{e.reason}")
    print("她没开着页面，看不见" if r.get("watching") == 0 else "好了")


if __name__ == "__main__":
    main(sys.argv[1:])
