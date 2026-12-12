p = r"C:\Users\dmitr\Documents\deepseek-harness\default-workspace\stag-mobile\app\src\com\stag200\link\Gauges.kt"
lines = open(p, encoding="utf-8").read().splitlines(keepends=True)
# remove GaugeView class: lines 13..97 (1-based) -> indices 12..96
del lines[12:97]
txt = "".join(lines)
txt = txt.replace("import kotlin.math.cos\n", "").replace("import kotlin.math.sin\n", "")
open(p, "w", encoding="utf-8", newline="\n").write(txt)
print("ok, lines now:", len(txt.splitlines()))
