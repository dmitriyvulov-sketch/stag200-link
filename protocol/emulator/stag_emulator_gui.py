"""Эмулятор ЭБУ STAG-200 с графическим интерфейсом.

Запуск:
    python tools/stag_emulator_gui.py                 # Bluetooth COM3
    python tools/stag_emulator_gui.py --tcp 20002     # TCP (для телефона через adb reverse)

В окне: режимы езды, ползунки параметров, живой кадр монитора.
"""
import math
import os
import sys
import threading
import time
import tkinter as tk
from tkinter import ttk

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import stag_emulator as emu  # noqa: E402

# ─────────────────────────── общее состояние ───────────────────────────
STATE = {
    "mode": "auto",        # auto | idle | accel | load | manual
    "gas": 1.12,           # бар
    "map": 0.35,           # бар
    "rpm": 850,
    "tgas": 44,
    "tred": 66,
    "fuel": False,         # False = бензин, True = газ
}
LOCK = threading.Lock()
LOG = []
LOGFILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "emu_log.txt")


def flog(msg: str):
    try:
        with open(LOGFILE, "a", encoding="utf-8") as fh:
            fh.write(time.strftime("%H:%M:%S ") + msg + "\n")
    except Exception:
        pass


def log(msg: str):
    LOG.append(time.strftime("%H:%M:%S ") + msg)
    del LOG[:-8]


class GuiStag(emu.Stag):
    """Состояние, управляемое из окна."""

    def monitor(self) -> bytes:
        with LOCK:
            mode = STATE["mode"]
            gas = STATE["gas"]
            mp = STATE["map"]
            rpm = STATE["rpm"]
            tg = STATE["tgas"]
            tr = STATE["tred"]
            on_gas = STATE["fuel"]

        t = time.time() - self.t0
        if mode == "auto":
            rpm = int(820 + 500 * (1 + math.sin(t / 6.0)))
            mp = 0.30 + 0.55 * (0.5 + 0.5 * math.sin(t / 9.0))
        elif mode == "accel":
            k = 0.5 + 0.5 * math.sin(t / 3.0)
            rpm = int(1400 + 1600 * k)
            mp = 0.35 + 0.45 * k
        elif mode == "idle":
            rpm, mp = 820, 0.05
        elif mode == "load":
            rpm, mp = 3400, 0.98

        pet = 560 + int(min(max((mp - 0.05) / 0.95, 0), 1) * 300)
        gasms = int(pet * 1.04) if on_gas else 0

        d = bytearray(emu.LEN_DATA)
        d[0] = 0x01
        d[2:4] = emu.u16le(int(mp * 100))
        d[4:6] = emu.u16le(int(gas * 100))
        d[6] = int(tg) & 0xFF
        d[8] = int(tr) & 0xFF
        d[9:11] = emu.u16be(rpm)
        d[11:13] = emu.u16be(14200)
        for off in (19, 23, 27, 31):
            d[off:off + 2] = emu.u16be(pet)
        for off in (51, 55, 59, 63):
            d[off:off + 2] = emu.u16be(gasms)
        d[75] = 0x01 if on_gas else 0x00
        return emu.build(emu.MONITOR, bytes(d))

    def switch_fuel(self):
        with LOCK:
            STATE["fuel"] = not STATE["fuel"]
        log("топливо: " + ("ГАЗ" if STATE["fuel"] else "БЕНЗИН"))


def server_thread(com: str | None, tcp_port: int | None):
    stag = GuiStag()

    if com:
        import serial
        try:
            ser = serial.Serial(com, 9600, timeout=0.05)
        except Exception as e:
            log(f"COM {com}: {e}")
            return
        log(f"BT-порт {com} открыт")
        buf = bytearray()
        while True:
            try:
                chunk = ser.read(4096)
                if chunk:
                    buf.extend(chunk)
                frames, buf = emu.parse_frames(buf)
                for fr in frames:
                    flog("RX " + fr.hex(" "))
                    if fr[4] == 0x30:
                        stag.switch_fuel()
                        ser.write(emu.build(0xB0, b"\x00"))
                    elif fr[4] == 0x40:
                        ser.write(emu.build(0xC0, b"\x00\x00"))
                    elif fr[4] == 0x52:
                        ser.write(emu.build(0xD2, b"STAG-200 GoFast EMU GUI"))
                ser.write(stag.monitor())
                time.sleep(0.1)
            except Exception as e:
                log(f"порт закрыт: {e}")
                break
    else:
        import socket
        srv = socket.socket()
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind(("0.0.0.0", tcp_port or 20002))
        srv.listen(4)
        log(f"TCP {tcp_port or 20002} слушает")
        while True:
            conn, addr = srv.accept()
            log(f"клиент: {addr[0]}")
            threading.Thread(target=tcp_client, args=(conn, stag), daemon=True).start()


