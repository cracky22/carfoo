#!/usr/bin/env python3
import argparse
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import urllib.error
import urllib.request
from contextlib import closing
from flask import Flask, jsonify, request, send_from_directory

HERE = os.path.dirname(os.path.abspath(__file__))
WEB_DIR = os.path.join(HERE, "web")
DB = os.environ.get("CARFOO_DB", os.path.join(HERE, "carfoo.db"))
GITHUB_TOKEN = os.environ.get("GITHUB_TOKEN", "")
GITHUB_REPO = os.environ.get("GITHUB_REPO", "cracky22/carfoo")
MIN_PW = 8
USERNAME_RE = re.compile(r"^[A-Za-z0-9_.-]{3,32}$")

app = Flask(__name__)


_initialized_db = None


def init_db():
    global _initialized_db
    with closing(sqlite3.connect(DB)) as c:
        c.executescript(
            """create table if not exists users(name text primary key,salt text,pw text,is_admin integer not null default 0);
create table if not exists tokens(token text primary key,user text);
create table if not exists data(user text,kind text,id text,upd int,js text,primary key(user,kind,id));
create table if not exists settings(key text primary key,value text);"""
        )
        cols = [r[1] for r in c.execute("pragma table_info(users)").fetchall()]
        if "is_admin" not in cols:
            c.execute("alter table users add column is_admin integer not null default 0")
            c.execute("update users set is_admin=1 where lower(name)='admin'")
        c.execute("insert or ignore into settings(key,value) values('signup_enabled','1')")
        c.commit()
    _initialized_db = DB


def conn():
    if _initialized_db != DB:
        init_db()
    c = sqlite3.connect(DB)
    c.row_factory = sqlite3.Row
    return c


def hp(pw, salt):
    return hashlib.pbkdf2_hmac("sha256", pw.encode(), bytes.fromhex(salt), 200000).hex()


def get_setting(c, key, default=""):
    r = c.execute("select value from settings where key=?", (key,)).fetchone()
    return r["value"] if r else default


def set_setting(c, key, value):
    c.execute("replace into settings(key,value) values(?,?)", (key, str(value)))


def is_signup_enabled(c):
    return get_setting(c, "signup_enabled", "1") == "1"


def cur_user():
    tok = request.headers.get("Authorization", "")[7:]
    with closing(conn()) as c:
        r = c.execute("select user from tokens where token=?", (tok,)).fetchone()
        return r["user"] if r else None


def is_admin_user(c, user):
    if not user:
        return False
    r = c.execute("select is_admin from users where name=?", (user,)).fetchone()
    return bool(r and r["is_admin"])


def require_admin(c):
    tok = request.headers.get("Authorization", "")[7:]
    r = c.execute(
        "select u.name, u.is_admin from tokens t join users u on u.name=t.user where t.token=?",
        (tok,),
    ).fetchone()
    if not r:
        return None, (jsonify(error="auth"), 401)
    if not r["is_admin"]:
        return None, (jsonify(error="forbidden"), 403)
    return r["name"], None


@app.get("/")
def index():
    return send_from_directory(WEB_DIR, "index.html")


@app.get("/style.css")
def stylesheet():
    return send_from_directory(WEB_DIR, "style.css")


@app.get("/js/<path:filename>")
def js_asset(filename):
    return send_from_directory(os.path.join(WEB_DIR, "js"), filename)


@app.get("/api/config")
def config():
    with closing(conn()) as c:
        return jsonify(signupEnabled=is_signup_enabled(c), minPw=MIN_PW)


@app.post("/api/login")
def login():
    j = request.get_json(force=True, silent=True) or {}
    with closing(conn()) as c:
        r = c.execute("select * from users where name=?", (j.get("user", ""),)).fetchone()
        if not r or not hmac.compare_digest(r["pw"], hp(j.get("password", ""), r["salt"])):
            return jsonify(error="login"), 401
        t = secrets.token_hex(24)
        c.execute("insert into tokens values(?,?)", (t, r["name"]))
        c.commit()
    return jsonify(token=t, user=r["name"], isAdmin=bool(r["is_admin"]))


