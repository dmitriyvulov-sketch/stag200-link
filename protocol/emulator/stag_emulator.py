"""Эмулятор ЭБУ STAG-200 GoFast.

Слушает TCP-порт (по умолчанию 20002) и отвечает по протоколу:
  кадр: S 00 00 len cmd data... cks   (cks = сумма предыдущих байт & 0xFF)

Запуск:
    python tools/stag_emulator.py            # порт 20002
    python tools/stag_emulator.py 20003      # другой порт

Подключение приложения STAG-200 Link (режим «TCP (эмулятор)»):
    adb reverse tcp:20002 tcp:20002
    # приложение ходит на 127.0.0.1:20002 → попадёт на этот сервер

Проверка без телефона:
    python tools/stag_emulator.py --selftest
"""
import math
import os
import sys as _sys
try:
    _sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass
import socket
import sys
import threading
import time

MODE_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "emu_mode.txt")
MODE = "auto"


def read_mode() -> str:
    """Режим из tools/emu_mode.txt: auto | idle | accel | load."""
    try:
        with open(MODE_FILE, encoding="utf-8") as fh:
            m = fh.read().strip().lower()
        return m if m in ("auto", "idle", "accel", "load") else "auto"
    except Exception:
        return "auto"


START = 0x84
MONITOR = 0x94
LEN_DATA = 78


def cks(frame: bytearray) -> int:
    return sum(frame) & 0xFF


def build(cmd: int, data: bytes) -> bytes:
    body = bytes([cmd]) + data
    ln = len(body) + 1              # cmd+data+cks
    frame = bytearray([START, 0x00, 0x00, ln]) + body
    frame.append(cks(frame))
    return bytes(frame)


def u16be(v: int) -> bytes:
    x = int(v) & 0xFFFF
    return bytes([(x >> 8) & 0xFF, x & 0xFF])


def u16le(v: int) -> bytes:
    x = int(v) & 0xFFFF
    return bytes([x & 0xFF, (x >> 8) & 0xFF])


class Stag:
    """Состояние «двигателя» и его эволюция по времени."""

    def __init__(self):
        self.t0 = time.time()
        self.on_gas = False
        self.gas_temp = 42.0
        self.red_temp = 64.0

    def tick(self, dt: float):
        # медленно прогреваемся
        self.gas_temp = min(self.gas_temp + dt * 0.15, 55.0)
        self.red_temp = min(self.red_temp + dt * 0.25, 88.0)

    def monitor(self) -> bytes:
        t = time.time() - self.t0
        mode = read_mode()
        if mode == "idle":
            rpm, load = 820, 0.05                      # холостой ход
        elif mode == "accel":
            k = 0.5 + 0.5 * math.sin(t / 3.0)
            rpm = int(1400 + 1600 * k)                 # разгон
            load = 0.35 + 0.45 * k
        elif mode == "load":
            rpm, load = 3400, 0.98                     # полная нагрузка
        else:
            rpm = int(820 + 500 * (1 + math.sin(t / 6.0)) + 300 * math.sin(t / 1.7))
            load = 0.5 + 0.45 * math.sin(t / 9.0)
        map_raw = int(28 + 67 * load)                  # 28..95 -> 0.28..0.95 бар (норма)
        gas_bar = int(108 + 12 * math.sin(t / 11.0))   # 1.08..1.20 бар (норма 1.0-1.4)
        pet_ms = 560 + int(260 * load)                 # ×0.005 мс
        gas_ms = int(pet_ms * (1.02 + 0.05 * math.sin(t / 13.0)))

        d = bytearray(LEN_DATA)
        d[0] = 0x01
        d[2:4] = u16le(map_raw)
        d[4:6] = u16le(gas_bar)
        d[6] = int(self.gas_temp) & 0xFF
        d[8] = int(self.red_temp) & 0xFF
        d[9:11] = u16be(rpm)
        d[11:13] = u16be(14200)                        # мВ
        for off in (19, 23, 27, 31):
            d[off:off + 2] = u16be(pet_ms)
        for off in (51, 55, 59, 63):
            d[off:off + 2] = u16be(gas_ms if self.on_gas else 0)
        d[75] = 0x01 if self.on_gas else 0x00
        return build(MONITOR, bytes(d))