def tcp_client(conn, stag):
    conn.settimeout(0.05)
    buf = bytearray()
    while True:
        try:
            chunk = conn.recv(4096)
            if chunk:
                buf.extend(chunk)
            frames, buf = emu.parse_frames(buf)
            for fr in frames:
                flog("RX(tcp) " + fr.hex(" "))
                if fr[4] == 0x30:
                    stag.switch_fuel()
                    conn.sendall(emu.build(0xB0, b"\x00"))
        except Exception:
            pass
        try:
            conn.sendall(stag.monitor())
        except Exception:
            break
        time.sleep(0.1)


# ─────────────────────────── GUI ───────────────────────────
def main():
    com = "COM3"
    tcp = None
    args = sys.argv[1:]
    if "--tcp" in args:
        i = args.index("--tcp")
        tcp = int(args[i + 1]) if i + 1 < len(args) else 20002
    if "--com" in args:
        i = args.index("--com")
        com = args[i + 1] if i + 1 < len(args) else "COM3"

    root = tk.Tk()
    root.title("STAG-200 • эмулятор ЭБУ")
    root.geometry("420x560")
    root.configure(bg="#12161f")

    def dark(w):
        w.configure(bg="#12161f", fg="#dfe7f5")
        return w

    ttk.Style().configure("T.TButton", padding=6)
    tk.Label(root, text="ЭМУЛЯТОР ЭБУ STAG-200", font=("Segoe UI", 13, "bold"),
             bg="#12161f", fg="#ffffff").pack(pady=(10, 4))
    conn_lbl = tk.Label(root, text=(f"Bluetooth {com}" if tcp is None else f"TCP {tcp}"),
                        bg="#12161f", fg="#6fa8c8").pack()

    # режимы
    mf = tk.Frame(root, bg="#12161f")
    mf.pack(pady=8, fill="x", padx=12)
    mode_var = tk.StringVar(value="auto")

    def set_mode(m):
        with LOCK:
            STATE["mode"] = m
        mode_var.set(m)
        log("режим: " + m)

    for label, m in (("Авто", "auto"), ("Холостой", "idle"), ("Разгон", "accel"), ("Нагрузка", "load")):
        ttk.Button(mf, text=label, command=lambda mm=m: set_mode(mm)).pack(
            side="left", expand=True, fill="x", padx=2)

    # ползунки
    def slider(title, key, frm, to, step, fmt="{:.2f}"):
        f = tk.Frame(root, bg="#12161f")
        f.pack(fill="x", padx=12, pady=2)
        tk.Label(f, text=title, width=18, anchor="w", bg="#12161f",
                 fg="#9fb0cc", font=("Segoe UI", 9)).pack(side="left")
        val = tk.Label(f, text=fmt.format(STATE[key]), width=7, anchor="e",
                       bg="#12161f", fg="#ffffff", font=("Consolas", 10, "bold"))
        val.pack(side="right")

        def on_change(v):
            with LOCK:
                STATE[key] = float(v)
            val.config(text=fmt.format(float(v)))
            if STATE["mode"] != "manual":
                set_mode("manual")

        s = tk.Scale(f, from_=frm, to=to, resolution=step, orient="horizontal",
                     showvalue=0, command=on_change, bg="#12161f", fg="#dfe7f5",
                     troughcolor="#232c3c", highlightthickness=0, bd=0)
        s.set(STATE[key])
        s.pack(side="left", fill="x", expand=True)

    slider("Давление газа, бар", "gas", 0.6, 1.8, 0.01)
    slider("MAP, бар", "map", 0.05, 1.00, 0.01)
    slider("Обороты", "rpm", 700, 6000, 10, "{:.0f}")
    slider("Темп. газа, °C", "tgas", 10, 90, 1, "{:.0f}")
    slider("Темп. редуктора, °C", "tred", 10, 110, 1, "{:.0f}")

    # топливо
    fuel_lbl = tk.Label(root, text="БЕНЗИН", font=("Segoe UI", 12, "bold"),
                        bg="#2F6FE4", fg="#ffffff", pady=8)
    fuel_lbl.pack(fill="x", padx=12, pady=8)

    def toggle():
        with LOCK:
            STATE["fuel"] = not STATE["fuel"]
        fuel_lbl.config(text="ГАЗ" if STATE["fuel"] else "БЕНЗИН",
                        bg="#1FA855" if STATE["fuel"] else "#2F6FE4")

    ttk.Button(root, text="Переключить топливо", command=toggle).pack(fill="x", padx=12)

    # лог
    tk.Label(root, text="журнал", bg="#12161f", fg="#5c6675",
             font=("Segoe UI", 8), anchor="w").pack(fill="x", padx=12, pady=(10, 0))
    logbox = tk.Listbox(root, height=6, bg="#0f141c", fg="#9fb0cc", bd=0,
                        font=("Consolas", 8), highlightthickness=0)
    logbox.pack(fill="both", expand=True, padx=12, pady=(0, 10))

    def refresh():
        mode_var.set(STATE["mode"])
        logbox.delete(0, "end")
        for line in LOG[-6:]:
            logbox.insert("end", line)
        root.after(500, refresh)

    threading.Thread(target=server_thread, args=(None if tcp else com, tcp), daemon=True).start()
    log("эмулятор запущен")
    refresh()
    root.mainloop()


if __name__ == "__main__":
    main()
