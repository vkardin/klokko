"""Align stored (uncompressed) zip entries to 4 bytes, like the SDK's zipalign."""
import struct, sys, zipfile

def align(src, dst, n=4):
    zin = zipfile.ZipFile(src)
    with open(dst, "wb") as out:
        zout = zipfile.ZipFile(out, "w")
        for info in zin.infolist():
            data = zin.read(info.filename)
            ni = zipfile.ZipInfo(info.filename, date_time=(2008, 1, 1, 0, 0, 0))
            ni.compress_type = info.compress_type
            ni.external_attr = info.external_attr
            if info.compress_type == zipfile.ZIP_STORED:
                # header is 30 bytes + name + extra; pad extra so data starts aligned
                offset = out.tell() + 30 + len(info.filename.encode("utf-8"))
                pad = (n - offset % n) % n
                ni.extra = b"\x00" * pad
            zout.writestr(ni, data, compress_type=info.compress_type)
        zout.close()

if __name__ == "__main__":
    align(sys.argv[1], sys.argv[2])
