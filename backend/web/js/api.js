const $ = (s) => document.querySelector(s),
  esc = (s) =>
    String(s ?? "").replace(
      /[&<>"']/g,
      (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]),
    ),
  f = (n, d = 2) =>
    Number(n).toLocaleString("de-DE", {
      minimumFractionDigits: d,
      maximumFractionDigits: d,
    }),
  dt = (t) => new Date(t).toLocaleDateString("de-DE"),
  isoDate = (t) => {
    const d = new Date(t || Date.now());
    return (
      d.getFullYear() +
      "-" +
      String(d.getMonth() + 1).padStart(2, "0") +
      "-" +
      String(d.getDate()).padStart(2, "0")
    );
  },
  num = (v) => {
    v = parseFloat(String(v).replace(",", "."));
    return isNaN(v) ? null : v;
  },
  uid = () =>
    ([1e7] + -1e3 + -4e3 + -8e3 + -1e11).replace(/[018]/g, (c) =>
      (c ^ ((Math.random() * 16) >> (c / 4))).toString(16),
    );

async function api(p, b, a) {
  const r = await fetch("api/" + p, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: "Bearer " + T,
    },
    body: JSON.stringify(b || {}),
  });
  if (r.status == 401 && !a) {
    logout();
    throw 0;
  }
  if (!r.ok) {
    if (a) {
      let err = "";
      try {
        err = (await r.json()).error || "";
      } catch {}
      const e = new Error(err || String(r.status));
      e.status = r.status;
      e.code = err;
      throw e;
    }
    throw r.status;
  }
  return r.json();
}

async function fetchAuthConfig() {
  try {
    const r = await fetch("api/config");
    if (!r.ok) return;
    const cfg = await r.json();
    authConfig = {
      signupEnabled: !!cfg.signupEnabled,
      minPw: cfg.minPw || 8,
    };
    if (!authConfig.signupEnabled && authMode == "signup") authMode = "login";
    if (!T) draw();
  } catch {}
}

async function fetchMe() {
  if (!T) return;
  try {
    const r = await api("me", {}, 1);
    me = { user: r.user, isAdmin: !!r.isAdmin };
    if (!me.isAdmin) adminOpen = false;
  } catch (e) {
    if (e && e.status == 401) logout();
  }
}

async function sync(a = {}) {
  D = await api("sync", { cars: a.cars || [], entries: a.entries || [] });
  draw();
}

function logout() {
  T = "";
  localStorage.t = "";
  me = { user: "", isAdmin: false };
  adminOpen = false;
  adminUsers = [];
  adminMsg = "";
  adminMsgOk = false;
  pwOpen = false;
  draw();
}

async function login() {
  try {
    const r = await api("login", { user: $("#u").value, password: $("#pw").value }, 1);
    T = r.token;
    localStorage.t = T;
    me = { user: r.user || $("#u").value, isAdmin: !!r.isAdmin };
    adminOpen = false;
    pwOpen = false;
    await sync();
  } catch (e) {
    const el = $("#err");
    if (el) el.textContent = "Login fehlgeschlagen";
  }
}

async function signup() {
  const user = ($("#su")?.value || "").trim(),
    pw = $("#spw")?.value || "",
    pw2 = $("#spw2")?.value || "",
    el = $("#err");
  if (!/^[A-Za-z0-9_.-]{3,32}$/.test(user)) {
    return void (el.textContent = "Benutzername: 3–32 Zeichen (A–Z, 0–9, _, ., -)");
  }
  if (pw != pw2) {
    return void (el.textContent = "Passwörter stimmen nicht überein");
  }
  if (pw.length < authConfig.minPw) {
    return void (el.textContent = `Passwort mindestens ${authConfig.minPw} Zeichen`);
  }
  try {
    const r = await api("register", { user, password: pw }, 1);
    T = r.token;
    localStorage.t = T;
    me = { user: r.user || user, isAdmin: !!r.isAdmin };
    authMode = "login";
    adminOpen = false;
    pwOpen = false;
    await sync();
  } catch (e) {
    const code = e && e.code;
    el.textContent =
      code == "user_exists"
        ? "Benutzername ist bereits vergeben"
        : code == "signup_disabled"
          ? "Registrierung ist derzeit deaktiviert"
          : code == "invalid_username"
            ? "Ungültiger Benutzername (3–32 Zeichen: A–Z, 0–9, _, ., -)"
            : code == "too_short"
              ? `Passwort mindestens ${authConfig.minPw} Zeichen`
              : "Registrierung fehlgeschlagen";
  }
}

async function changePw() {
  const o = $("#pwo").value,
    n = $("#pwn").value,
    n2 = $("#pwn2").value,
    m = $("#pwm");
  m.style.color = "var(--err)";
  if (n != n2) return void (m.textContent = "Neue Passwörter stimmen nicht überein");
  if (n.length < authConfig.minPw)
    return void (m.textContent = `Mindestens ${authConfig.minPw} Zeichen (⌐■_■)`);
  try {
    await api("password", { old: o, new: n }, 1);
    pwOpen = false;
    draw();
    alert("Passwort geändert. Andere Geräte müssen sich neu anmelden, sry (⚆_⚆)");
  } catch (e) {
    const st = e && e.status ? e.status : e;
    m.textContent =
      st == 403 ? "Aktuelles Passwort falsch" : st == 400 ? "Passwort zu kurz" : "Fehler (else)";
  }
}
