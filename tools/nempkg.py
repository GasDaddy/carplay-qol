#!/usr/bin/env python3
"""Check, zip and stage NEMESIS packages for the Ioniq 5 head unit.

  nempkg.py check DIR              validate NEMESIS.data and lint the shell scripts
  nempkg.py build DIR [-o ZIP]     check, then zip (default: dist/<id>-<version>.zip)
  nempkg.py stick OUT ZIP [ZIP..]  lay out a USB stick: one zip -> type=install,
                                   several -> type=list (Package Store on the stick)

Rules follow the NEMESIS wiki "Packages" page (descriptor 1.0-1.3). The head unit
is Android 4.4 with toolbox only, so scripts are linted for commands it lacks.
Python 3.9, standard library only.
"""
import argparse
import datetime
import os
import re
import shutil
import stat
import sys
import zipfile

KNOWN_VERSIONS = {"1.0", "1.1", "1.2", "1.3"}
ID_RE = re.compile(r"^[A-Za-z0-9_][A-Za-z0-9._-]{0,63}$")
DOTTED_RE = re.compile(r"^\d+(\.\d+)*$")
HOOKS = ("preinstall", "postinstall", "preuninstall", "postuninstall")
# Not on the unit (KitKat toolbox + mksh). grep, cat, cp, mv, rm, ls, mkdir, sleep,
# date, id, kill, chmod, mount, dd, am, pm, logcat, getprop, setprop are there.
MISSING_CMDS = ("awk", "sed", "find", "head", "tail", "cut", "sort", "uniq", "tr",
                "wc", "xargs", "basename", "dirname", "which", "seq", "expr",
                "base64", "busybox", "unzip", "mkfifo", "inotifywait", "printf",
                "readlink -f", "stat", "realpath", "timeout", "md5sum", "sha1sum",
                "curl", "wget", "tee", "touch -d", "bash")
SHELL_PATH = "#!/system/bin/sh"


def parse_ini(text):
    """NEMESIS.data is a simple INI. Values may be wrapped in double quotes."""
    sections, cur = {}, None
    lines = text.splitlines()
    it = iter(enumerate(lines, 1))
    for n, raw in it:
        line = raw.strip()
        # a quoted value may run over several lines (detailed-desc in official packages)
        if "=" in line and not line.startswith(("[", "#", ";")):
            v0 = line.split("=", 1)[1].strip()
            while v0.startswith('"') and (len(v0) < 2 or not v0.endswith('"')):
                nxt = next(it, None)
                if nxt is None:
                    raise ValueError("line %d: quoted value never closed" % n)
                line += "\n" + nxt[1].rstrip()
                v0 += "\n" + nxt[1].rstrip()
        if not line or line[0] in "#;":
            continue
        m = re.match(r"^\[([^\]]+)\]$", line)
        if m:
            cur = m.group(1).strip()
            if cur in sections:
                raise ValueError("line %d: section [%s] appears twice" % (n, cur))
            sections[cur] = {}
            continue
        if "=" not in line or cur is None:
            raise ValueError("line %d: expected key=value inside a [section]: %r" % (n, raw))
        k, v = line.split("=", 1)
        k, v = k.strip(), v.strip()
        if len(v) >= 2 and v[0] == v[-1] == '"':
            v = v[1:-1]
        sections[cur][k] = v
    return sections


class Report:
    def __init__(self):
        self.errors, self.warnings = [], []

    def err(self, msg):
        self.errors.append(msg)

    def warn(self, msg):
        self.warnings.append(msg)

    def show(self, label):
        for e in self.errors:
            print("  ERROR  %s" % e)
        for w in self.warnings:
            print("  warn   %s" % w)
        print("%s: %d error(s), %d warning(s)" % (label, len(self.errors), len(self.warnings)))
        return not self.errors


def bad_rel_path(p):
    return ".." in p.split("/") or p.startswith("/") or p == ""


def lint_script(path, rel, rep):
    with open(path, "rb") as f:
        data = f.read()
    if b"\r\n" in data:
        rep.err("%s: has Windows line endings (CRLF); the unit's sh will choke" % rel)
    text = data.decode("utf-8", "replace")
    lines = text.splitlines()
    if not lines or lines[0].strip() != SHELL_PATH:
        rep.warn("%s: first line should be %s" % (rel, SHELL_PATH))
    for n, line in enumerate(lines, 1):
        code = line.split("#", 1)[0] if not line.lstrip().startswith("#!") else ""
        if not code.strip():
            continue
        # command position: start of line or after | ; & ( $( && || then do else
        for cmd in MISSING_CMDS:
            pat = r"(^|[|;&(`]|\$\(|\b(then|do|else|exec)\s)\s*" + re.escape(cmd) + r"(\s|$|;|\))"
            if re.search(pat, code):
                rep.warn("%s:%d: '%s' is not on the head unit (toolbox only)" % (rel, n, cmd))
        if re.search(r"\bremount\s+rw\b", code):
            rep.warn("%s:%d: writes /system (remount rw): Manager will ask before installing; prefer LivePatch [file.N]" % (rel, n))
        if re.search(r"/data/local/tmp", code):
            rep.warn("%s:%d: /data/local/tmp is cleared on reboot; keep state under /data/nemesis" % (rel, n))


