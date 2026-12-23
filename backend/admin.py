#!/usr/bin/env python3
# user management: python admin.py add / passwd / del / list / purge [name]
import sys, secrets, getpass
from server import conn, hp, purge_deleted_rows


def setpw(c, name):
    pw = getpass.getpass("Passwort: ")
    if pw != getpass.getpass("Wiederholen: "):
        sys.exit("Passwörter !gleich")
    s = secrets.token_hex(16)
    c.execute("replace into users values(?,?,?)", (name, s, hp(pw, s)))
    c.commit()


cmd = sys.argv[1] if len(sys.argv) > 1 else ""
c = conn()
if cmd == "list":
    for r in c.execute("select name from users"):
        print(r["name"])
elif cmd in ("add", "passwd") and len(sys.argv) > 2:
    exists = c.execute("select 1 from users where name=?", (sys.argv[2],)).fetchone()
    if cmd == "add" and exists:
        sys.exit("existiert schon")
    if cmd == "passwd" and not exists:
        sys.exit("unbekannt")
    setpw(c, sys.argv[2])
    print("ok")
elif cmd == "del" and len(sys.argv) > 2:
    n = sys.argv[2]
    for t in ("users where name", "tokens where user", "data where user"):
        c.execute(f"delete from {t}=?", (n,))
    c.commit()
    print("gelöscht")
elif cmd == "purge":
    target = sys.argv[2] if len(sys.argv) > 2 else None
    if target and not c.execute("select 1 from users where name=?", (target,)).fetchone():
        sys.exit("unbekannt")
    counts = purge_deleted_rows(c, target)
    scope = f" für {target}" if target else ""
    print(f"entfernt{scope}: {counts['cars']} Autos, {counts['entries']} Einträge")
else:
    print(__doc__)
