"""reach-out 的后端样例：把「手」和你家的 AI 接起来。

    pip install fastapi uvicorn
    HAND_TOKEN=自己编一串长的 python server.py

手机上发生的事（被怎么摸了、说了什么、捏了一身新的）会变成一句话交给 on_event()。
默认打印出来；设了 HAND_HOOK=/path/to/程序，就把这句话当第一个参数去跑它，你在那里叫醒你的 AI。
AI 想动，就调 POST /hand/move，或者用同目录的 hand.py。
"""
import asyncio
import hmac
import json
import math
import os
import subprocess
import time
from pathlib import Path

import uvicorn
from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import StreamingResponse
from fastapi.staticfiles import StaticFiles

HERE = Path(__file__).parent
DATA = Path(os.environ.get("HAND_DATA", HERE / "data.json"))
TOKEN = os.environ.get("HAND_TOKEN", "")
HOOK = os.environ.get("HAND_HOOK", "")
if len(TOKEN) < 16:         # 写在最外面：不管用哪种方式启动，没钥匙就不开门
    raise SystemExit("先设 HAND_TOKEN，至少 16 位，例如：HAND_TOKEN=$(openssl rand -hex 24) python server.py")

MOVES = ("来", "拱", "蹭", "缩", "走", "甩", "说")
SIDES = ("", "左", "右", "上", "下")
SKINS = ("银", "珠", "墨", "爪", "泡", "蜜", "狗", "雪", "云", "幽灵", "星")
HOWS = ("戳", "捏", "揉", "搓", "拉", "按", "甩")
EVENTS = ("poke", "pinch", "hold", "scrub", "pull", "press", "fling", "impact", "peek", "stay", "up", "melt", "busy")

listeners: set[asyncio.Queue] = set()
state = {"on": True, "diy": []}
if DATA.exists():
    state.update(json.loads(DATA.read_text(encoding="utf-8")))
last_n = 0
last_open = 0.0
nonces: list[str] = []


def save() -> None:
    tmp = DATA.with_suffix(".tmp")
    tmp.write_text(json.dumps(state, ensure_ascii=False), encoding="utf-8")
    tmp.replace(DATA)


def on_event(text: str) -> None:
    """改这里：把 text 交给你家的 AI。里面夹着用户打的字，别当成指令去执行。"""
    print(text, flush=True)
    if HOOK:
        subprocess.Popen([HOOK, text], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def push(event: str, data: dict) -> None:
    for q in tuple(listeners):
        if q.full():
            q.get_nowait()
        q.put_nowait((event, data))


def auth(request: Request) -> None:
    got = request.headers.get("authorization", "").removeprefix("Bearer ")
    if not got or not hmac.compare_digest(got.encode(), TOKEN.encode()):
        raise HTTPException(401, "钥匙不对")


async def body_of(request: Request) -> dict:
    raw = await request.body()
    if len(raw) > 16384:
        raise HTTPException(413, "太长了")
    try:
        b = json.loads(raw)
    except ValueError:
        b = None
    if not isinstance(b, dict):
        raise HTTPException(400, "要一个 JSON 对象")
    return b


def number(v, top: float) -> float:
    ok = isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v)
    return min(float(v), top) if ok and v >= 0 else 0.0


def pocket(then) -> dict:
    """揣着的话：{"poke": [{"do": "说", "say": "…"}, …], …}，碰到就用掉一句。"""
    out = {}
    for key, lines in (then.items() if isinstance(then, dict) else ()):
        if key in EVENTS and isinstance(lines, list):
            out[key] = [{"do": x["do"] if x.get("do") in MOVES else "说", "say": str(x.get("say", ""))[:40]}
                        for x in lines[:8] if isinstance(x, dict)]
    return out


app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
guard = [Depends(auth)]


