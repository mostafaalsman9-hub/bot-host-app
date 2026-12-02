"""BotHost Python runner. Runs inside its own Android process (one per running Python bot)."""
import sys, os, time, threading, traceback, json, re, types

STATUS = None
LOGF = None
_lock = threading.Lock()
KNOWN_LIBS = "python-telegram-bot, aiogram 2, pyTelegramBotAPI, discord.py, telethon, pyrogram, requests, httpx, aiohttp, flask, numpy, pandas, scipy, matplotlib, scikit-learn, opencv, Pillow, qrcode, cryptography, lxml, beautifulsoup4 وغيرها (شوف شاشة المكتبات)"


class _Stream:
    def __init__(self):
        self.buf = ""

    def write(self, s):
        if not isinstance(s, str):
            s = str(s)
        with _lock:
            self.buf += s
            while "\n" in self.buf:
                line, self.buf = self.buf.split("\n", 1)
                _emit(line)
        return len(s)

    def flush(self):
        pass

    def isatty(self):
        return False

    encoding = "utf-8"


def _emit(line):
    try:
        with open(LOGF, "a", encoding="utf-8") as f:
            f.write(time.strftime("%H:%M:%S") + "  " + line + "\n")
    except Exception:
        pass


def log(*a):
    _emit(" ".join(str(x) for x in a))


def _status(state, started=0, restarts=0, err=""):
    try:
        tmp = STATUS + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            f.write("%s\t%d\t%d\t%s\n" % (state, started, restarts, err.replace("\n", " ")[:300]))
        os.replace(tmp, STATUS)
    except Exception:
        pass


def _patch_threading_issues():
    """The bot runs in a worker thread (not the main thread): make signal/asyncio helpers harmless."""
    import signal, asyncio
    orig = signal.signal

    def safe_signal(sig, handler):
        try:
            return orig(sig, handler)
        except (ValueError, OSError):
            return None
    signal.signal = safe_signal
    signal.set_wakeup_fd = lambda *a, **k: -1
    try:
        from asyncio import unix_events
        cls = unix_events._UnixSelectorEventLoop
        cls.add_signal_handler = lambda self, sig, callback, *args: None
        cls.remove_signal_handler = lambda self, sig: False
    except Exception:
        pass


def _setup_logging():
    import logging
    h = logging.StreamHandler(sys.stderr)
    h.setFormatter(logging.Formatter("%(levelname)s %(name)s: %(message)s"))
    root = logging.getLogger()
    root.handlers[:] = [h]
    root.setLevel(logging.WARNING)
    logging.getLogger("httpx").setLevel(logging.WARNING)


def _friendly_fatal(code, e):
    if isinstance(e, SyntaxError):
        line = (e.lineno or 0)
        txt = ""
        try:
            txt = code.split("\n")[line - 1].strip()[:80]
        except Exception:
            pass
        return "خطأ في كتابة كود بايثون (سطر %s%s): %s" % (line, (": " + txt) if txt else "", e.msg)
    if isinstance(e, ModuleNotFoundError):
        n = e.name or "?"
        return "المكتبة \"%s\" مش مثبتة جوه التطبيق. المثبت: %s. لو بايثون خالصة ثبّتها من شاشة المكتبات (📦)، ولو فيها كود C قولّي أضيفها في إصدار جديد." % (n, KNOWN_LIBS)
    return None


def _exec_once(code, bot_dir, config):
    import asyncio
    asyncio.set_event_loop(asyncio.new_event_loop())
    token = str(config.get("token") or "")
    if token:
        # only the assignment (BOT_TOKEN = "PUT_YOUR_BOT_TOKEN_HERE"), never comparisons like `if BOT_TOKEN == "PUT_..."`
        code = re.sub(r'(?m)^(\s*\w*(?:TOKEN|token|Token)\w*\s*=\s*)(["\'])(?:PUT_YOUR_BOT_TOKEN_HERE|YOUR_BOT_TOKEN(?:_HERE)?|YOUR_TOKEN(?:_HERE)?|TOKEN_HERE|BOT_TOKEN_HERE)\2',
                      lambda m: m.group(1) + repr(token), code)
    try:
        compiled = compile(code, "main.py", "exec")
    except SyntaxError as e:
        raise _Fatal(_friendly_fatal(code, e))
    g = {"__name__": "__main__", "__file__": os.path.join(bot_dir, "main.py"), "__builtins__": __builtins__}
    try:
        exec(compiled, g)
    except ModuleNotFoundError as e:
        raise _Fatal(_friendly_fatal(code, e))


class _Fatal(Exception):
    pass


def run_forever(bot_dir, config_json):
    global STATUS, LOGF
    STATUS = os.path.join(bot_dir, "status.txt")
    LOGF = os.path.join(bot_dir, "log.txt")
    try:
        if os.path.exists(LOGF) and os.path.getsize(LOGF) > 300000:
            with open(LOGF, "rb") as f:
                f.seek(-150000, 2)
                tail = f.read()
            with open(LOGF, "wb") as f:
                f.write(tail)
    except Exception:
        pass
    sys.stdout = _Stream()
    sys.stderr = sys.stdout
    try:
        config = json.loads(config_json or "{}")
        if not isinstance(config, dict):
            config = {}
    except Exception:
        config = {}
    for k, v in config.items():
        if isinstance(v, (str, int, float)):
            os.environ[str(k).upper()] = str(v)
    os.environ["BOTHOST_CONFIG"] = json.dumps(config)
    mod = types.ModuleType("bothost")
    mod.config = config
    mod.log = log
    sys.modules["bothost"] = mod
    if bot_dir not in sys.path:
        sys.path.insert(0, bot_dir)
    libs = os.path.join(os.path.dirname(os.path.dirname(bot_dir)), "pylibs")
    if libs not in sys.path:
        sys.path.append(libs)   # user-installed pure-Python packages (after the bundled ones)
    _patch_threading_issues()
    _setup_logging()
    try:
        with open(os.path.join(bot_dir, "main.py"), encoding="utf-8") as f:
            code = f.read()
    except Exception as e:
        _status("ERROR", 0, 0, "ما قدرتش أقرأ الملف: %s" % e)
        return
    log("▶ بدأ التشغيل (بايثون %s)" % sys.version.split()[0])
    restarts = 0
    attempts = 0
    while True:
        t0 = time.time()
        _status("RUNNING", int(t0 * 1000), restarts, "")
        try:
            _exec_once(code, bot_dir, config)
            log("■ السكريبت خلص (مفيش حلقة شغالة)")
            _status("FINISHED", int(t0 * 1000), restarts, "")
            return
        except _Fatal as e:
            msg = str(e)
            log("✖ " + msg)
            log("⛔ البوت وقف ومش هيعيد التشغيل لوحده. صلّح الكود واضغط تشغيل.")
            _status("ERROR", int(t0 * 1000), restarts, msg)
            return
        except SystemExit:
            log("■ السكريبت خلص")
            _status("FINISHED", int(t0 * 1000), restarts, "")
            return
        except BaseException as e:
            tb = traceback.format_exc()
            log("✖ خطأ:\n" + tb[-1500:])
            if time.time() - t0 > 60:
                attempts = 0
            attempts += 1
            restarts += 1
            wait = min(60, 3 * attempts)
            log("↻ إعادة تشغيل بعد %d ثانية" % wait)
            _status("WAITING_RESTART", int(t0 * 1000), restarts, str(e)[:200])
            time.sleep(wait)
