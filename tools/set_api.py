#!/usr/bin/env python3
"""Met les liens de VOTRE serveur (Bots.Business) dans l'application.

usage : python3 tools/set_api.py "LIEN_RECEIVE_EVENT" "LIEN_SSH_EVENT"

Les deux liens sont les webhooks publics copiés dans Bots.Business (commandes /receive-event et /ssh-event).
Le script les code dans app/src/main/java/com/spectre/vpn/Secrets.kt.
"""
import re, sys, base64
if len(sys.argv) != 3 or not sys.argv[1].startswith("https://") or not sys.argv[2].startswith("https://"):
    print(__doc__); sys.exit(1)
path = "app/src/main/java/com/spectre/vpn/Secrets.kt"
s = open(path, encoding="utf-8").read()
key = bytes((int(x) & 0xFF) for x in re.search(r"byteArrayOf\(([^)]*)\)", s).group(1).split(","))
def enc(v):
    b = v.encode()
    return base64.b64encode(bytes(b[i] ^ key[i % len(key)] for i in range(len(b)))).decode()
for name, val in (("API_URL", sys.argv[1]), ("SSH_API_URL", sys.argv[2])):
    s, n = re.subn(r'(val %s: String by lazy \{ d\(")[^"]+("\) \})' % name, lambda m: m.group(1) + enc(val) + m.group(2), s)
    if n != 1:
        print("introuvable :", name); sys.exit(1)
open(path, "w", encoding="utf-8").write(s)
print("OK : liens enregistrés dans Secrets.kt")
