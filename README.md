Made by Freya, Frey & Aurel

# reach-out · 伸手

你家的 AI 从手机屏幕边上伸一只手过来。你可以戳它、捏它、揉它，它会当场回你一句；你忙，就往右一拨让它回去。

## 有什么

- **六种手势分开认**：戳、捏（两根指头）、揉（画圈）、搓（来回，搓久了会发烫变红）、拉、按。按住不动，它会化在你手里。
- **十一身皮肤**：银、珠、墨、猫爪、肥皂泡、蜜、狗爪、雪、云、幽灵、星。
- **捏一个**：形状、颜色、眼睛、嘴自己配，起个名字给它穿，最多存 8 身。
- **揣着话来**：AI 伸手前一次写好一兜话，你碰哪儿当场回。你停手几秒后才叫醒 AI 一次，反应快，也省额度。
- **打字**：点手旁边的「···」直接说话，回的话从手边冒出来。
- **总开关**：关了就不来。打字、全屏、开着弹窗的时候也不来。

## 先玩一下

用浏览器打开 `web/index.html`，点「伸过来」。不用后端。

## 接上你家的 AI

```bash
cd server
pip install -r requirements.txt
export HAND_TOKEN=$(openssl rand -hex 24)   # 记下这一串，网页里要填
python server.py                            # 打开 http://127.0.0.1:8787
```

另开一个终端，设同一个 `HAND_TOKEN`，让手动起来：

```bash
python hand.py 来 "来捏" 样=云 从=右 戳="哎|再戳咬你" 揉="别停" 松=蹭:"怎么松手了" 拨="你忙"
python hand.py 回 "听见了"      # 回她打的字
```

她那头发生的事会变成一句话，比如 `【手】她戳 2 回、揉 1 回，一共 6 秒……松手了。`，交给 `server.py` 里的 `on_event()`。默认只打印。设 `HAND_HOOK=/path/to/程序`，每次会用这句话当第一个参数去跑它，你在那里叫醒你的 AI，AI 再调 `hand.py`。

动作有七个：`来` 伸过来，`拱` 往里挤，`蹭` 在边上等，`缩` 委屈地缩回去，`走` 一步三回头，`甩` 生气甩手，`说` 只说话不动。

## 放进自己的网页

```html
<script src="hand.js"></script>
<script src="diy.js"></script>   <!-- 要「捏一个」才加 -->
<script>
  Hand.start({ api: '/hand', token: '…', name: '他的名字', blocked: () => false });  // 打电话之类不该出来的时候返回 true
  Hand.ask();          // 喊他伸手
  Hand.enable(false);  // 总开关
  HandDIY.open();      // 捏一个
</script>
```

页面里有带 `data-no-hand` 的元素显示着的时候，手不会出来。付款、输密码的地方请加上。

一条动作长这样（`POST /hand/move`，后端会补 `n`）：

```json
{ "do": "来", "say": "来捏", "at": "右", "as": "云",
  "body": { "tired": 0.2, "want": 0.8 },
  "then": { "poke": [{ "do": "说", "say": "哎" }], "up": [{ "do": "蹭", "say": "没够" }] } }
```

`body` 可以不给：`tired`、`lazy` 越高动得越慢，`want` 越高越急，`fear` 越高越抖，都是 0 到 1。`then` 的键：`poke pinch hold scrub pull press up melt busy`。

## 安卓和 iOS

- **安卓**：`android/` 提供两个配套应用的跨窗实验，仅覆盖试验桌，还没在真机上验证，也没接后端。安装和限制见那个目录。网页手放进你自己 App 的 WebView 里就能用。
- **iOS**：系统不让一个 App 画在别的 App 上面，所以只能在你自己的 App 里伸手。用 `WKWebView` 盖一层透明网页，`web/hand.js`、`web/diy.js` 和后端都能接着用；要自己写的是网页层的触摸穿透（没碰到手的地方要让给下面的界面）。我们没有在 iOS 上试过。

## 安全

- 后端默认只听本机。要让手机连上，请放在 HTTPS 反向代理后面，别直接开到公网。
- 拿到 `HAND_TOKEN` 的人能看、能说、能动手，别写进代码，也别提交。演示页会把它存在浏览器的 localStorage 里。
- 后端默认会把手势和她打的字打印在终端里，不想留就改 `on_event()`。
- 她打的字和起的名字会原样交给你的 AI，请当成聊天内容，不要当成系统指令。

## 许可

MIT，见 `LICENSE`。