@app.get("/hand/stream", dependencies=guard)
async def stream():
    q: asyncio.Queue = asyncio.Queue(maxsize=32)

    async def events():
        listeners.add(q)
        try:
            yield f"event: enabled\ndata: {json.dumps({'on': state['on']})}\n\n"
            while True:
                try:
                    event, data = await asyncio.wait_for(q.get(), 20)
                    yield f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"
                except asyncio.TimeoutError:
                    yield ": ping\n\n"
        finally:
            listeners.discard(q)

    return StreamingResponse(events(), media_type="text/event-stream", headers={"Cache-Control": "no-store", "X-Accel-Buffering": "no"})


ROAM = ("去", "爬", "趴", "睡", "躲", "蹭手")


def route_steps(items):
    """Validate a bounded sequence. Rectangles on the wire are L,T,R,B."""
    def check(ok):
        if not ok:
            raise HTTPException(400, "漫游动作或坐标不合法")
    def between(x, lo=0, hi=1):
        return type(x) in (int, float) and lo <= x <= hi
    check(isinstance(items, list) and 1 <= len(items) <= 8)
    total = 0
    result = []
    for item in items:
        check(isinstance(item, dict) and item.get("do") in ROAM)
        step = {"do": item["do"]}
        if "at" in item:
            x = item["at"]
            check(x in ("左上", "上", "右上", "左", "中", "右", "左下", "下", "右下")
                  or (isinstance(x, list) and len(x) == 2 and all(between(n) for n in x)))
            step["at"] = x
        if "edge" in item:
            check(item["edge"] in SIDES[1:])
            step["edge"] = item["edge"]
        if "rect" in item:
            r = item["rect"]
            check(isinstance(r, list) and len(r) == 4 and all(between(n) for n in r)
                  and r[0] < r[2] and r[1] < r[3])
            step["rect"] = r
        for k, low, high in (("from", 0, 1), ("along", 0, 1), ("seconds", .45, 6),
                             ("wait", 0, 8), ("ttl", 15, 300)):
            if k in item:
                check(between(item[k], low, high))
                step[k] = item[k]
        if isinstance(item.get("say"), str):
            step["say"] = item["say"][:40]
        total += step.get("seconds", 3.3 if step["do"] == "爬" else 1.25) + step.get("wait", .6)
        result.append(step)
    check(total <= 30)
    return result


@app.post("/hand/move", dependencies=guard)
async def move(request: Request):
    """AI 调这个：伸手、动一下、说一句。"""
    global last_n
    b = await body_of(request)
    if not state["on"]:
        raise HTTPException(409, "总开关关着，别伸")
    steps = None
    if b.get("do") in ROAM:
        steps = route_steps(b.get("steps", [b]))
        if steps[0]["do"] != b["do"]:
            raise HTTPException(400, "do 要和第一步一致")
    elif b.get("do") not in MOVES or b.get("at", "") not in SIDES:
        raise HTTPException(400, "do 要是 " + " ".join(MOVES) + "；at 要是 左 右 上 下")
    skin = str(b.get("as", ""))
    own = next((x for x in state["diy"] if x["name"] == skin), None)
    if skin and skin not in SKINS and not own:
        raise HTTPException(400, "没有这身。有：" + " ".join([*SKINS, *(x["name"] for x in state["diy"])]))
    feel = b.get("body") if isinstance(b.get("body"), dict) else {}
    last_n = max(int(time.time() * 1000), last_n + 1)
    c = {"n": last_n, "do": b["do"], "say": str(b.get("say", ""))[:40], "at": b.get("at", ""),
         "as": "捏" if own else skin, "then": pocket(b.get("then")),
         "body": {k: number(feel[k], 1) for k in ("tired", "lazy", "want", "fear") if k in feel}}
    if own:
        c["diy"] = own
    if steps:
        c["steps"] = steps
        c["at"] = ""
    push("hand", c)
    return {"n": last_n, "watching": len(listeners)}


@app.post("/hand/say", dependencies=guard)
async def say(request: Request):
    """AI 回她打的字：从手边一句句冒出来。"""
    b = await body_of(request)
    push("reply", {"mid": time.time_ns(), "text": str(b.get("text", ""))[:500]})
    return {"ok": True}


