#!/usr/bin/env python3
"""Encode une valeur pour Secrets.kt.
usage: encode_secret.py "valeur" "k1,k2,..."   (k = octets de KEY dans Secrets.kt, valeurs signées ou 0-255)
"""
import sys, base64
if len(sys.argv) < 3:
    print(__doc__)
    sys.exit(1)
key = bytes((int(x) & 0xFF) for x in sys.argv[2].replace(" ", "").split(","))
b = sys.argv[1].encode()
print(base64.b64encode(bytes(b[i] ^ key[i % len(key)] for i in range(len(b)))).decode())