def check(pkg_dir, quiet=False):
    rep = Report()
    desc_path = os.path.join(pkg_dir, "NEMESIS.data")
    if not os.path.isfile(desc_path):
        rep.err("no NEMESIS.data at the package root")
        rep.show(pkg_dir)
        return None, rep
    try:
        with open(desc_path, encoding="utf-8") as f:
            ini = parse_ini(f.read())
    except (ValueError, UnicodeDecodeError) as e:
        rep.err("NEMESIS.data: %s" % e)
        rep.show(pkg_dir)
        return None, rep
    nem = ini.get("nemesis")
    if nem is None:
        rep.err("NEMESIS.data has no [nemesis] section")
        rep.show(pkg_dir)
        return None, rep

    ver = nem.get("version", "1.0")
    if not DOTTED_RE.match(ver):
        rep.err("version=%r is not a dotted number" % ver)
    elif ver not in KNOWN_VERSIONS:
        rep.err("version=%s is newer than NEMESIS 1.17.3 reads (1.0-1.3): it would be refused" % ver)
    if "version" not in nem:
        rep.warn("no version= (means 1.0); use 1.2 unless you need 1.3")

    pid = nem.get("id", "")
    if not pid:
        rep.err("id= is required")
    elif not ID_RE.match(pid) or ".." in pid:
        rep.err("id=%r: max 64 of letters, digits, . _ -, no leading . or -, no '..'" % pid)
    if nem.get("type") is None and nem.get("types") is None:
        rep.warn("no type= (e.g. application,service)")
    pv = nem.get("package-version")
    if pv is None:
        rep.warn("no package-version= (needed for updates)")
    elif not DOTTED_RE.match(pv):
        rep.err("package-version=%r: dotted numbers only" % pv)
    for key, limit, required in (("short-desc", 64, False), ("detailed-desc", 256, False), ("changelog", 64, False)):
        v = nem.get(key)
        if v is not None and len(v) > limit:
            rep.err("%s is %d characters; the limit is %d" % (key, len(v), limit))
    if "short-desc" not in nem:
        rep.warn("no short-desc=")
    for key in ("os", "models"):
        if len(nem.get(key, "")) > 1024:
            rep.err("%s= is over 1024 characters" % key)
    if "favicon" in nem:
        fp = nem["favicon"]
        full = os.path.join(pkg_dir, fp)
        if bad_rel_path(fp):
            rep.err("favicon=%r must be a relative path without '..'" % fp)
        elif not os.path.isfile(full):
            rep.err("favicon %s not found" % fp)
        elif os.path.getsize(full) > 256 * 1024:
            rep.err("favicon %s is over 256 KiB" % fp)
        elif ver in ("1.0", "1.1"):
            rep.warn("favicon needs version=1.2 or later to show")

    scripts = set()
    for h in HOOKS:
        p = nem.get(h)
        if p is None:
            continue
        if ".." in p.split("/"):
            rep.err("%s=%s contains '..'" % (h, p))
        elif not os.path.isfile(os.path.join(pkg_dir, p)):
            rep.err("%s=%s: file not found in the package" % (h, p))
        else:
            scripts.add(p)

    for sec, vals in ini.items():
        m = re.match(r"^(app|service|patch|file|prop|package)\.(\d+)$", sec)
        if sec == "nemesis":
            continue
        if not m:
            rep.warn("unknown section [%s]" % sec)
            continue
        kind = m.group(1)
        if kind == "app":
            k = vals.get("kind", "")
            p = vals.get("path", "")
            if k not in ("sh", "apk"):
                rep.err("[%s] kind=%r: sh or apk" % (sec, k))
            if not p or ".." in p.split("/"):
                rep.err("[%s] path=%r missing or has '..'" % (sec, p))
            elif not os.path.isfile(os.path.join(pkg_dir, p)):
                rep.err("[%s] path=%s: file not found" % (sec, p))
            elif k == "sh":
                scripts.add(p)
            if k == "apk" and not (vals.get("package") or vals.get("component")):
                rep.warn("[%s] apk without package= or component=: uninstall will not remove it" % sec)
            if vals.get("uid", "root") not in ("root", "system"):
                rep.err("[%s] uid=%r: root or system" % (sec, vals.get("uid")))
        elif kind == "service":
            if not vals.get("name"):
                rep.err("[%s] name= is required" % sec)
            k = vals.get("kind", "sh")
            if k not in ("sh", "instance"):
                rep.err("[%s] kind=%r: sh or instance" % (sec, k))
            if vals.get("mode", "restart") not in ("restart", "background", "once"):
                rep.err("[%s] mode=%r: restart, background or once" % (sec, vals.get("mode")))
            if vals.get("uid", "root") not in ("root", "system"):
                rep.err("[%s] uid=%r: root or system" % (sec, vals.get("uid")))
            p = vals.get("path", "")
            if ".." in p.split("/"):
                rep.err("[%s] path contains '..'" % sec)
            elif k == "sh":
                if not p or not os.path.isfile(os.path.join(pkg_dir, p)):
                    rep.err("[%s] path=%r: script not found" % (sec, p))
                else:
                    scripts.add(p)
        elif kind in ("patch", "file", "prop"):
            rep.warn("[%s]: LivePatch section, not checked here (see the LivePatch wiki page)" % sec)

    # lint every shell script in the package, listed or not
    for root, _, files in os.walk(pkg_dir):
        for fn in files:
            rel = os.path.relpath(os.path.join(root, fn), pkg_dir)
            if fn.endswith(".sh") or rel in scripts:
                lint_script(os.path.join(root, fn), rel, rep)

    if not quiet:
        rep.show("%s (%s %s)" % (pkg_dir, pid or "?", pv or "?"))
    return nem, rep


