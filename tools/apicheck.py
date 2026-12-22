#!/usr/bin/env python3
"""Check that a built dex only calls Android framework methods that exist on Android 4.4.

  python3 apicheck.py classes.dex android-19.jar
(run by build.sh inside the ioniq5-build container; uses baksmali to list the dex's references)

Looks at every android.*, dalvik.* and com.android.* method and field the dex uses and checks the
KitKat framework jar (Robolectric android-all 4.4) for it, including superclasses and interfaces.
java.* is not checked here (that jar has no java.* classes); keep to Java 7 library calls.
"""
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

BAKSMALI = "/usr/share/java/baksmali.jar:/usr/share/java/dexlib2.jar:/usr/share/java/smali-util.jar:/usr/share/java/guava.jar"
CHECKED = ("Landroid/", "Ldalvik/", "Lcom/android/", "Ljava/", "Ljavax/")
# java.* / javax.* are checked against the JDK's Java 7 signatures (ct.sym), which KitKat's libcore
# roughly matches; these Java 7 packages do NOT exist on Android 4.4:
NOT_ON_KITKAT = ("java/nio/file/", "java/lang/invoke/", "java/awt/", "javax/swing/", "java/applet/",
                 "java/util/concurrent/ForkJoin", "java/lang/management/", "javax/management/",
                 "java/rmi/", "javax/script/", "javax/tools/", "javax/lang/model/", "javax/annotation/processing/")


def parse_class(data):
    """Minimal class-file reader: returns (this, super, interfaces, {name+desc}, {field names})."""
    pos = 10
    count = struct.unpack(">H", data[8:10])[0]
    cp = [None] * count
    i = 1
    while i < count:
        tag = data[pos]
        if tag == 1:
            ln = struct.unpack(">H", data[pos + 1:pos + 3])[0]
            cp[i] = ("utf8", data[pos + 3:pos + 3 + ln].decode("utf-8", "replace"))
            pos += 3 + ln
        elif tag in (3, 4):
            pos += 5
        elif tag in (5, 6):
            pos += 9
            i += 1
        elif tag == 7:
            cp[i] = ("class", struct.unpack(">H", data[pos + 1:pos + 3])[0])
            pos += 3
        elif tag in (8, 16, 19, 20):
            pos += 3
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 5
        elif tag == 15:
            pos += 4
        else:
            raise ValueError("constant pool tag %d" % tag)
        i += 1

    def utf(idx):
        return cp[idx][1]

    def cls(idx):
        return utf(cp[idx][1]) if idx else None

    access, this, sup = struct.unpack(">HHH", data[pos:pos + 6])
    pos += 6
    n_if = struct.unpack(">H", data[pos:pos + 2])[0]
    pos += 2
    ifs = [cls(struct.unpack(">H", data[pos + 2 * k:pos + 2 * k + 2])[0]) for k in range(n_if)]
    pos += 2 * n_if

    def members(pos):
        n = struct.unpack(">H", data[pos:pos + 2])[0]
        pos += 2
        out = set()
        for _ in range(n):
            _, name, desc, attrs = struct.unpack(">HHHH", data[pos:pos + 8])
            pos += 8
            out.add((utf(name), utf(desc)))
            for _ in range(attrs):
                ln = struct.unpack(">I", data[pos + 2:pos + 6])[0]
                pos += 6 + ln
        return out, pos

    fields, pos = members(pos)
    methods, pos = members(pos)
    return cls(this), cls(sup), ifs, {n + d for n, d in methods}, {n for n, _ in fields}


def main(dex, jar):
    index = {}
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.endswith(".class") and n.startswith(("android/", "dalvik/", "com/android/")):
                this, sup, ifs, methods, fields = parse_class(z.read(n))
                index[this] = (sup, ifs, methods, fields)

    jdk = os.path.dirname(os.path.dirname(os.path.realpath(shutil.which("javac"))))
    with zipfile.ZipFile(os.path.join(jdk, "lib", "ct.sym")) as z:
        for n in z.namelist():
            top, _, rest = n.partition("/")
            if "7" not in top or not n.endswith(".sig"):
                continue
            cname = rest.partition("/")[2][:-4]
            if not cname.startswith(("java/", "javax/")) or cname.startswith(NOT_ON_KITKAT):
                continue
            this, sup, ifs, methods, fields = parse_class(z.read(n))
            index[this] = (sup, ifs, methods, fields)

    smali = subprocess.run(["java", "-cp", BAKSMALI, "org.jf.baksmali.Main", "d", dex, "-o", "/tmp/apicheck-smali"],
                           capture_output=True, text=True)
    if smali.returncode:
        sys.exit("baksmali failed: " + smali.stderr)
    refs = set()
    own = set()
    for root, _, files in os.walk("/tmp/apicheck-smali"):
        for f in files:
            text = open(os.path.join(root, f)).read()
            m = re.search(r"^\.class .*?(L[^;]+;)", text, re.M)
            if m:
                own.add(m.group(1))
            for r in re.findall(r"(L[\w/$]+;)->([\w<>$]+)(\([^)]*\)[^\s,]+|:[^\s,]+)", text):
                refs.add(r)
    shutil.rmtree("/tmp/apicheck-smali", ignore_errors=True)

    def has(cls, name, sig, seen=None):
        c = cls[1:-1]
        seen = seen or set()
        if c in seen or c not in index:
            return c not in index and not c.startswith(("android/", "dalvik/", "com/android/", "java/", "javax/"))
        seen.add(c)
        sup, ifs, methods, fields = index[c]
        if sig.startswith(":"):
            if name in fields:
                return True
        elif name + sig in methods:
            return True
        for parent in ([sup] if sup else []) + ifs:
            if parent and has("L" + parent + ";", name, sig, seen):
                return True
        return False

    missing = []
    for cls, name, sig in sorted(refs):
        if not cls.startswith(CHECKED) or cls in own:
            continue
        c = cls[1:-1]
        if c not in index:
            missing.append("class %s (used for %s)" % (c, name))
        elif not has(cls, name, sig):
            missing.append("%s->%s%s" % (c, name, sig))
    checked = len([r for r in refs if r[0].startswith(CHECKED) and r[0] not in own])
    if missing:
        print("API CHECK: %d framework references missing on Android 4.4:" % len(missing))
        for m in sorted(set(missing)):
            print("  " + m)
        sys.exit(1)
    print("API check: all %d Android framework and java.* references exist on Android 4.4" % checked)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