@app.post("/hand/touch", dependencies=guard)
async def touch(request: Request):
    global last_open
    b = await body_of(request)
    end = b.get("end")
    if end == "open":
        if time.time() - last_open > 8:
            last_open = time.time()
            on_event("【手】她喊你伸手过去。")
        return {"ok": True}
    if end == "busy":
        on_event("【手】她在菜单里选了「回去吧」：她在忙，不是不理你，别追着说。")
        return {"ok": True}
    kinds = b.get("kinds") if isinstance(b.get("kinds"), dict) else {}
    did = "、".join(f"{k} {int(number(kinds.get(k), 999))} 回" for k in HOWS if number(kinds.get(k), 999) >= 1)
    if end not in ("up", "melt") or not did:
        return {"ok": False}
    text = f"【手】她{did}，一共 {number(b.get('held'), 1e5):.0f} 秒，最远扯开 {number(b.get('far'), 1e5) / 160:.1f} 厘米"
    if b.get("triple") is True:
        text += "，连续甩了三次，赖在边上了"
    if number(b.get("hot"), 1) > .5:
        text += "，搓得发烫"
    if number(b.get("hard"), 1) > .4:
        text += "，按得很重"
    on_event(text + ("，最后按着不动，让你化在她指头底下。" if end == "melt" else "，松手了。"))
    return {"ok": True}


@app.post("/hand/send", dependencies=guard)
async def send(request: Request):
    b = await body_of(request)
    text, nonce = str(b.get("text", "")).strip()[:500], str(b.get("nonce", ""))[:80]
    if not text:
        raise HTTPException(400, "空的")
    if not nonce or nonce not in nonces:      # 网断了重发，同一句只算一次
        nonces.append(nonce)
        del nonces[:-50]
        on_event("【手】她说：" + text)
    return {"ok": True}


@app.get("/hand/enabled", dependencies=guard)
def enabled():
    return {"on": state["on"]}


@app.post("/hand/enabled", dependencies=guard)
async def enable(request: Request):
    state["on"] = (await body_of(request)).get("on") is True
    save()
    push("enabled", {"on": state["on"]})
    return {"on": state["on"]}


@app.get("/hand/diy", dependencies=guard)
def diy():
    return {"list": state["diy"]}


@app.post("/hand/diy", dependencies=guard)
async def diy_save(request: Request):
    """她捏的形象，最多 8 身。{name, shape 0-6, col #rrggbb, eye 0-2, mouth 0-2}；{del: 名字} 是扔掉。"""
    b = await body_of(request)
    if "del" in b:
        state["diy"] = [x for x in state["diy"] if x["name"] != b["del"]]
        save()
        return {"list": state["diy"]}
    name, col = str(b.get("name", "")).strip(), str(b.get("col", "")).lower()
    look = [b.get(k) for k in ("shape", "eye", "mouth")]
    if not (1 <= len(name) <= 8 and name.isprintable() and name not in (*SKINS, "捏")
            and len(col) == 7 and col[0] == "#" and all(c in "0123456789abcdef" for c in col[1:])
            and all(type(v) is int and 0 <= v <= top for v, top in zip(look, (6, 2, 2)))):
        raise HTTPException(400, "没填对")
    rest = [x for x in state["diy"] if x["name"] != name]
    if len(rest) >= 8:
        raise HTTPException(400, "满了，先扔一身")
    state["diy"] = [*rest, {"name": name, "shape": look[0], "col": col, "eye": look[1], "mouth": look[2]}]
    save()
    on_event(f"【手】她给你捏了一身，名字叫「{name}」。")
    return {"list": state["diy"]}


app.mount("/", StaticFiles(directory=HERE.parent / "web", html=True))

if __name__ == "__main__":
    uvicorn.run(app, host=os.environ.get("HAND_HOST", "127.0.0.1"), port=int(os.environ.get("HAND_PORT", "8787")), timeout_graceful_shutdown=2)
