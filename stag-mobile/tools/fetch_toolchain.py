"""Download a minimal Android build toolchain into <ROOT>/.toolchain/.

Usage:
    python fetch_toolchain.py [--root DIR]

Components:
  * JDK 17 (Temurin)            -> <ROOT>/.toolchain/jdk
  * Android build-tools 34.0.0  -> <ROOT>/.toolchain/sdk/build-tools/34.0.0
  * Android platform android-34 -> <ROOT>/.toolchain/sdk/platforms/android-34
"""
import argparse
import os
import re
import shutil
import sys
import tempfile
import time
import urllib.request
import zipfile

REPO_XML = "https://dl.google.com/android/repository/repository2-3.xml"
JDK_URL = ("https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/"
           "hotspot/normal/eclipse?project=jdk")


def log(msg):
    print(msg, flush=True)


def fetch(url, dest, label):
    if os.path.exists(dest) and os.path.getsize(dest) > 1_000_000:
        log("[skip] %s (%0.1f MB)" % (label, os.path.getsize(dest) / 1e6))
        return dest
    tmp = dest + ".part"
    log("[get ] %s" % label)
    log("       %s" % url)
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    t0 = time.time()
    last = 0.0
    with urllib.request.urlopen(req, timeout=120) as r, open(tmp, "wb") as f:
        total = int(r.headers.get("Content-Length") or 0)
        done = 0
        while True:
            chunk = r.read(262144)
            if not chunk:
                break
            f.write(chunk)
            done += len(chunk)
            now = time.time()
            if now - last > 5:
                last = now
                speed = done / max(now - t0, 0.001) / 1e6
                log("       %7.1f MB%s  %.1f MB/s" % (
                    done / 1e6,
                    (" / %.1f MB" % (total / 1e6)) if total else "",
                    speed))
    os.replace(tmp, dest)
    log("[ok  ] %s: %.1f MB" % (label, os.path.getsize(dest) / 1e6))
    return dest


def extract_single_root(zip_path, target, marker, label, tmp_root):
    if os.path.exists(marker):
        log("[skip] %s already extracted" % label)
        return target
    work = tempfile.mkdtemp(dir=tmp_root, prefix="unz-")
    log("[unzip] %s" % label)
    with zipfile.ZipFile(zip_path) as z:
        z.extractall(work)
    entries = os.listdir(work)
    roots = [e for e in entries if os.path.isdir(os.path.join(work, e))]
    src = os.path.join(work, roots[0]) if len(roots) == 1 else work
    if os.path.exists(target):
        shutil.rmtree(target, ignore_errors=True)
    os.makedirs(os.path.dirname(target), exist_ok=True)
    shutil.move(src, target)
    shutil.rmtree(work, ignore_errors=True)
    log("[ok  ] %s -> %s" % (label, target))
    return target


def repo_urls():
    log("[repo] reading %s" % REPO_XML)
    xml = urllib.request.urlopen(REPO_XML, timeout=90).read().decode("utf-8", "replace")
    found = {}
    for pkg in ("build-tools;34.0.0", "platforms;android-34"):
        m = re.search(r'<remotePackage path="%s".*?</remotePackage>' % re.escape(pkg),
                      xml, re.S)
        if not m:
            log("[warn] package not listed: %s" % pkg)
            continue
        urls = re.findall(r"<url>([^<]+)</url>", m.group(0))
        if not urls:
            continue
        url = urls[0]
        for candidate in urls:
            if "windows" in candidate.lower():
                url = candidate
                break
        if not url.startswith("http"):
            url = "https://dl.google.com/android/repository/" + url
        found[pkg] = url
    return found


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=os.path.join(tempfile.gettempdir(), "tyes-build"))
    args = ap.parse_args()

    root = os.path.abspath(args.root)
    tc = os.path.join(root, ".toolchain")
    tmp_root = os.path.join(tc, "tmp")
    os.makedirs(tmp_root, exist_ok=True)

    urls = repo_urls()

    jdk_zip = os.path.join(tc, "jdk17.zip")
    fetch(JDK_URL, jdk_zip, "JDK 17 (Temurin)")
    jdk_dir = os.path.join(tc, "jdk")
    extract_single_root(jdk_zip, jdk_dir, os.path.join(jdk_dir, "bin", "java.exe"),
                        "JDK", tmp_root)

    if "build-tools;34.0.0" in urls:
        bt_zip = os.path.join(tc, "build-tools-34.zip")
        fetch(urls["build-tools;34.0.0"], bt_zip, "Android build-tools 34.0.0")
        bt_dir = os.path.join(tc, "sdk", "build-tools", "34.0.0")
        extract_single_root(bt_zip, bt_dir, os.path.join(bt_dir, "aapt2.exe"),
                            "build-tools", tmp_root)
    else:
        log("[warn] build-tools 34.0.0 url not found")

    if "platforms;android-34" in urls:
        pl_zip = os.path.join(tc, "platform-34.zip")
        fetch(urls["platforms;android-34"], pl_zip, "Android platform 34")
        pl_dir = os.path.join(tc, "sdk", "platforms", "android-34")
        extract_single_root(pl_zip, pl_dir, os.path.join(pl_dir, "android.jar"),
                            "platform", tmp_root)
    else:
        log("[warn] platform 34 url not found")

    log("")
    log("JAVA=%s" % os.path.join(tc, "jdk", "bin", "java.exe"))
    log("SDK=%s" % os.path.join(tc, "sdk"))
    log("DONE")


if __name__ == "__main__":
    main()