def build(pkg_dir, out=None):
    nem, rep = check(pkg_dir)
    if nem is None or rep.errors:
        sys.exit("not built: fix the errors above")
    here = os.path.dirname(os.path.abspath(__file__))
    if out is None:
        dist = os.path.join(os.path.dirname(here), "dist")
        os.makedirs(dist, exist_ok=True)
        out = os.path.join(dist, "%s-%s.zip" % (nem["id"], nem.get("package-version", "0")))
    files = []
    for root, dirs, fns in os.walk(pkg_dir):
        dirs[:] = sorted(d for d in dirs if not d.startswith("."))
        for fn in sorted(fns):
            if fn.startswith(".") or fn.endswith(("~", ".orig")):
                continue
            full = os.path.join(root, fn)
            files.append((full, os.path.relpath(full, pkg_dir).replace(os.sep, "/")))
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for full, rel in files:
            info = zipfile.ZipInfo(rel, date_time=(2020, 1, 1, 0, 0, 0))
            mode = 0o755 if rel.endswith(".sh") or os.access(full, os.X_OK) else 0o644
            info.external_attr = (stat.S_IFREG | mode) << 16
            info.create_system = 3  # unix, so the modes are honoured
            info.compress_type = zipfile.ZIP_STORED if rel.endswith((".apk", ".zip", ".png", ".jpg")) else zipfile.ZIP_DEFLATED
            with open(full, "rb") as f:
                z.writestr(info, f.read())
    print("built %s (%d files, %d bytes)" % (out, len(files), os.path.getsize(out)))
    return out


def read_desc_from_zip(path):
    with zipfile.ZipFile(path) as z:
        names = [n for n in z.namelist() if n.split("/")[-1].lower() == "nemesis.data"]
        if not names:
            sys.exit("%s: no NEMESIS.data inside" % path)
        names.sort(key=lambda n: n.count("/"))
        return parse_ini(z.read(names[0]).decode("utf-8")).get("nemesis", {})


def stick(out_dir, zips):
    pk = os.path.join(out_dir, "packages")
    os.makedirs(pk, exist_ok=True)
    rows = []
    for zp in zips:
        nem = read_desc_from_zip(zp)
        name = os.path.basename(zp)
        if re.search(r"[;|&\\`$'\"()<> ]", name):
            sys.exit("%s: the file name has characters NEMESIS refuses in path=" % name)
        shutil.copy2(zp, os.path.join(pk, name))
        rows.append((name, nem))
    desc = os.path.join(out_dir, "NEMESIS.data")
    if len(rows) == 1:
        text = "[nemesis]\nversion=1.0\ntype=install\npath=packages/%s\n" % rows[0][0]
    else:
        today = datetime.date.today().isoformat()
        text = "[nemesis]\nversion=1.1\ntype=list\n"
        for i, (name, nem) in enumerate(rows):
            text += "\n[package.%d]\npath=packages/%s\nname=%s\nshort-desc=%s\npublished=%s\n" % (
                i, name, nem.get("name", nem.get("id", name)), nem.get("short-desc", ""), today)
    with open(desc, "w", newline="\n") as f:
        f.write(text)
    print("stick folder ready: %s" % out_dir)
    print("copy its CONTENTS to the root of a FAT32/exFAT USB stick, then plug it into the car")
    print(text)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("check")
    c.add_argument("dirs", nargs="+")
    b = sub.add_parser("build")
    b.add_argument("dir")
    b.add_argument("-o", "--out")
    s = sub.add_parser("stick")
    s.add_argument("out")
    s.add_argument("zips", nargs="+")
    a = ap.parse_args()
    if a.cmd == "check":
        ok = True
        for d in a.dirs:
            nem, rep = check(d)
            ok = ok and nem is not None and not rep.errors
        sys.exit(0 if ok else 1)
    if a.cmd == "build":
        build(a.dir, a.out)
    if a.cmd == "stick":
        stick(a.out, a.zips)


if __name__ == "__main__":
    main()
