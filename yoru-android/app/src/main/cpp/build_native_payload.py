#!/usr/bin/env python3
"""
Tsuyu build-time native payload encryptor.
Reads plain media_strings.def and emits encrypted C header for libc++_shared.so.
NO encryption in git source code — encryption happens strictly at build time.
The decryption key is mathematically split into 4 decoupled shares across different
subsystems (DSP recurrence, Codec matrix, Opaque predicate automaton, JNI slot geometry).
"""

import ast
import hashlib
import os
import struct
import sys

def calc_share1():
    s = 0x6A09E667F3BCC908
    out = []
    for _ in range(32):
        s = (s * 6364136223846793005 + 1442695040888963407) & 0xFFFFFFFFFFFFFFFF
        rot = ((s << 7) | (s >> (64 - 7))) & 0xFFFFFFFFFFFFFFFF
        b = ((s >> 33) ^ (s >> 17) ^ rot) & 0xFF
        out.append(b)
    return bytes(out)

FOURCC_TABLE = [
    0x61, 0x76, 0x63, 0x31, 0x68, 0x76, 0x63, 0x31,
    0x6d, 0x70, 0x34, 0x61, 0x76, 0x70, 0x30, 0x39,
    0x6f, 0x70, 0x75, 0x73, 0x61, 0x76, 0x30, 0x31,
    0x66, 0x6c, 0x61, 0x63, 0x61, 0x6c, 0x61, 0x63
]

def calc_share2():
    out = []
    for i in range(32):
        idx = (i * 13 + 7) & 31
        val = FOURCC_TABLE[idx] ^ ((i * 37 + 101) & 0xFF)
        out.append(val)
    return bytes(out)

def calc_share3():
    out = []
    state = 0x4B
    for i in range(32):
        x = (i * 2 + 1)
        p1 = 1 if ((x * x) % 8 == 1) else 0
        y = (i * i + i)
        p2 = 1 if (y % 2 == 0) else 0
        state = ((state * 3 + i * 7 + (p1 ^ p2) * 5 + 17) ^ 0xA5) & 0xFF
        out.append((state ^ ((i << 3) & 0xFF)) & 0xFF)
    return bytes(out)

def calc_share4():
    JNI_VERSION_1_6 = 0x00010006
    slots = [6, 215, 167, 172, 8, 14, 21, 33]
    out = []
    for i in range(32):
        slot = slots[i % len(slots)]
        v = ((slot * 0x1F15 + (JNI_VERSION_1_6 >> 16) + (i * 43)) ^ (slot >> 2)) & 0xFF
        out.append(v)
    return bytes(out)

def rotl32(v, c):
    return ((v << c) & 0xFFFFFFFF) | (v >> (32 - c))

def qr(s, a, b, c, d):
    s[a] = (s[a] + s[b]) & 0xFFFFFFFF
    s[d] = rotl32(s[d] ^ s[a], 16)
    s[c] = (s[c] + s[d]) & 0xFFFFFFFF
    s[b] = rotl32(s[b] ^ s[c], 12)
    s[a] = (s[a] + s[b]) & 0xFFFFFFFF
    s[d] = rotl32(s[d] ^ s[a], 8)
    s[c] = (s[c] + s[d]) & 0xFFFFFFFF
    s[b] = rotl32(s[b] ^ s[c], 7)

def chacha_block(key, counter, nonce):
    c0, c1, c2, c3 = 0x9E3779B9, 0x27182818, 0x14142135, 0x17320508
    k = list(struct.unpack("<8I", key))
    n = list(struct.unpack("<3I", nonce))
    init = [c0, c1, c2, c3] + k + [counter] + n
    s = list(init)
    for _ in range(10):
        qr(s, 0, 4, 8, 12); qr(s, 1, 5, 9, 13); qr(s, 2, 6, 10, 14); qr(s, 3, 7, 11, 15)
        qr(s, 0, 5, 10, 15); qr(s, 1, 6, 11, 12); qr(s, 2, 7, 8, 13); qr(s, 3, 4, 9, 14)
    out = [(s[i] + init[i]) & 0xFFFFFFFF for i in range(16)]
    return struct.pack("<16I", *out)

def crypt(data, key, nonce):
    out = bytearray()
    counter = 1
    for off in range(0, len(data), 64):
        blk = chacha_block(key, counter, nonce)
        chunk = data[off:off+64]
        for i in range(len(chunk)):
            out.append(chunk[i] ^ blk[i])
        counter += 1
    return bytes(out)

def main():
    if len(sys.argv) < 3:
        print(f"Usage: {sys.argv[0]} <media_strings.def> <output_header.h>")
        sys.exit(1)

    input_file = sys.argv[1]
    output_file = sys.argv[2]

    with open(input_file, "r", encoding="utf-8") as f:
        lines = f.readlines()

    strings = []
    for line in lines:
        line = line.strip()
        if not line or line.startswith("//") or line.startswith("/*") or line.startswith("*"):
            continue
        qs, qe = line.find('"'), line.rfind('"')
        if qs != -1 and qe > qs:
            strings.append(ast.literal_eval(line[qs:qe+1]))

    num = len(strings)
    str_bytes_list = [s.encode("utf-8") + b"\x00" for s in strings]
    offsets = []
    curr_off = 0
    for sb in str_bytes_list:
        offsets.append(curr_off)
        curr_off += len(sb)

    # Pack into single payload:
    # Header: uint32_t magic (0x54535955 = 'TSYU'), uint32_t count
    # uint32_t offsets[num]
    # uint32_t lengths[num]
    # bytes data[]
    header = struct.pack("<II", 0x54535955, num)
    for off in offsets:
        header += struct.pack("<I", off)
    for sb in str_bytes_list:
        header += struct.pack("<I", len(sb) - 1)

    packed_plain = header + b"".join(str_bytes_list)

    # Derive Master Key from 4 split shares
    s1, s2, s3, s4 = calc_share1(), calc_share2(), calc_share3(), calc_share4()
    master_key = bytes(a ^ b ^ c ^ d for a, b, c, d in zip(s1, s2, s3, s4))

    # Derive deterministic Nonce from payload hash
    nonce = hashlib.sha256(packed_plain).digest()[:12]

    # Encrypt
    ciphertext = crypt(packed_plain, master_key, nonce)

    # Format output C header
    blob_bytes_c = []
    for i in range(0, len(ciphertext), 16):
        chunk = ciphertext[i:i+16]
        blob_bytes_c.append("    " + ", ".join(f"0x{b:02x}" for b in chunk))
    blob_str = ",\n".join(blob_bytes_c)

    nonce_str = ", ".join(f"0x{b:02x}" for b in nonce)

    os.makedirs(os.path.dirname(os.path.abspath(output_file)), exist_ok=True)
    with open(output_file, "w", encoding="utf-8") as f:
        f.write("/* Auto-generated by build_native_payload.py at build time. DO NOT EDIT. */\n")
        f.write("#pragma once\n")
        f.write("#include <stdint.h>\n")
        f.write("#include <stddef.h>\n\n")
        f.write(f"#define MEDIA_BLOB_SIZE {len(ciphertext)}\n")
        f.write(f"#define MEDIA_STRING_COUNT {num}\n\n")
        f.write(f"static const uint8_t g_media_nonce[12] = {{\n    {nonce_str}\n}};\n\n")
        f.write(f"static const uint8_t g_media_blob[{len(ciphertext)}] = {{\n{blob_str}\n}};\n")

    print(f"[build_native_payload] Encrypted {num} strings ({len(ciphertext)} bytes) -> {output_file}")

if __name__ == "__main__":
    main()
