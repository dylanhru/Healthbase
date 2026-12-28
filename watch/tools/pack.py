"""Adds the code to the resources and lines up uncompressed files on 4 bytes, as Android 11 and later require."""
import sys, zipfile
resources, dex, out = sys.argv[1:]
with zipfile.ZipFile(resources) as src, zipfile.ZipFile(out, "w") as dst:
    items = [(i.filename, i.compress_type, src.read(i)) for i in src.infolist()] + [("classes.dex", zipfile.ZIP_DEFLATED, open(dex, "rb").read())]
    for name, kind, data in items:
        if name == "resources.arsc": kind = zipfile.ZIP_STORED
        z = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
        z.compress_type = kind
        if kind == zipfile.ZIP_STORED:
            start = dst.fp.tell() + 30 + len(name.encode())
            z.extra = b"\0" * (-start % 4)
        dst.writestr(z, data)
with zipfile.ZipFile(out) as z:
    assert z.testzip() is None
    for i in z.infolist():
        with open(out, "rb") as f:
            f.seek(i.header_offset + 26); n, e = (int.from_bytes(f.read(2), "little") for _ in range(2))
        assert i.compress_type or (i.header_offset + 30 + n + e) % 4 == 0, i.filename