def parse_frames(buf: bytearray):
    """Вырезает из буфера полные кадры, возвращает (кадры, остаток)."""
    frames = []
    while len(buf) >= 4:
        # ресинхронизация по стартовому байту
        while len(buf) >= 1 and buf[0] != START:
            buf.pop(0)
        if len(buf) < 4:
            break
        ln = buf[3]
        total = 4 + ln
        if ln < 1 or ln > 200:
            buf.pop(0)
            continue
        if len(buf) < total:
            break
        frame = bytes(buf[:total])
        if cks(bytearray(frame[:-1])) != frame[-1]:
            buf.pop(0)          # битый кадр — сдвигаемся на байт
            continue
        frames.append(frame)
        del buf[:total]
    return frames, buf


def handle(stag: Stag, frame: bytes) -> bytes | None:
    cmd = frame[4]
    if cmd == 0x14:                      # запрос монитора
        return stag.monitor()
    if cmd == 0x30:                      # переключение топлива
        stag.on_gas = not stag.on_gas
        print("  -> топливо:", "ГАЗ" if stag.on_gas else "БЕНЗИН")
        return build(0xB0, bytes([0x00]))
    if cmd == 0x40:                      # ошибки
        return build(0xC0, bytes([0x00, 0x00]))
    if cmd == 0x52:                      # версия прошивки (ASCII)
        return build(0xD2, b"STAG-200 GoFast EMU 0.31.3")
    if cmd == 0x34:                      # пинг
        return build(0xB4, bytes([0x00]))
    return None


def serve(port: int):
    print(f"Эмулятор STAG-200 слушает порт {port}…")
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", port))
    srv.listen(4)
    while True:
        conn, addr = srv.accept()
        print("подключено:", addr)
        threading.Thread(target=session, args=(conn,), daemon=True).start()


def session(conn: socket.socket):
    conn.settimeout(0.05)
    stag = Stag()
    buf = bytearray()
    last = time.time()
    try:
        while True:
            now = time.time()
            stag.tick(now - last)
            last = now
            # отвечаем на пришедшие кадры
            try:
                chunk = conn.recv(4096)
                if chunk:
                    buf.extend(chunk)
            except socket.timeout:
                pass
            frames, buf = parse_frames(buf)
            for f in frames:
                resp = handle(stag, f)
                if resp:
                    conn.sendall(resp)
            # поток монитора ~10 Гц
            try:
                conn.sendall(stag.monitor())
            except Exception:
                break
            time.sleep(0.1)
    except Exception as e:
        print("сессия завершена:", e)
    finally:
        try:
            conn.close()
        except Exception:
            pass


def selftest():
    stag = Stag()
    m = stag.monitor()
    print("кадр монитора:", len(m), "байт, cks ok:",
          cks(bytearray(m[:-1])) == m[-1])
    print("пример:", m[:16].hex(" "))
    buf = bytearray(m + b"\x00\x11" + build(0x30, b"\x00"))
    frames, rest = parse_frames(buf)
    print("разобрано кадров:", len(frames), "остаток:", len(rest))
    for f in frames:
        r = handle(stag, f)
        print("  cmd", hex(f[4]), "->", "ответ" if r else "без ответа",
              ("%d байт" % len(r)) if r else "")



# ─────────────────────────── режим Bluetooth (COM-порт) ───────────────────────

def serial_session(port_name: str, baud: int = 9600):
    """Эмулирует ЭБУ на входящем COM-порте Bluetooth (SPP)."""
    import serial  # pyserial
    print(f"Эмулятор STAG-200 на BT-порту {port_name} ({baud} 8N1)…")
    ser = serial.Serial(port_name, baud, timeout=0.05)
    stag = Stag()
    buf = bytearray()
    last = time.time()
    try:
        while True:
            now = time.time()
            stag.tick(now - last)
            last = now
            chunk = ser.read(4096)
            if chunk:
                buf.extend(chunk)
            frames, buf = parse_frames(buf)
            for fr in frames:
                resp = handle(stag, fr)
                if resp:
                    ser.write(resp)
            ser.write(stag.monitor())
            time.sleep(0.1)
    except KeyboardInterrupt:
        print("остановлено")
    except Exception as e:
        print("порт закрыт:", e)
    finally:
        try:
            ser.close()
        except Exception:
            pass


def main():
    args = sys.argv[1:]
    if "--selftest" in args:
        selftest()
        return
    if "--com" in args:
        i = args.index("--com")
        if i + 1 < len(args):
            serial_session(args[i + 1])
            return
        print("укажите порт: --com COM5")
        return
    if "--list-com" in args:
        try:
            from serial.tools import list_ports
            for p in list_ports.comports():
                print(p.device, "-", p.description)
        except Exception as e:
            print("нет pyserial:", e)
        return
    port = 20002
    for a in args:
        if a.isdigit():
            port = int(a)
    serve(port)


if __name__ == "__main__":
    main()