@app.post("/api/me")
def me():
    u = cur_user()
    if not u:
        return jsonify(error="auth"), 401
    with closing(conn()) as c:
        return jsonify(user=u, isAdmin=is_admin_user(c, u))


@app.post("/api/register")
def register():
    j = request.get_json(force=True, silent=True) or {}
    username = (j.get("user") or "").strip() if isinstance(j.get("user"), str) else ""
    password = j.get("password", "")
    if not isinstance(password, str):
        return jsonify(error="invalid"), 400
    if not USERNAME_RE.match(username):
        return jsonify(error="invalid_username"), 400
    if len(password) < MIN_PW:
        return jsonify(error="too_short", min=MIN_PW), 400
    with closing(conn()) as c:
        if not is_signup_enabled(c):
            return jsonify(error="signup_disabled"), 403
        if c.execute("select 1 from users where lower(name)=lower(?)", (username,)).fetchone():
            return jsonify(error="user_exists"), 409
        salt = secrets.token_hex(16)
        c.execute(
            "insert into users(name,salt,pw,is_admin) values(?,?,?,0)",
            (username, salt, hp(password, salt)),
        )
        t = secrets.token_hex(24)
        c.execute("insert into tokens values(?,?)", (t, username))
        c.commit()
    return jsonify(token=t, user=username, isAdmin=False), 201


@app.post("/api/sync")
def sync():
    u = cur_user()
    if not u:
        return jsonify(error="auth"), 401
    j = request.get_json(force=True, silent=True) or {}
    with closing(conn()) as c:
        for kind in ("cars", "entries"):
            for o in j.get(kind, []):
                r = c.execute(
                    "select upd from data where user=? and kind=? and id=?",
                    (u, kind, o["id"]),
                ).fetchone()
                if not r or o.get("upd", 0) > r["upd"]:
                    c.execute(
                        "replace into data values(?,?,?,?,?)",
                        (u, kind, o["id"], o.get("upd", 0), json.dumps(o)),
                    )
        c.commit()
        return jsonify(
            {
                k: [
                    json.loads(r["js"])
                    for r in c.execute(
                        "select js from data where user=? and kind=?", (u, k)
                    )
                ]
                for k in ("cars", "entries")
            }
        )


def purge_deleted_rows(c, user=None):
    if user is None:
        rows = c.execute("select user, kind, id, js from data").fetchall()
    else:
        rows = c.execute(
            "select user, kind, id, js from data where user=?", (user,)
        ).fetchall()
    to_delete = []
    counts = {"cars": 0, "entries": 0}
    for r in rows:
        try:
            obj = json.loads(r["js"])
        except Exception:
            continue
        if isinstance(obj, dict) and obj.get("del") is True:
            to_delete.append((r["user"], r["kind"], r["id"]))
            if r["kind"] in counts:
                counts[r["kind"]] += 1
    if to_delete:
        c.executemany("delete from data where user=? and kind=? and id=?", to_delete)
        c.commit()
    return counts


@app.post("/api/purge")
def purge():
    u = cur_user()
    if not u:
        return jsonify(error="auth"), 401
    with closing(conn()) as c:
        counts = purge_deleted_rows(c, u)
    return jsonify(ok=True, cars=counts["cars"], entries=counts["entries"], total=counts["cars"] + counts["entries"])


@app.post("/api/password")
def change_password():
    u = cur_user()
    if not u:
        return jsonify(error="auth"), 401
    j = request.get_json(force=True, silent=True) or {}
    old, new = j.get("old", ""), j.get("new", "")
    if not isinstance(old, str) or not isinstance(new, str):
        return jsonify(error="invalid"), 400
    if len(new) < MIN_PW:
        return jsonify(error="too_short", min=MIN_PW), 400
    with closing(conn()) as c:
        r = c.execute("select * from users where name=?", (u,)).fetchone()
        if not r or not hmac.compare_digest(r["pw"], hp(old, r["salt"])):
            return jsonify(error="wrong_password"), 403
        salt = secrets.token_hex(16)
        c.execute("update users set salt=?, pw=? where name=?", (salt, hp(new, salt), u))
        tok = request.headers.get("Authorization", "")[7:]
        c.execute("delete from tokens where user=? and token!=?", (u, tok))
        c.commit()
    return jsonify(ok=True)


