#!/usr/bin/env python3
"""给 AI 用的命令：伸手、动一下、说一句。要先设 HAND_TOKEN（和后端同一串）。

  python hand.py 来 "来捏" 样=云 从=右 戳="哎|再戳咬你" 揉="别停" 松=蹭:"怎么松手了" 化="化你手心里了" 甩="接住啦" 撞="哎呀" 偷看="还在吗" 赖="赖在这里"
  python hand.py 去 上中 然后 爬 框=0.2,0.4,0.6,0.3 上 然后 睡 右上
  python hand.py 回 "听见了"

动作：来 拱 蹭 缩 走 甩 说。揣着的话用 | 隔开，碰一下用掉一句；松=动作:"话" 是松手后先动再说。
"""
import math
import json
import os
import sys
import urllib.error
import urllib.request

EVENTS = {"戳": "poke", "捏": "pinch", "揉": "hold", "搓": "scrub", "拉": "pull", "按": "press", "松": "up", "化": "melt", "甩": "fling", "撞": "impact", "偷看": "peek", "赖": "stay", "敲": "busy", "拨": "busy"}
MOVES = ("来", "拱", "蹭", "缩", "走", "甩", "说")


ROAM = ("去","爬","趴","睡","躲","蹭手")

def route_args(args):
    """比例框为 x,y,width,height；只序列化几何与显式文案。"""
    chunks=[[]]
    for x in args:
        if x=="然后":chunks.append([])
        else:chunks[-1].append(x)
    if len(chunks)>8:raise ValueError("最多八步")
    result=[]
    total=0
    def num(raw,lo,hi):
        n=float(raw)
        if not math.isfinite(n) or not lo<=n<=hi:raise ValueError("数值越界")
        return n
    for a in chunks:
        if not a or a[0] not in ROAM:raise ValueError("然后前后必须是漫游动作")
        op=a[0];step={"do":op}
        for x in a[1:]:
            k,eq,v=x.partition("=")
            if eq and k=="框" and op in ("爬","趴"):
                l,t,w,h=[num(i,0,1) for i in v.replace("，",",").split(",")]
                if not w or not h or l+w>1 or t+h>1:raise ValueError("框必须在屏内")
                step["rect"]=[l,t,l+w,t+h]
            elif eq and k in ("秒","停","留","起点","落点"):
                name,lo,hi={"秒":("seconds",.45,6),"停":("wait",0,8),"留":("ttl",15,300),"起点":("from",0,1),"落点":("along",0,1)}[k]
                step[name]=num(v,lo,hi)
            elif eq and k=="话":step["say"]=v[:40]
            elif not eq and op in ("去","睡"):
                grid={"上中":"上","中左":"左","中右":"右","下中":"下","中央":"中"}
                place=grid.get(x,x)
                if place in ("左上","上","右上","左","中","右","左下","下","右下"):step["at"]=place
                else:
                    x1,y1=[num(z,0,1) for z in x.replace("，",",").split(",")]
                    step["at"]=[x1,y1]
            elif not eq and x in ("左","右","上","下") and op in ("爬","趴","躲"):step["edge"]=x
            else:raise ValueError("无法识别的漫游参数："+x)
        total+=step.get("seconds",3.3 if op=="爬" else 1.25)+step.get("wait",.6)
        result.append(step)
    if total>30:raise ValueError("行程和停留合计不能超过 30 秒")
    return result


def main(a: list[str]) -> None:
    if not a or a[0] not in (*MOVES, *ROAM, "回"):
        raise SystemExit(__doc__)
    if a[0] == "回":
        return post("say", {"text": " ".join(a[1:])})
    c = {"do": a[0], "then": {}}
    steps = [a[0]]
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
        elif a[0] in ROAM:
            steps.append(x)
        else:
            c["say"] = x
    if a[0] in ROAM:
        try:
            c["steps"] = route_args(steps)
        except ValueError as exc:
            raise SystemExit(str(exc))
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
