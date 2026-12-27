package dev.bintier.android

/**
 * 安卓被控端自带的查看页。
 *
 * 页面只读取同源接口：MJPEG 画面、状态和输入。脚本不依赖外部 CDN，也不携带口令，
 * 认证依赖 HttpOnly 会话 Cookie。
 */
object RemoteSharePage {
    val html: String = """
        <!doctype html>
        <html lang="zh-CN">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
        <title>BinTier Screen Share</title>
        <style>
          :root { color-scheme: dark; font-family: system-ui, -apple-system, "Segoe UI", sans-serif; }
          * { box-sizing: border-box; }
          html, body { width: 100%; height: 100%; margin: 0; overflow: hidden; background: #09090b; color: #f4f4f5; }
          body { display: flex; flex-direction: column; }
          header {
            flex: 0 0 auto; display: flex; align-items: center; gap: 10px;
            padding: 10px 14px; padding-top: max(10px, env(safe-area-inset-top));
            background: #111114; border-bottom: 1px solid #27272a;
          }
          .brand { font-size: 14px; font-weight: 650; letter-spacing: .01em; white-space: nowrap; }
          .pill {
            display: inline-flex; align-items: center; gap: 6px; padding: 4px 9px;
            border-radius: 999px; font-size: 12px; font-weight: 600; white-space: nowrap;
          }
          .pill::before { content: ""; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
          .pill.readonly { color: #93c5fd; background: #172554; }
          .pill.control { color: #86efac; background: #052e16; }
          .pill.offline { color: #fca5a5; background: #450a0a; }
          .spacer { flex: 1 1 auto; }
          .dimensions { color: #a1a1aa; font-size: 12px; white-space: nowrap; }
          main { position: relative; flex: 1 1 auto; min-height: 0; background: #000; overflow: hidden; }
          #screen {
            display: block; width: 100%; height: 100%; object-fit: contain;
            user-select: none; -webkit-user-select: none; pointer-events: none;
            -webkit-user-drag: none; touch-action: none;
          }
          body[data-control="on"] #screen { pointer-events: auto; cursor: default; touch-action: none; }
          #loading {
            position: absolute; inset: 0; display: flex; align-items: center; justify-content: center;
            padding: 24px; text-align: center; color: #d4d4d8; font-size: 14px;
            background: rgba(9, 9, 11, .78); pointer-events: none;
          }
          footer {
            flex: 0 0 auto; padding: 9px 14px; padding-bottom: max(9px, env(safe-area-inset-bottom));
            background: #111114; border-top: 1px solid #27272a;
          }
          #hint { color: #a1a1aa; font-size: 12px; line-height: 1.45; text-align: center; }
          #controls { margin-top: 8px; display: flex; justify-content: center; gap: 8px; flex-wrap: wrap; }
          #controls[hidden] { display: none; }
          #textRow { margin-top: 8px; display: flex; align-items: stretch; gap: 8px; }
          #textRow[hidden] { display: none; }
          #textInput {
            flex: 1 1 auto; min-width: 0; max-height: 88px; resize: none; overflow-y: auto;
            border: 1px solid #3f3f46; border-radius: 12px; padding: 8px 10px;
            background: #18181b; color: #f4f4f5; font: inherit; font-size: 13px; line-height: 1.4;
          }
          #textInput::placeholder { color: #71717a; }
          #inputStatus {
            margin-top: 6px; min-height: 16px; color: #a1a1aa; font-size: 12px;
            line-height: 1.4; text-align: center;
          }
          #inputStatus:empty { display: none; }
          button {
            appearance: none; border: 1px solid #3f3f46; color: #f4f4f5; background: #18181b;
            border-radius: 999px; padding: 8px 14px; font: inherit; font-size: 12px; font-weight: 600;
            cursor: pointer; touch-action: manipulation;
          }
          button:active { background: #27272a; }
        </style>
        </head>
        <body data-control="off">
        <header>
          <span class="brand">BinTier</span>
          <span id="status" class="pill offline" aria-live="polite">Connecting</span>
          <span class="spacer"></span>
          <span id="dimensions" class="dimensions"></span>
        </header>
        <main id="stage">
          <img id="screen" alt="">
          <div id="loading">Connecting to phone screen...</div>
        </main>
        <footer>
          <div id="hint"></div>
          <div id="controls" hidden>
            <button type="button" data-key="back"></button>
            <button type="button" data-key="home"></button>
            <button type="button" data-key="recents"></button>
            <button type="button" id="sendEnter"></button>
            <button type="button" id="clearField"></button>
          </div>
          <div id="textRow" hidden>
            <textarea id="textInput" rows="1" autocomplete="off" autocapitalize="off" spellcheck="false"></textarea>
            <button type="button" id="sendText"></button>
          </div>
          <div id="inputStatus" aria-live="polite"></div>
        </footer>
        <script>
          (function () {
            var zh = (navigator.language || "").toLowerCase().indexOf("zh") === 0;
            var text = zh ? {
              readOnly: "只读共享",
              controlOn: "可远程控制",
              offline: "连接中断",
              connecting: "正在连接手机屏幕…",
              hintReadOnly: "当前为只读模式。需要控制时，请在手机共享页手动开启。",
              hintControl: "点击或拖动画面进行远程控制；先在手机画面上点中输入框，再在下方输入文字并点击「写入」。",
              back: "返回",
              home: "主页",
              recents: "最近任务",
              sendText: "写入",
              sendEnter: "回车",
              clearField: "清空",
              textPlaceholder: "先在手机画面上点中输入框，再在这里输入文字",
              emptyInput: "请先输入要写入的文字",
              sent: "已写入手机输入框",
              cleared: "已清空手机输入框",
              enterSent: "已发送回车",
              noField: "无法写入：请先在手机画面上点中可编辑的输入框，并确认无障碍服务可用。",
              enterFailed: "回车发送失败：请确认已点中输入框；Android 11 以下请直接点击手机键盘上的按键。",
              controlOff: "远程控制已关闭",
              tooLong: "文字过长，无法写入",
              sessionEnded: "会话已结束，请重新打开访问链接",
              sendFailed: "发送失败，请检查连接"
            } : {
              readOnly: "View only",
              controlOn: "Remote control on",
              offline: "Connection lost",
              connecting: "Connecting to phone screen…",
              hintReadOnly: "View-only mode. To control the phone, enable it manually on the phone's sharing screen.",
              hintControl: "Tap or drag the screen to control it. Tap a text field on the phone first, then type below and press Write.",
              back: "Back",
              home: "Home",
              recents: "Recents",
              sendText: "Write",
              sendEnter: "Enter",
              clearField: "Clear",
              textPlaceholder: "Tap a text field on the phone first, then type here",
              emptyInput: "Enter the text to write first",
              sent: "Text written to the phone field",
              cleared: "Phone field cleared",
              enterSent: "Enter sent",
              noField: "Could not write: tap an editable field on the phone first and make sure accessibility is available.",
              enterFailed: "Enter failed: tap a text field first; on Android 10 and earlier, use the phone keyboard directly.",
              controlOff: "Remote control is off",
              tooLong: "Text is too long to write",
              sessionEnded: "Session ended. Reopen the access link.",
              sendFailed: "Send failed. Check the connection."
            };

            var stage = document.getElementById("stage");
            var screenImg = document.getElementById("screen");
            var loading = document.getElementById("loading");
            var statusEl = document.getElementById("status");
            var dimensionsEl = document.getElementById("dimensions");
            var hintEl = document.getElementById("hint");
            var controlsEl = document.getElementById("controls");
            var textRow = document.getElementById("textRow");
            var textInput = document.getElementById("textInput");
            var sendTextBtn = document.getElementById("sendText");
            var sendEnterBtn = document.getElementById("sendEnter");
            var clearFieldBtn = document.getElementById("clearField");
            var inputStatusEl = document.getElementById("inputStatus");
            var keyButtons = document.querySelectorAll("button[data-key]");
            var controlEnabled = false;
            var online = false;
            var videoWidth = 0;
            var videoHeight = 0;
            var polling = false;
            var retryTimer = null;
            var hideLoadingTimer = null;
            var activePointer = null;
            var startPoint = null;
            var lastPoint = null;
            var startedAt = 0;
            var statusTimer = null;

            document.documentElement.lang = zh ? "zh-CN" : "en";
            loading.textContent = text.connecting;
            keyButtons[0].textContent = text.back;
            keyButtons[1].textContent = text.home;
            keyButtons[2].textContent = text.recents;
            textInput.placeholder = text.textPlaceholder;
            textInput.setAttribute("aria-label", text.textPlaceholder);
            sendTextBtn.textContent = text.sendText;
            sendEnterBtn.textContent = text.sendEnter;
            clearFieldBtn.textContent = text.clearField;

            function clamp(value) {
              return Math.max(0, Math.min(1, value));
            }

            function showInputStatus(message) {
              inputStatusEl.textContent = message;
              if (statusTimer) clearTimeout(statusTimer);
              statusTimer = setTimeout(function () {
                statusTimer = null;
                inputStatusEl.textContent = "";
              }, 3200);
            }

            function applyStatus() {
              document.body.dataset.control = controlEnabled ? "on" : "off";
              statusEl.textContent = online ? (controlEnabled ? text.controlOn : text.readOnly) : text.offline;
              statusEl.className = "pill " + (!online ? "offline" : controlEnabled ? "control" : "readonly");
              hintEl.textContent = controlEnabled ? text.hintControl : text.hintReadOnly;
              controlsEl.hidden = !controlEnabled;
              textRow.hidden = !controlEnabled;
              dimensionsEl.textContent = online && videoWidth > 0 ? videoWidth + " × " + videoHeight : "";
              if (!controlEnabled) {
                resetPointer();
                textInput.value = "";
                if (statusTimer) {
                  clearTimeout(statusTimer);
                  statusTimer = null;
                }
                inputStatusEl.textContent = "";
              }
            }

            function connectStream() {
              if (retryTimer) {
                clearTimeout(retryTimer);
                retryTimer = null;
              }
              screenImg.src = "/stream?ts=" + Date.now();
            }

            screenImg.addEventListener("error", function () {
              loading.style.display = "flex";
              loading.textContent = text.offline + " · " + text.connecting;
              if (retryTimer) clearTimeout(retryTimer);
              retryTimer = setTimeout(connectStream, 1500);
            });

            function pollStatus() {
              if (polling) return;
              polling = true;
              function finishPoll() {
                polling = false;
              }
              fetch("/api/status", { cache: "no-store" })
                .then(function (response) {
                  if (!response.ok) throw new Error("status");
                  return response.json();
                })
                .then(function (state) {
                  var wasControl = controlEnabled;
                  controlEnabled = !!state.controlEnabled;
                  online = true;
                  if (state.width > 0) videoWidth = state.width;
                  if (state.height > 0) videoHeight = state.height;
                  applyStatus();
                  if (hideLoadingTimer) clearTimeout(hideLoadingTimer);
                  hideLoadingTimer = setTimeout(function () {
                    loading.style.display = "none";
                  }, 450);
                  if (controlEnabled && !wasControl) resetPointer();
                  finishPoll();
                })
                .catch(function () {
                  controlEnabled = false;
                  online = false;
                  applyStatus();
                  loading.style.display = "flex";
                  loading.textContent = text.offline + " · " + text.connecting;
                  finishPoll();
                });
            }

            function mapPoint(clientX, clientY) {
              if (videoWidth <= 0 || videoHeight <= 0) return null;
              var rect = stage.getBoundingClientRect();
              var scale = Math.min(rect.width / videoWidth, rect.height / videoHeight);
              var drawWidth = videoWidth * scale;
              var drawHeight = videoHeight * scale;
              var left = rect.left + (rect.width - drawWidth) / 2;
              var top = rect.top + (rect.height - drawHeight) / 2;
              if (clientX < left || clientX > left + drawWidth || clientY < top || clientY > top + drawHeight) {
                return null;
              }
              return {
                x: clamp((clientX - left) / drawWidth),
                y: clamp((clientY - top) / drawHeight)
              };
            }

            function inputErrorMessage(status, kind) {
              if (status === 403) return text.controlOff;
              if (status === 401) return text.sessionEnded;
              if (status === 400) return text.tooLong;
              if (status === 409) return kind === "enter" ? text.enterFailed : text.noField;
              return text.sendFailed;
            }

            function sendInput(action, kind) {
              if (!controlEnabled) return Promise.resolve(false);
              return fetch("/api/input", {
                method: "POST",
                cache: "no-store",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(action)
              }).then(function (response) {
                if (response.ok) return true;
                if (kind && kind !== "gesture") {
                  showInputStatus(inputErrorMessage(response.status, kind));
                }
                if (response.status === 401 || response.status === 403) pollStatus();
                return false;
              }).catch(function () {
                if (kind && kind !== "gesture") showInputStatus(text.sendFailed);
                pollStatus();
                return false;
              });
            }

            function resetPointer() {
              activePointer = null;
              startPoint = null;
              lastPoint = null;
            }

            function finishPointer(event, cancelled) {
              if (activePointer === null || event.pointerId !== activePointer) return;
              var endPoint = lastPoint;
              if (!cancelled) {
                endPoint = mapPoint(event.clientX, event.clientY) || lastPoint;
              }
              var start = startPoint;
              var elapsed = Math.max(20, Math.min(2000, performance.now() - startedAt));
              resetPointer();
              if (cancelled || !start || !endPoint || !controlEnabled) return;
              var dx = (endPoint.x - start.x) * (videoWidth || 1000);
              var dy = (endPoint.y - start.y) * (videoHeight || 1000);
              var distance = Math.sqrt(dx * dx + dy * dy);
              if (distance < 8 && elapsed < 550) {
                sendInput({ type: "tap", x: start.x, y: start.y });
              } else {
                sendInput({
                  type: "swipe",
                  x1: start.x,
                  y1: start.y,
                  x2: endPoint.x,
                  y2: endPoint.y,
                  durationMs: Math.max(distance < 8 ? 650 : 60, Math.round(elapsed))
                });
              }
            }

            stage.addEventListener("pointerdown", function (event) {
              if (!controlEnabled || activePointer !== null) return;
              var point = mapPoint(event.clientX, event.clientY);
              if (!point) return;
              activePointer = event.pointerId;
              startPoint = point;
              lastPoint = point;
              startedAt = performance.now();
              try { stage.setPointerCapture(event.pointerId); } catch (_) {}
              event.preventDefault();
            });

            stage.addEventListener("pointermove", function (event) {
              if (event.pointerId !== activePointer) return;
              var point = mapPoint(event.clientX, event.clientY);
              if (point) lastPoint = point;
              event.preventDefault();
            });

            stage.addEventListener("pointerup", function (event) {
              finishPointer(event, false);
              event.preventDefault();
            });

            stage.addEventListener("pointercancel", function (event) {
              finishPointer(event, true);
            });

            for (var i = 0; i < keyButtons.length; i += 1) {
              keyButtons[i].addEventListener("click", function (event) {
                sendInput({ type: "key", action: event.currentTarget.getAttribute("data-key") });
              });
            }

            sendTextBtn.addEventListener("click", function () {
              if (!controlEnabled) return;
              var value = textInput.value;
              if (value.length === 0) {
                showInputStatus(text.emptyInput);
                return;
              }
              sendInput({ type: "text", value: value }, "text").then(function (ok) {
                if (!ok) return;
                textInput.value = "";
                textInput.style.height = "";
                showInputStatus(text.sent);
              });
            });

            clearFieldBtn.addEventListener("click", function () {
              if (!controlEnabled) return;
              sendInput({ type: "text", value: "" }, "clear").then(function (ok) {
                if (!ok) return;
                textInput.value = "";
                textInput.style.height = "";
                showInputStatus(text.cleared);
              });
            });

            sendEnterBtn.addEventListener("click", function () {
              if (!controlEnabled) return;
              sendInput({ type: "key", action: "enter" }, "enter").then(function (ok) {
                if (ok) showInputStatus(text.enterSent);
              });
            });

            textInput.addEventListener("input", function () {
              textInput.style.height = "auto";
              textInput.style.height = Math.min(88, textInput.scrollHeight) + "px";
            });

            document.addEventListener("contextmenu", function (event) {
              var tag = event.target && event.target.tagName;
              if (tag === "TEXTAREA" || tag === "INPUT") return;
              event.preventDefault();
            });
            document.addEventListener("visibilitychange", function () {
              if (!document.hidden) {
                pollStatus();
                connectStream();
              }
            });

            applyStatus();
            connectStream();
            pollStatus();
            setInterval(pollStatus, 1500);
          })();
        </script>
        </body>
        </html>
    """.trimIndent()
}
