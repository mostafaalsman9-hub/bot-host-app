"""Install pure-Python packages from PyPI at runtime (no compiler on a phone). Native-only packages can't be installed here."""
import os, sys, io, json, zipfile, time, re, urllib.request, urllib.error
import importlib.metadata as md

_log_path = None


def _log(*a):
    msg = " ".join(str(x) for x in a)
    try:
        with open(_log_path, "a", encoding="utf-8") as f:
            f.write(msg + "\n")
    except Exception:
        pass


def _norm(n):
    return re.sub(r"[-_.]+", "-", n).lower()


def _installed(name):
    try:
        md.distribution(name)
        return True
    except Exception:
        return False


def _get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "BotHost/1.1"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def _marker_ok(req_str):
    try:
        from packaging.requirements import Requirement
        r = Requirement(req_str)
        if r.marker is not None and not r.marker.evaluate({"extra": ""}):
            return None
        return r.name
    except Exception:
        if "extra ==" in req_str:
            return None
        return re.split(r"[ ;<>=!~\[(]", req_str.strip(), 1)[0]


def _install_one(name, libs, seen, depth=0):
    key = _norm(name)
    if key in seen:
        return True
    seen.add(key)
    if _installed(name) or os.path.isdir(os.path.join(libs, name.replace("-", "_"))):
        _log("  ✓ %s موجودة بالفعل" % name)
        return True
    try:
        info = json.loads(_get("https://pypi.org/pypi/%s/json" % name))
    except urllib.error.HTTPError as e:
        _log("  ✖ %s: مش موجودة على PyPI (%s)" % (name, e.code))
        return False
    except Exception as e:
        _log("  ✖ %s: مشكلة اتصال: %s" % (name, e))
        return False
    ver = info["info"]["version"]
    files = info["urls"]
    wheel = None
    for f in files:
        fn = f["filename"]
        if f["packagetype"] == "bdist_wheel" and fn.endswith("-none-any.whl"):
            wheel = f
            break
    if wheel is None:
        kinds = sorted({f["filename"].split("-")[-1][:-4] for f in files if f["packagetype"] == "bdist_wheel"})
        _log("  ✖ %s %s: مفيش نسخة بايثون خالصة (pure Python). المتاح: %s. المكتبات اللي فيها كود C/C++ لازم تتضاف جوه التطبيق في إصدار جديد." % (name, ver, ", ".join(kinds[:4]) or "sdist فقط"))
        return False
    _log("  ↓ %s %s ..." % (name, ver))
    data = _get(wheel["url"])
    os.makedirs(libs, exist_ok=True)
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        for m in z.namelist():
            if m.endswith("/"):
                continue
            tgt = m
            if ".data/" in m:
                part = m.split(".data/", 1)[1]
                if part.startswith("purelib/") or part.startswith("platlib/"):
                    tgt = part.split("/", 1)[1]
                else:
                    continue
            dest = os.path.normpath(os.path.join(libs, tgt))
            if not dest.startswith(os.path.normpath(libs) + os.sep):
                continue
            os.makedirs(os.path.dirname(dest), exist_ok=True)
            with open(dest, "wb") as out:
                out.write(z.read(m))
    ok = True
    for rq in info["info"].get("requires_dist") or []:
        dn = _marker_ok(rq)
        if dn and not _install_one(dn, libs, seen, depth + 1):
            ok = False
    _log("  ✔ %s %s اتثبتت" % (name, ver))
    return ok


def install(names, libs, log_path):
    global _log_path
    _log_path = log_path
    try:
        open(log_path, "w").close()
    except Exception:
        pass
    if libs not in sys.path:
        sys.path.append(libs)
    _log("بدأ التثبيت: " + names)
    allok = True
    for n in re.split(r"[\s,]+", names.strip()):
        if n:
            allok = _install_one(n, libs, set()) and allok
    importlib_invalidate()
    _log("✅ خلص. اعمل إعادة تشغيل للبوت عشان يشوف المكتبة." if allok else "⚠ خلص مع أخطاء (فوق).")
    return allok


def importlib_invalidate():
    import importlib
    importlib.invalidate_caches()


def list_libs(libs, out_path):
    rows = []
    for d in md.distributions():
        try:
            rows.append("%s %s" % (d.metadata["Name"], d.version))
        except Exception:
            pass
    rows = sorted(set(rows), key=lambda s: s.lower())
    extra = []
    if os.path.isdir(libs):
        for e in sorted(os.listdir(libs)):
            if e.endswith(".dist-info"):
                extra.append(e[:-10].replace("-", " ", 1))
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(rows) + "\n--USER--\n" + "\n".join(extra))
