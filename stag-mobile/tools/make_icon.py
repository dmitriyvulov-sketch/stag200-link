"""Иконка приложения: газовая колонка (ТРК) на тёмном фоне."""
import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

BG_TOP = (16, 21, 28)
BG_BOT = (27, 36, 48)
BODY = (233, 239, 247)
SHADE = (198, 209, 226)
SCREEN = (16, 21, 28)
GREEN = (51, 209, 122)
BLUE = (77, 163, 255)


def make(size: int) -> Image.Image:
    ss = 4
    w = size * ss
    img = Image.new("RGBA", (w, w), (0, 0, 0, 0))

    grad = Image.new("RGB", (1, w))
    for y in range(w):
        t = y / max(1, w - 1)
        grad.putpixel((0, y), tuple(
            int(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3)
        ))
    grad = grad.resize((w, w))
    mask = Image.new("L", (w, w), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, w - 1], radius=int(w * 0.22), fill=255)
    img.paste(grad, (0, 0), mask)

    d = ImageDraw.Draw(img)

    # корпус колонки
    d.rounded_rectangle([0.27 * w, 0.16 * w, 0.55 * w, 0.78 * w],
                        radius=0.055 * w, fill=BODY + (255,))
    # тёмная решётка/окно
    d.rounded_rectangle([0.32 * w, 0.23 * w, 0.50 * w, 0.47 * w],
                        radius=0.02 * w, fill=SCREEN + (255,))
    # зелёная полоса дисплея и синяя строка
    d.rounded_rectangle([0.35 * w, 0.29 * w, 0.47 * w, 0.34 * w],
                        radius=0.012 * w, fill=GREEN + (255,))
    d.rounded_rectangle([0.35 * w, 0.37 * w, 0.43 * w, 0.40 * w],
                        radius=0.010 * w, fill=BLUE + (255,))
    # основание
    d.rounded_rectangle([0.25 * w, 0.76 * w, 0.57 * w, 0.81 * w],
                        radius=0.02 * w, fill=SHADE + (255,))
    # пистолет/шланг: линия вправо и вниз
    hw = max(2, int(0.052 * w))
    r = hw / 2.0
    pts = [(0.55 * w, 0.33 * w), (0.69 * w, 0.33 * w), (0.69 * w, 0.60 * w)]
    d.line(pts, fill=GREEN + (255,), width=hw, joint="curve")
    for p in (pts[0], pts[-1]):
        d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=GREEN + (255,))
    # сам пистолет
    d.rounded_rectangle([0.64 * w, 0.58 * w, 0.75 * w, 0.65 * w],
                        radius=0.02 * w, fill=GREEN + (255,))
    d.rounded_rectangle([0.69 * w, 0.64 * w, 0.75 * w, 0.73 * w],
                        radius=0.018 * w, fill=GREEN + (255,))

    return img.resize((size, size), Image.LANCZOS)


def main():
    for dpi, size in SIZES.items():
        path = os.path.join(ROOT, "app", "res", "mipmap-" + dpi)
        os.makedirs(path, exist_ok=True)
        make(size).save(os.path.join(path, "ic_launcher.png"))
        print("ok", dpi, size)


if __name__ == "__main__":
    main()
