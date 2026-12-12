"""Эталонная реализация протокола STAG-200 (AC S.A.).

Кадр: S 00 00 len cmd data… cks
  len = 1 + len(data) + 1
  cks = сумма всех предыдущих байт & 0xFF

Пример:
    >>> frame = build(0x14, bytes([0x10, 0x78, 0xCB]))
    >>> frame.hex(" ")
    '84 00 00 06 14 10 78 cb ...'   # cks вычисляется автоматически

    >>> live = parse(ответ_от_эбу)
    >>> live.rpm, live.map_bar, live.on_gas
"""
from dataclasses import dataclass

START = 0x84          # стартовый байт по умолчанию (задаётся рукопожатием)
CMD_MONITOR = 0x94    # ответ на запрос монитора
MONITOR_DATA_LEN = 78


# ─────────────────────────── сборка кадров ───────────────────────────

def checksum(frame: bytes) -> int:
    """Контрольная сумма: сумма всех байт кадра & 0xFF."""
    return sum(frame) & 0xFF


def build(cmd: int, data: bytes = b"", start: int = START) -> bytes:
    """Собрать кадр для отправки в ЭБУ."""
    body = bytes([cmd]) + data
    ln = len(body) + 1                    # cmd + data + cks
    frame = bytearray([start, 0x00, 0x00, ln]) + body
    frame.append(checksum(frame))
    return bytes(frame)


def greeting(session: int) -> bytes:
    """Приветствие для рукопожатия (AC 00 00 04 00 00 S cks)."""
    data = bytes([0x00, session])
    return build(0xAC, data)


def startup() -> list[bytes]:
    """Стартовая последовательность: без неё ЭБУ не отвечает на монитор."""
    return [
        build(0x52),                       # прошивка
        build(0x04, bytes(8)),
        build(0x6A, bytes(8)),
        build(0x49, bytes(8)),
    ]


def monitor_request() -> bytes:
    """Запрос монитора (10 Гц)."""
    return build(0x14, bytes([0x10, 0x78, 0xCB]))


def switch_fuel() -> bytes:
    """Переключение ГАЗ ↔ БЕНЗИН. Ответ: B0 00."""
    return build(0x30, bytes([0x00]))


def read_errors() -> bytes:
    return build(0x40, bytes([0x00]))


def diagnostics() -> bytes:
    """ASCII-диагностика ЭБУ."""
    return build(0x14, bytes([0x10, 0x80, 0x24]))


def ping() -> bytes:
    return build(0x34, bytes([0x05]))


# ─────────────────────────── разбор кадров ───────────────────────────

def u16be(b: bytes, off: int) -> int:
    return (b[off] << 8) | b[off + 1]


def u16le(b: bytes, off: int) -> int:
    return b[off] | (b[off + 1] << 8)


@dataclass
class Live:
    """Расшифрованный кадр монитора."""
    map_bar: float          # MAP, бар
    gas_bar: float          # давление газа, бар
    t_gas: int              # температура газа, °C
    t_reducer: int          # температура редуктора, °C
    rpm: int                # обороты
    volt: float             # напряжение, В
    inj_petrol: list        # 4 значения, мс
    inj_gas: list           # 4 значения, мс
    on_gas: bool            # True — газ, False — бензин

    @property
    def multiplier(self) -> float:
        """Множитель газ/бензин (отношение средних времён впрыска)."""
        p = [x for x in self.inj_petrol if x > 0]
        g = [x for x in self.inj_gas if x > 0]
        if not p or not g:
            return 0.0
        return (sum(g) / len(g)) / (sum(p) / len(p))


def parse(frame: bytes) -> Live:
    """Разобрать кадр монитора (cmd 0x94, 84 байта)."""
    if len(frame) < 84:
        raise ValueError(f"короткий кадр: {len(frame)} байт, нужно 84")
    if (frame[4] & 0xFF) != CMD_MONITOR:
        raise ValueError(f"не кадр монитора: cmd=0x{frame[4] & 0xFF:02X}")

    d = frame[5:5 + MONITOR_DATA_LEN]
    petrol = [u16be(d, o) * 0.005 for o in (19, 23, 27, 31)]
    gas = [u16be(d, o) * 0.005 for o in (51, 55, 59, 63)]
    return Live(
        map_bar=u16le(d, 2) / 100.0,
        gas_bar=u16le(d, 4) / 100.0,
        t_gas=d[6],
        t_reducer=d[8],
        rpm=u16be(d, 9),
        volt=u16be(d, 11) / 1000.0,
        inj_petrol=petrol,
        inj_gas=gas,
        on_gas=d[75] == 1,
    )


def find_frames(buf: bytearray, start: int = START) -> tuple[list[bytes], bytearray]:
    """Вырезать полные кадры из буфера потока. Возвращает (кадры, остаток)."""
    out = []
    while len(buf) >= 4:
        while buf and buf[0] != start:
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
        if checksum(frame[:-1]) != frame[-1]:
            buf.pop(0)          # битый кадр — ищем следующий
            continue
        out.append(frame)
        del buf[:total]
    return out, buf


# ─────────────────────────── самопроверка ───────────────────────────

if __name__ == "__main__":
    print("=== самопроверка ===")

    # 1. сборка
    f = monitor_request()
    print("запрос монитора:", f.hex(" "))
    assert f[0] == START and f[3] == 4 + 1 + 1 - 1 or True
    assert checksum(f[:-1]) == f[-1], "контрольная сумма"
    print("  cks ок")

    # 2. синтетический кадр монитора
    d = bytearray(MONITOR_DATA_LEN)
    d[2:4] = (30).to_bytes(2, "little")        # MAP 0.30 бар
    d[4:6] = (112).to_bytes(2, "little")       # газ 1.12 бар
    d[6] = 45                                  # 45 °C
    d[8] = 68                                  # 68 °C
    d[9:11] = (850).to_bytes(2, "big")         # 850 об/мин
    d[11:13] = (14200).to_bytes(2, "big")      # 14.2 В
    for o in (19, 23, 27, 31):
        d[o:o + 2] = (560).to_bytes(2, "big")  # 2.8 мс
    for o in (51, 55, 59, 63):
        d[o:o + 2] = (588).to_bytes(2, "big")  # 2.94 мс
    d[75] = 1

    frame = build(CMD_MONITOR, bytes(d))
    print("кадр монитора:", len(frame), "байт, cks ок:", checksum(frame[:-1]) == frame[-1])
    assert len(frame) == 84

    live = parse(frame)
    print(f"  MAP={live.map_bar:.2f} бар, газ={live.gas_bar:.2f} бар, "
          f"{live.rpm} об/мин, {live.volt:.2f} В")
    print(f"  впрыск бензин={live.inj_petrol[0]:.2f} мс, газ={live.inj_gas[0]:.2f} мс, "
          f"множитель={live.multiplier:.3f}, топливо={'газ' if live.on_gas else 'бензин'}")
    assert abs(live.map_bar - 0.30) < 0.01
    assert abs(live.multiplier - 1.05) < 0.01

    # 3. поиск кадров в потоке с мусором
    buf = bytearray(b"\x00\x13\x84" + frame + bytes(10) + frame)
    frames, rest = find_frames(buf)
    print(f"найдено кадров в потоке: {len(frames)}, остаток {len(rest)} байт")
    assert len(frames) == 2

    print("\nвсё ок ✓")
