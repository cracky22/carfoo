#!/usr/bin/env python3
import argparse
import hashlib
import hmac
import json
import os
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

app = Flask(__name__)


_initialized_db = None


def init_db():
    global _initialized_db
    with closing(sqlite3.connect(DB)) as c:
        c.executescript(
            """create table if not exists users(name text primary key,salt text,pw text);
create table if not exists tokens(token text primary key,user text);
create table if not exists data(user text,kind text,id text,upd int,js text,primary key(user,kind,id));"""
        )
    _initialized_db = DB


def conn():
    if _initialized_db != DB:
        init_db()
    c = sqlite3.connect(DB)
    c.row_factory = sqlite3.Row
    return c


def hp(pw, salt):
    return hashlib.pbkdf2_hmac("sha256", pw.encode(), bytes.fromhex(salt), 200000).hex()


def cur_user():
    tok = request.headers.get("Authorization", "")[7:]
    with closing(conn()) as c:
        r = c.execute("select user from tokens where token=?", (tok,)).fetchone()
        return r["user"] if r else None


@app.get("/")
def index():
    return send_from_directory(WEB_DIR, "index.html")


@app.get("/style.css")
def stylesheet():
    return send_from_directory(WEB_DIR, "style.css")


@app.get("/js/<path:filename>")
def js_asset(filename):
    return send_from_directory(os.path.join(WEB_DIR, "js"), filename)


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
    return jsonify(token=t)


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


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("--host", default="0.0.0.0")
    a.add_argument("--port", type=int, default=8080)
    x = a.parse_args()
    init_db()
    app.run(host=x.host, port=x.port)
