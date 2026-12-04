"""Remove MethodParameters attributes from .class files: the bundled d8 cannot read the unnamed entries newer javac emits."""
import struct, sys, os

DROP = {b"MethodParameters"}

def strip(path):
    d = open(path, "rb").read()
    p = 8
    n = struct.unpack(">H", d[p:p+2])[0]; p += 2
    utf = {}
    i = 1
    while i < n:
        tag = d[p]
        if tag == 1:
            ln = struct.unpack(">H", d[p+1:p+3])[0]
            utf[i] = d[p+3:p+3+ln]; p += 3 + ln
        elif tag in (3, 4): p += 5
        elif tag in (5, 6): p += 9; i += 1
        elif tag in (7, 8, 16, 19, 20): p += 3
        elif tag in (9, 10, 11, 12, 17, 18): p += 5
        elif tag == 15: p += 4
        else: raise ValueError("tag %d" % tag)
        i += 1
    p += 6  # access, this, super
    ic = struct.unpack(">H", d[p:p+2])[0]; p += 2 + ic * 2
    out = [d[:p]]
    def members(p):
        cnt = struct.unpack(">H", d[p:p+2])[0]; p += 2
        out.append(d[p-2:p])
        for _ in range(cnt):
            out.append(d[p:p+6]); p += 6
            ac = struct.unpack(">H", d[p:p+2])[0]; p += 2
            kept = []
            for _ in range(ac):
                name = struct.unpack(">H", d[p:p+2])[0]
                ln = struct.unpack(">I", d[p+2:p+6])[0]
                if utf.get(name) not in DROP: kept.append(d[p:p+6+ln])
                p += 6 + ln
            out.append(struct.pack(">H", len(kept)) + b"".join(kept))
        return p
    p = members(p); p = members(p)
    head = b"".join(out)
    ac = struct.unpack(">H", d[p:p+2])[0]; q = p + 2
    kept = []
    for _ in range(ac):
        name = struct.unpack(">H", d[q:q+2])[0]
        ln = struct.unpack(">I", d[q+2:q+6])[0]
        blob = d[q:q+6+ln]; q += 6 + ln
        if utf.get(name) not in DROP: kept.append(blob)
    open(path, "wb").write(head + struct.pack(">H", len(kept)) + b"".join(kept) + d[q:])

for root, _, files in os.walk(sys.argv[1]):
    for f in files:
        if f.endswith(".class"): strip(os.path.join(root, f))
