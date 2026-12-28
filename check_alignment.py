"""Fail the ARM64 build if any packaged ELF fails the 16 KiB layout checks."""
from struct import unpack_from
from sys import argv
from zipfile import ZipFile

PAGE = 16384
with ZipFile(argv[1]) as apk:
    libraries = [n for n in apk.namelist() if n.endswith(".so")]
    if not libraries:
        raise SystemExit("Missing native TLS library")
    for name in libraries:
        data = apk.read(name)
        if data[:6] != b"\x7fELF\x02\x01":
            raise SystemExit(f"{name}: expected little-endian ELF64")
        start = unpack_from("<Q", data, 32)[0]
        size, count = unpack_from("<HH", data, 54)
        relro = False
        for i in range(count):
            kind, _, offset, addr, _, _, mem, align = unpack_from("<II6Q", data, start+i*size)
            if kind == 1 and (align < PAGE or (addr-offset) % PAGE):
                raise SystemExit(f"{name}: invalid LOAD alignment")
            if kind == 0x6474e552:
                relro = True
                if (addr+mem) % PAGE:
                    raise SystemExit(f"{name}: RELRO ends at {addr+mem:#x}, not 16 KiB aligned")
        if not relro:
            raise SystemExit(f"{name}: missing RELRO")
        print(f"{name} passed 16 KiB LOAD and RELRO checks")
