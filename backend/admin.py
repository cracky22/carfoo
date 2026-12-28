#!/usr/bin/env python3
# user management: python admin.py add <name> [--admin] / passwd <name> / admin <name> [on|off] / del <name> / list / purge [name]
import sys, secrets, getpass
from server import conn, hp, purge_deleted_rows


def setpw(c, name, is_admin=None):
    pw = getpass.getpass("Passwort: ")
    if pw != getpass.getpass("Wiederholen: "):
        sys.exit("Passwörter !gleich")
    s = secrets.token_hex(16)
    if is_admin is None:
        c.execute("update users set salt=?, pw=? where name=?", (s, hp(pw, s), name))
    else:
        c.execute(
            "insert into users(name,salt,pw,is_admin) values(?,?,?,?)",
            (name, s, hp(pw, s), 1 if is_admin else 0),
        )
    c.commit()


cmd = sys.argv[1] if len(sys.argv) > 1 else ""
c = conn()
if cmd == "list":
    for r in c.execute("select name, is_admin from users order by lower(name)"):
        tag = " [admin]" if r["is_admin"] else ""
        print(f"{r['name']}{tag}")
elif cmd in ("add", "passwd") and len(sys.argv) > 2:
    name = sys.argv[2]
    exists = c.execute("select 1 from users where name=?", (name,)).fetchone()
    if cmd == "add":
        if exists:
            sys.exit("existiert schon")
        make_admin = "--admin" in sys.argv[3:]
        setpw(c, name, is_admin=make_admin)
    else:
        if not exists:
            sys.exit("unbekannt")
        setpw(c, name, is_admin=None)
    print("ok")
elif cmd == "admin" and len(sys.argv) > 2:
    name = sys.argv[2]
    row = c.execute("select is_admin from users where name=?", (name,)).fetchone()
    if not row:
        sys.exit("unbekannt")
    val = sys.argv[3].lower() if len(sys.argv) > 3 else "on"
    if val in ("on", "1", "true", "yes"):
        new_flag = 1
    elif val in ("off", "0", "false", "no"):
        new_flag = 0
    else:
        sys.exit("nutze: on | off")
    c.execute("update users set is_admin=? where name=?", (new_flag, name))
    c.commit()
    print("admin" if new_flag else "user")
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
