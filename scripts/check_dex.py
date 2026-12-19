#!/usr/bin/env python3
"""构建后必跑：确认入口类真的进了 dex。

踩过的坑：MainActivity 编译出 78KB 的 class，dex 阶段被静默丢掉，
应用一启动就 ClassNotFoundException。这个脚本直接解析 dex 的 class_defs，
比 grep 字符串可靠（引用也会命中，class_def 才是真的定义了）。
用法：python3 scripts/check_dex.py app/build/outputs/apk/debug/app-debug.apk \
          Ltop/yg/monetplayer/MainActivity
"""
import struct
import sys
import zipfile


def class_defs(data: bytes):
    n, off = struct.unpack_from('<II', data, 0x38)
    strings = []
    for i in range(n):
        so = struct.unpack_from('<I', data, off + 4 * i)[0]
        p, shift, ln = so, 0, 0
        while True:
            b = data[p]
            p += 1
            ln |= (b & 0x7f) << shift
            if not b & 0x80:
                break
            shift += 7
        strings.append(data[p:p + ln].decode('utf-8', 'replace'))
    tn, toff = struct.unpack_from('<II', data, 0x40)
    types = [struct.unpack_from('<I', data, toff + 4 * i)[0] for i in range(tn)]
    cn, coff = struct.unpack_from('<II', data, 0x60)
    return [strings[types[struct.unpack_from('<I', data, coff + 32 * i)[0]]]
            for i in range(cn)]


def main():
    apk = sys.argv[1]
    want = set(sys.argv[2:]) or {'Ltop/yg/monetplayer/MainActivity;'}
    z = zipfile.ZipFile(apk)
    hit = {}
    for name in [x for x in z.namelist() if x.endswith('.dex')]:
        for c in class_defs(z.read(name)):
            if c in want:
                hit.setdefault(c, []).append(name)
    missing = want - set(hit)
    for c in sorted(hit):
        print(f"OK   {c} in {hit[c]}")
    for c in sorted(missing):
        print(f"FAIL {c} MISSING FROM ALL DEX")
    sys.exit(1 if missing else 0)


if __name__ == '__main__':
    main()
