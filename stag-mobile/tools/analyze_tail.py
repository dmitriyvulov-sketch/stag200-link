import re, collections
p = r"C:\Users\dmitr\Documents\deepseek-harness\default-workspace\stag-mobile\build\car-log-1.txt"
lines = open(p, encoding='utf-8').read().splitlines()
events = []
for ln in lines:
    m = re.match(r'(\d\d:\d\d:\d\d\.\d\d\d)\s+(TX|RX|FRM)\s+([0-9A-F ]+)', ln)
    if m:
        events.append((m.group(1), m.group(2), bytes.fromhex(m.group(3).replace(' ',''))))
rx = [b for _,k,b in events if k=='RX']
print("payloads (b[4:-1]) distinct:", len(set(b[4:-1] for b in rx if len(b)>8)))
for b in rx:
    if len(b)==88:
        print("\n88-byte RX:", b.hex(' '))
print("\n--- tail ---")
for t,k,b in events[-25:]:
    print(t,k,b.hex(' '))
