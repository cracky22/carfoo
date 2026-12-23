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
    T = "";
    localStorage.t = "";
    draw();
    throw 0;
  }
  if (!r.ok) throw r.status;
  return r.json();
}

async function sync(a = {}) {
  D = await api("sync", { cars: a.cars || [], entries: a.entries || [] });
  draw();
}

async function login() {
  try {
    const r = await api("login", { user: $("#u").value, password: $("#pw").value }, 1);
    T = r.token;
    localStorage.t = T;
    await sync();
  } catch (e) {
    $("#err").textContent = "Login fehlgeschlagen";
  }
}

async function changePw() {
  const o = $("#pwo").value,
    n = $("#pwn").value,
    n2 = $("#pwn2").value,
    m = $("#pwm");
  m.style.color = "var(--err)";
  if (n != n2) return void (m.textContent = "Neue Passwörter stimmen nicht überein");
  if (n.length < 8) return void (m.textContent = "Mindestens 8 Zeichen (⌐■_■)");
  try {
    await api("password", { old: o, new: n }, 1);
    pwOpen = false;
    draw();
    alert("Passwort geändert. Andere Geräte müssen sich neu anmelden, sry (⚆_⚆)");
  } catch (e) {
    m.textContent = e == 403 ? "Aktuelles Passwort falsch" : e == 400 ? "Passwort zu kurz" : "Fehler (else)";
  }
}
