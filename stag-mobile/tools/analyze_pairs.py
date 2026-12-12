import re
p = r"C:\Users\dmitr\Documents\deepseek-harness\default-workspace\stag-mobile\build\car-log-1.txt"
lines = open(p, encoding='utf-8').read().splitlines()
events = []
for ln in lines:
    m = re.match(r'(\d\d:\d\d:\d\d\.\d\d\d)\s+(TX|RX|FRM)\s+([0-9A-F ]+)', ln)
    if m:
        events.append((m.group(1), m.group(2), bytes.fromhex(m.group(3).replace(' ',''))))
last_tx = None
rows = []
for t,k,b in events:
    if k == 'TX':
        last_tx = b
    elif k == 'RX' and len(b) == 44 and last_tx is not None:
        rows.append((t, last_tx, b))
print("pairs:", len(rows))
match_last = sum(1 for _,tx,rx in rows if rx[0] == tx[-1])
print("rx[0]==tx[-1]:", match_last, "/", len(rows))
# maybe rx[0] == tx[-1] - 0xAC? or == sum of tx[1:]? 
def variants(tx):
    return {
      'last': tx[-1],
      'sum_all': sum(tx) & 0xFF,
      'sum_no_start': sum(tx[1:]) & 0xFF,
      'xor': __import__('functools').reduce(lambda a,c: a^c, tx, 0),
    }
import collections
cnt = collections.Counter()
for _,tx,rx in rows:
    v = variants(tx)
    for k,val in v.items():
        if val == rx[0]: cnt[k]+=1
print("match counts:", dict(cnt), "of", len(rows))
# show first 8 pairs
for t,tx,rx in rows[:8]:
    print(t, "TX", tx.hex(' '), "| RX0", hex(rx[0]), "TXlast", hex(tx[-1]))
