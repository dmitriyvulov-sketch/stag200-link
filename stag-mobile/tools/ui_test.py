"""Автотест интерфейса на эмуляторе: тапы по элементам и проверка результата."""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ADB = r"C:\Users\dmitr\AppData\Local\Temp\android-sdk\platform-tools\adb.exe"
PKG = "com.stag200.link"
DUMP_LOCAL = r"C:\Users\dmitr\Documents\deepseek-harness\default-workspace\stag-mobile\build\ui_auto.xml"


def sh(*args):
    return subprocess.run([ADB, *args], capture_output=True, text=True, encoding="utf-8", errors="replace")


def dump():
    sh("shell", "uiautomator", "dump", "/sdcard/ui_auto.xml")
    sh("pull", "/sdcard/ui_auto.xml", DUMP_LOCAL)
    nodes = []
    try:
        tree = ET.parse(DUMP_LOCAL)
        for n in tree.iter("node"):
            nodes.append((n.get("text") or "", n.get("bounds") or "", n.get("class") or ""))
    except Exception as e:
        print("dump parse error:", e)
    return nodes


def find(text):
    for t, b, c in dump():
        if t == text:
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
            if m:
                return (int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2
    return None


def tap(x, y):
    sh("shell", "input", "tap", str(x), str(y))


def texts():
    return {t for t, _, _ in dump() if t}


def main():
    sh("shell", "am", "force-stop", PKG)
    sh("shell", "am", "start", "-n", PKG + "/.MainActivity")
    import time
    time.sleep(4)

    ok = True

    def check(name, cond):
        nonlocal ok
        print(("OK  " if cond else "FAIL") + "  " + name)
        ok = ok and cond

    t = texts()
    check("главный экран: Подключить", "Подключить" in t)
    check("главный экран: Газ", "Газ" in t)

    p = find("Газ")
    if p:
        tap(*p)
        time.sleep(1)
        t = texts()
        check("тап Газ -> Бензин", "Бензин" in t)
        p = find("Бензин")
        if p:
            tap(*p)
            time.sleep(1)
            check("тап Бензин -> Газ", "Газ" in texts())

    p = find("Ещё")
    if p:
        tap(*p)
        time.sleep(1)
        t = texts()
        check("Ещё: отладка раскрылась", "Скан" in t and "Копия" in t)
        p = find("Ещё")
        if p:
            tap(*p)
            time.sleep(1)
            check("Ещё: отладка скрылась", "Скан" not in texts())

    p = find("⚙")
    if p:
        tap(*p)
        time.sleep(1)
        t = texts()
        check("⚙: меню настроек", any("Способ подключения" in x for x in t))
        check("⚙: пункт справки", any("Ошибки" in x for x in t))
        p = find("Ошибки и как их устранить")
        if p:
            tap(*p)
            time.sleep(1)
            t = texts()
            check("справка открылась", any("Связь с адаптером" in x for x in t))
            p = find("ПОНЯТНО") or find("Понятно")
            if p:
                tap(*p)
                time.sleep(1)
        p = find("⚙")
        if p:
            tap(*p)
            time.sleep(1)
            p = find("О программе")
            if p:
                tap(*p)
                time.sleep(1)
                t = texts()
                check("О программе: автор", any("Андямов" in x for x in t))
                check("О программе: почта", any("dmitry" in x.lower() or "topaz" in x.lower() for x in t))

    log = sh("logcat", "-d", "-t", "200").stdout
    check("нет FATAL в логах", "FATAL" not in log and "E AndroidRuntime" not in log)

    print("RESULT:", "все проверки пройдены" if ok else "есть ошибки")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
