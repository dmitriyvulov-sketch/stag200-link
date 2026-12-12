import re, collections
p = r"C:\Users\dmitr\Documents\deepseek-harness\default-workspace\stag-mobile\build\car-log-1.txt"
lines = open(p, encoding='utf-8').read().splitlines()
rx, tx, other = [], [], []
for ln in lines:
    m = re.match(r'(\d\d:\d\d:\d\d\.\d\d\d)\s+(TX|RX|FRM)\s+([0-9A-F ]+)', ln)
    if not m: 
        other.append(ln); continue
    t, kind, hexs = m.group(1), m.group(2), m.group(3).strip()
    b = bytes.fromhex(hexs.replace(' ',''))
    (tx if kind=='TX' else rx if kind=='RX' else other).append((t, b))
print("TX:", len(tx), "RX:", len(rx), "other:", len(other))
sizes = collections.Counter(len(b) for _,b in rx)
print("RX sizes:", dict(sizes))
bodies = collections.Counter(b[4:] for _,b in rx)
print("distinct bodies:", len(bodies))
for body, n in bodies.most_common(5):
    print(n, body.hex(' '))
