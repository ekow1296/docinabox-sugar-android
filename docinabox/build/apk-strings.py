#!/usr/bin/env python3
# DocInABox Sugar: the strings in a dex file or a native library, one per line, for check-apk-hosts.sh.
#
#   apk-strings.py <file>   prints each string as a quoted literal ("..."), one per line
#
# A dex file: every entry of its string table (header string_ids_size and string_ids_off; each entry
# a ULEB128 length and MUTF-8 bytes ending in 0). These are exactly the strings the code holds, of any
# length, so a short host ("t.co") is read and binary noise is not.
# A native library (ELF): the C strings in its data sections (PROGBITS, not executable: .rodata,
# .data, .data.rel.ro, ...). A C string ends with a 0 byte, so each string is the run of printable
# bytes (line breaks included) before a 0 (4 bytes or more). Machine code is not read, which is where most noise was.
# A file that is not ELF is read whole the same way.
#
# Control characters in a string (line breaks, tabs) become spaces, so each string stays on one line.
# Exit 0, or 2 for a dex file that cannot be read (bad magic or a table outside the file): an
# unreadable file is never treated as empty.
import re
import struct
import sys

MIN_C_STRING = 4
CONTROL = re.compile(r"[\x00-\x1f\x7f]")


def out(s):
    s = CONTROL.sub(" ", s).replace("\\", "\\\\").replace('"', '\\"')
    sys.stdout.write('"' + s + '"\n')


def uleb128(data, pos):
    result = shift = 0
    while True:
        if pos >= len(data):
            raise ValueError("ULEB128 runs past the end of the file")
        b = data[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if b < 0x80:
            return result, pos
        shift += 7
        if shift > 35:
            raise ValueError("ULEB128 too long")


def dex_strings(data):
    if len(data) < 0x70 or not data.startswith(b"dex\n") or data[7] != 0:
        raise ValueError("not a dex file")
    size, off = struct.unpack_from("<II", data, 0x38)
    if off + 4 * size > len(data):
        raise ValueError("string table outside the file")
    for i in range(size):
        (at,) = struct.unpack_from("<I", data, off + 4 * i)
        _utf16_len, start = uleb128(data, at)
        end = data.find(b"\0", start)
        if end < 0:
            raise ValueError("string without its 0 byte")
        # MUTF-8: a 0 char is C0 80, other characters as UTF-8 (surrogates may stand alone).
        yield data[start:end].replace(b"\xc0\x80", b"\0").decode("utf-8", "replace")


def elf_data_sections(data):
    """(offset, size) of each non-executable PROGBITS section, or None when this is not ELF."""
    if not data.startswith(b"\x7fELF") or len(data) < 0x34:
        return None
    cls, enc = data[4], data[5]
    e = "<" if enc == 1 else ">"
    if cls == 2:
        if len(data) < 0x40:
            return None
        shoff, = struct.unpack_from(e + "Q", data, 0x28)
        shentsize, shnum = struct.unpack_from(e + "HH", data, 0x3A)
        fmt = e + "IIQQQQ"
    else:
        shoff, = struct.unpack_from(e + "I", data, 0x20)
        shentsize, shnum = struct.unpack_from(e + "HH", data, 0x2E)
        fmt = e + "IIIIII"
    if shoff == 0 or shnum == 0 or shoff + shentsize * shnum > len(data):
        return None
    found = []
    for i in range(shnum):
        _name, typ, flags, _addr, offset, size = struct.unpack_from(fmt, data, shoff + i * shentsize)
        if typ == 1 and not flags & 0x4 and offset + size <= len(data):   # SHT_PROGBITS, not SHF_EXECINSTR
            found.append((offset, size))
    return found


PRINTABLE_RUN_AT_END = re.compile(rb"[\t\n\r\x20-\x7e\x80-\xff]+$")   # line breaks too: a string may be many lines


def c_strings(data):
    for piece in data.split(b"\0"):
        m = PRINTABLE_RUN_AT_END.search(piece)
        if m and len(m.group(0)) >= MIN_C_STRING:
            yield m.group(0).decode("utf-8", "replace")


def main():
    if len(sys.argv) != 2:
        sys.stderr.write("usage: apk-strings.py <file>\n")
        return 2
    path = sys.argv[1]
    with open(path, "rb") as f:
        data = f.read()
    try:
        if path.endswith(".dex"):
            for s in dex_strings(data):
                out(s)
        else:
            sections = elf_data_sections(data)
            for off, size in sections if sections is not None else [(0, len(data))]:
                for s in c_strings(data[off:off + size]):
                    out(s)
    except (ValueError, struct.error) as e:
        sys.stderr.write("apk-strings: %s: %s\n" % (path, e))
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