@app.post("/api/feedback")
def feedback():
    u = cur_user()
    if not u:
        return jsonify(error="auth"), 401
    if not GITHUB_TOKEN:
        return jsonify(error="github_not_configured"), 503
    j = request.get_json(force=True, silent=True) or {}
    is_bug = j.get("isBug", False)
    title = j.get("title", "")
    body = j.get("body", "")
    if not isinstance(is_bug, bool) or not isinstance(title, str) or not isinstance(body, str):
        return jsonify(error="invalid"), 400
    title = title.strip()
    body = body.strip()
    if not title or not body or len(title) > 200 or len(body) > 5000:
        return jsonify(error="invalid_length"), 400
    label = "bug" if is_bug else "enhancement"
    payload = json.dumps(
        {
            "title": title,
            "body": f"{body}\n\n---\n_Eingereicht über carfoo von `{u}`_",
            "labels": [label],
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        f"https://api.github.com/repos/{GITHUB_REPO}/issues",
        data=payload,
        method="POST",
        headers={
            "Authorization": f"Bearer {GITHUB_TOKEN}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "carfoo-backend",
            "Content-Type": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            data = json.loads(resp.read().decode("utf-8"))
        return jsonify(ok=True, number=data.get("number"), url=data.get("html_url")), 201
    except urllib.error.HTTPError as e:
        return jsonify(error=f"github_http_{e.code}"), 502
    except urllib.error.URLError:
        return jsonify(error="github_unreachable"), 502


@app.post("/api/admin/users")
def admin_list_users():
    with closing(conn()) as c:
        _, err = require_admin(c)
        if err:
            return err
        rows = c.execute("select name, is_admin from users order by lower(name)").fetchall()
        token_counts = {
            r["user"]: r["cnt"]
            for r in c.execute("select user, count(*) as cnt from tokens group by user").fetchall()
        }
        stats = {
            r["name"]: {"cars": 0, "entries": 0, "deleted": 0}
            for r in rows
        }
        for r in c.execute("select user, kind, js from data").fetchall():
            st = stats.get(r["user"])
            if st is None:
                continue
            try:
                obj = json.loads(r["js"])
            except Exception:
                obj = {}
            if isinstance(obj, dict) and obj.get("del") is True:
                st["deleted"] += 1
            elif r["kind"] == "cars":
                st["cars"] += 1
            elif r["kind"] == "entries":
                st["entries"] += 1
        users = [
            {
                "name": r["name"],
                "isAdmin": bool(r["is_admin"]),
                "carsCount": stats[r["name"]]["cars"],
                "entriesCount": stats[r["name"]]["entries"],
                "deletedCount": stats[r["name"]]["deleted"],
                "tokensCount": token_counts.get(r["name"], 0),
            }
            for r in rows
        ]
        return jsonify(users=users, signupEnabled=is_signup_enabled(c))


@app.post("/api/admin/users/create")
def admin_create_user():
    j = request.get_json(force=True, silent=True) or {}
    username = (j.get("user") or "").strip() if isinstance(j.get("user"), str) else ""
    password = j.get("password", "")
    make_admin = bool(j.get("isAdmin", False))
    if not isinstance(password, str):
        return jsonify(error="invalid"), 400
    if not USERNAME_RE.match(username):
        return jsonify(error="invalid_username"), 400
    if len(password) < MIN_PW:
        return jsonify(error="too_short", min=MIN_PW), 400
    with closing(conn()) as c:
        _, err = require_admin(c)
        if err:
            return err
        if c.execute("select 1 from users where lower(name)=lower(?)", (username,)).fetchone():
            return jsonify(error="user_exists"), 409
        salt = secrets.token_hex(16)
        c.execute(
            "insert into users(name,salt,pw,is_admin) values(?,?,?,?)",
            (username, salt, hp(password, salt), 1 if make_admin else 0),
        )
        c.commit()
    return jsonify(ok=True, user=username, isAdmin=make_admin), 201


@app.post("/api/admin/users/password")
def admin_reset_password():
    j = request.get_json(force=True, silent=True) or {}
    target = j.get("user", "")
    password = j.get("password", "")
    if not isinstance(target, str) or not isinstance(password, str) or not target:
        return jsonify(error="invalid"), 400
    if len(password) < MIN_PW:
        return jsonify(error="too_short", min=MIN_PW), 400
    with closing(conn()) as c:
        admin, err = require_admin(c)
        if err:
            return err
        if not c.execute("select 1 from users where name=?", (target,)).fetchone():
            return jsonify(error="not_found"), 404
        salt = secrets.token_hex(16)
        c.execute("update users set salt=?, pw=? where name=?", (salt, hp(password, salt), target))
        if target == admin:
            tok = request.headers.get("Authorization", "")[7:]
            c.execute("delete from tokens where user=? and token!=?", (target, tok))
        else:
            c.execute("delete from tokens where user=?", (target,))
        c.commit()
    return jsonify(ok=True)


@app.post("/api/admin/users/role")
def admin_set_role():
    j = request.get_json(force=True, silent=True) or {}
    target = j.get("user", "")
    make_admin = j.get("isAdmin")
    if not isinstance(target, str) or not isinstance(make_admin, bool) or not target:
        return jsonify(error="invalid"), 400
    with closing(conn()) as c:
        admin, err = require_admin(c)
        if err:
            return err
        r = c.execute("select is_admin from users where name=?", (target,)).fetchone()
        if not r:
            return jsonify(error="not_found"), 404
        if not make_admin:
            if target == admin:
                return jsonify(error="cannot_demote_self"), 400
            admin_count = c.execute("select count(*) as cnt from users where is_admin=1").fetchone()["cnt"]
            if r["is_admin"] and admin_count <= 1:
                return jsonify(error="last_admin"), 400
        c.execute("update users set is_admin=? where name=?", (1 if make_admin else 0, target))
        c.commit()
    return jsonify(ok=True, user=target, isAdmin=make_admin)


@app.post("/api/admin/users/delete")
def admin_delete_user():
    j = request.get_json(force=True, silent=True) or {}
    target = j.get("user", "")
    if not isinstance(target, str) or not target:
        return jsonify(error="invalid"), 400
    with closing(conn()) as c:
        admin, err = require_admin(c)
        if err:
            return err
        if target == admin:
            return jsonify(error="cannot_delete_self"), 400
        r = c.execute("select is_admin from users where name=?", (target,)).fetchone()
        if not r:
            return jsonify(error="not_found"), 404
        for t in ("users where name", "tokens where user", "data where user"):
            c.execute(f"delete from {t}=?", (target,))
        c.commit()
    return jsonify(ok=True)


@app.post("/api/admin/users/purge")
def admin_purge_users():
    j = request.get_json(force=True, silent=True) or {}
    target = j.get("user")
    if target is not None and (not isinstance(target, str) or not target):
        return jsonify(error="invalid"), 400
    with closing(conn()) as c:
        _, err = require_admin(c)
        if err:
            return err
        if target and not c.execute("select 1 from users where name=?", (target,)).fetchone():
            return jsonify(error="not_found"), 404
        counts = purge_deleted_rows(c, target)
    return jsonify(
        ok=True,
        cars=counts["cars"],
        entries=counts["entries"],
        total=counts["cars"] + counts["entries"],
    )


@app.post("/api/admin/settings")
def admin_update_settings():
    j = request.get_json(force=True, silent=True) or {}
    signup = j.get("signupEnabled")
    if not isinstance(signup, bool):
        return jsonify(error="invalid"), 400
    with closing(conn()) as c:
        _, err = require_admin(c)
        if err:
            return err
        set_setting(c, "signup_enabled", "1" if signup else "0")
        c.commit()
    return jsonify(ok=True, signupEnabled=signup)


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("--host", default="0.0.0.0")
    a.add_argument("--port", type=int, default=8080)
    x = a.parse_args()
    init_db()
    app.run(host=x.host, port=x.port)
