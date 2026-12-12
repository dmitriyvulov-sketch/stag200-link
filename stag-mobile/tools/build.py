"""Build the STAG-200 Link APK without Gradle.

aapt2 + kotlinc + d8 + zipalign + apksigner from the downloaded toolchain
(<work>/.toolchain and <work>/kotlin).

Usage:
    python tools/build.py [--work DIR] [--out DIR]
"""
import argparse
import datetime
import glob
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_WORK = os.path.join(ROOT, "build")

MIN_SDK = "23"
TARGET_SDK = "34"
VERSION_CODE = "3"
VERSION_NAME = "0.4"


def log(msg):
    print(msg, flush=True)


def run(cmd, env, cwd=None):
    log(">> " + " ".join(cmd))
    result = subprocess.run(cmd, cwd=cwd, env=env)
    if result.returncode != 0:
        sys.exit("BUILD FAILED: " + " ".join(cmd))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--work", default=DEFAULT_WORK)
    parser.add_argument("--out", default=os.path.join(ROOT, "dist"))
    args = parser.parse_args()

    work = os.path.abspath(args.work)
    tc = os.path.join(work, ".toolchain")
    jdk = os.path.join(tc, "jdk")
    bt = os.path.join(tc, "sdk", "build-tools", "34.0.0")
    android_jar = os.path.join(tc, "sdk", "platforms", "android-34", "android.jar")
    kotlinc_bin = os.path.join(work, "kotlin", "kotlinc", "bin", "kotlinc.bat")
    kotlin_jar = os.path.join(work, "kotlin", "kotlinc", "lib", "kotlin-stdlib.jar")
    usb_jar = os.path.join(ROOT, "libs", "usb-serial", "classes.jar")

    for path, label in (
        (os.path.join(jdk, "bin", "java.exe"), "JDK"),
        (os.path.join(bt, "aapt2.exe"), "build-tools"),
        (android_jar, "android platform"),
        (kotlinc_bin, "kotlinc"),
        (kotlin_jar, "kotlin-stdlib"),
    ):
        if not os.path.exists(path):
            sys.exit("Missing %s (%s)." % (label, path))

    build = os.path.join(work, "out")
    gen = os.path.join(build, "gen")
    classes = os.path.join(build, "classes")
    dex_dir = os.path.join(build, "dex")
    for d in (build, gen, classes, dex_dir):
        if os.path.exists(d):
            shutil.rmtree(d, ignore_errors=True)
        os.makedirs(d)

    env = dict(os.environ)
    env["JAVA_HOME"] = jdk
    env["PATH"] = os.path.join(jdk, "bin") + os.pathsep + env.get("PATH", "")

    app = os.path.join(ROOT, "app")
    manifest = os.path.join(app, "AndroidManifest.xml")
    res_dir = os.path.join(app, "res")
    src_dir = os.path.join(app, "src")

    # 0. build id (генерируется в res/values/generated.xml при каждой сборке)
    h = hashlib.md5()
    for f in sorted(glob.glob(os.path.join(src_dir, "**", "*.kt"), recursive=True)):
        with open(f, "rb") as fh:
            h.update(fh.read())
    short = h.hexdigest()[:7]
    build_id = "%s #%s" % (datetime.datetime.now().strftime("%Y-%m-%d %H:%M"), short)
    gen_xml = os.path.join(res_dir, "values", "generated.xml")
    os.makedirs(os.path.dirname(gen_xml), exist_ok=True)
    with open(gen_xml, "w", encoding="utf-8") as fh:
        fh.write('<?xml version="1.0" encoding="utf-8"?>\n')
        fh.write("<resources>\n")
        fh.write('    <string name="build_id">%s</string>\n' % build_id)
        fh.write("</resources>\n")
    log("build id: " + build_id)

    # 1. resources
    res_zip = os.path.join(build, "res.zip")
    run([os.path.join(bt, "aapt2.exe"), "compile", "--dir", res_dir, "-o", res_zip], env)

    # 2. link resources + manifest -> base apk with R.java
    base_apk = os.path.join(build, "base.apk")
    run([os.path.join(bt, "aapt2.exe"), "link",
         "-o", base_apk,
         "-I", android_jar,
         "--manifest", manifest,
         "--java", gen,
         "--min-sdk-version", MIN_SDK,
         "--target-sdk-version", TARGET_SDK,
         "--version-code", VERSION_CODE,
         "--version-name", VERSION_NAME,
         res_zip], env)

    # 3. compile kotlin
    sources = glob.glob(os.path.join(src_dir, "**", "*.kt"), recursive=True)
    if not sources:
        sys.exit("No kotlin sources found")
    cp = android_jar + os.pathsep + kotlin_jar
    if os.path.exists(usb_jar):
        cp += os.pathsep + usb_jar
    kotlin_bare = os.path.join(work, "kotlin", "kotlinc", "lib", "*")
    run([os.path.join(jdk, "bin", "java.exe"),
         "-cp", kotlin_bare,
         "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
         "-no-jdk", "-no-stdlib",
         "-jvm-target", "17",
         "-classpath", cp,
         "-d", classes] + sources, env)

    class_files = glob.glob(os.path.join(classes, "**", "*.class"), recursive=True)
    log("compiled classes: %d" % len(class_files))

    # 4. dex (classes + kotlin stdlib + usb-serial)
    d8 = os.path.join(bt, "d8.bat")
    usb_jar = os.path.join(ROOT, "libs", "usb-serial", "classes.jar")
    d8_inputs = class_files + [kotlin_jar]
    if os.path.exists(usb_jar):
        d8_inputs.append(usb_jar)
        log("adding usb-serial classes.jar")
    run(["cmd", "/c", d8, "--release", "--min-api", MIN_SDK,
         "--lib", android_jar, "--output", dex_dir] + d8_inputs, env)

    dex = os.path.join(dex_dir, "classes.dex")
    if not os.path.exists(dex):
        sys.exit("d8 produced no classes.dex")

    # 5. merge dex into the resource apk
    unsigned = os.path.join(build, "unsigned.apk")
    with zipfile.ZipFile(base_apk, "r") as src, zipfile.ZipFile(unsigned, "w") as dst:
        for item in src.infolist():
            info = zipfile.ZipInfo(item.filename, date_time=item.date_time)
            info.compress_type = item.compress_type
            info.external_attr = item.external_attr
            dst.writestr(info, src.read(item.filename))
        info = zipfile.ZipInfo("classes.dex", date_time=(2020, 1, 1, 0, 0, 0))
        info.compress_type = zipfile.ZIP_DEFLATED
        dst.writestr(info, open(dex, "rb").read())

    # 6. align
    aligned = os.path.join(build, "aligned.apk")
    run([os.path.join(bt, "zipalign.exe"), "-f", "-p", "4", unsigned, aligned], env)

    # 7. sign
    signing_dir = os.path.join(ROOT, "signing")
    os.makedirs(signing_dir, exist_ok=True)
    keystore = os.path.join(signing_dir, "stag.keystore")
    if not os.path.exists(keystore):
        run([os.path.join(jdk, "bin", "keytool.exe"),
             "-genkeypair", "-v",
             "-keystore", keystore,
             "-storepass", "android", "-keypass", "android",
             "-alias", "stag", "-keyalg", "RSA", "-keysize", "2048",
             "-validity", "10000",
             "-dname", "CN=STAG-200 Link,O=Home,C=RU"], env)

    out_dir = os.path.abspath(args.out)
    os.makedirs(out_dir, exist_ok=True)
    final = os.path.join(out_dir, "STAG200Link-%s.apk" % VERSION_NAME)
    run([os.path.join(bt, "apksigner.bat"), "sign",
         "--ks", keystore,
         "--ks-pass", "pass:android",
         "--key-pass", "pass:android",
         "--ks-key-alias", "stag",
         "--out", final, aligned], env)

    # 8. verify
    run([os.path.join(bt, "apksigner.bat"), "verify", "--print-certs", final], env)
    log("")
    log("Badging:")
    badging = subprocess.run([os.path.join(bt, "aapt2.exe"), "dump", "badging", final],
                             env=env, capture_output=True, text=True)
    for line in badging.stdout.splitlines()[:12]:
        log("  " + line)

    size = os.path.getsize(final)
    with open(final, "rb") as fh:
        digest = hashlib.sha256(fh.read()).hexdigest()
    log("")
    log("APK : %s" % final)
    log("size: %.2f MB" % (size / 1048576.0))
    log("sha256: %s" % digest)


if __name__ == "__main__":
    main()

