let T = localStorage.t || "",
  D = { cars: [], entries: [] },
  sel = localStorage.sel || "",
  met = "cons",
  selPt = -1,
  manualReviewYear = null,
  editingRem = null,
  editingCar = false,
  editingEntryId = null,
  pwOpen = false,
  me = { user: "", isAdmin: false },
  authMode = "login",
  authConfig = { signupEnabled: true, minPw: 8 };

const FUEL_TYPES = ["Super E5", "Super E10", "Super Plus", "Diesel", "LPG", "Elektro"];
const ELECTRIC_FUEL = "Elektro";

function isElectric(car) {
  return !!car && car.fuel == ELECTRIC_FUEL;
}

function energyUnit(car) {
  return isElectric(car) ? "kWh" : "L";
}

function consUnit(car) {
  return isElectric(car) ? "kWh/100km" : "L/100km";
}

function priceUnit(car) {
  return isElectric(car) ? "€/kWh" : "€/L";
}

function priceLabel(car) {
  return isElectric(car) ? "kWh-Preis" : "Literpreis";
}

function capacityPlaceholder(fuel) {
  return fuel == ELECTRIC_FUEL ? "Akkugröße (kWh)" : "Tankgröße (L)";
}

function allowedFuels(car) {
  if (car.fuel == "Super E10") return ["Super E10", "Super E5"];
  if (car.fuel == "Super E5" && car.canUseE10) return ["Super E5", "Super E10"];
  return [car.fuel];
}

function carFuelSummary(car) {
  if (car.fuel == "Super E5" && car.canUseE10) return "Super E5 / E10";
  if (car.fuel == "Super E10") return "Super E10 / E5";
  return car.fuel;
}

function entryFuelLabel(car, e) {
  return e.fuel || car.fuel;
}

function fuelOptionsForEntry(car, e) {
  const opts = [...allowedFuels(car)];
  if (e && e.fuel && !opts.includes(e.fuel)) opts.push(e.fuel);
  return opts;
}

function fuelSelectOptions(selected) {
  return FUEL_TYPES.map((x) => `<option ${x == selected ? "selected" : ""}>${esc(x)}</option>`).join("");
}

function renderStatsCard(car, s) {
  const ev = isElectric(car);
  const C = (t, v, k) =>
      `<div class="s ${met == k ? "on" : ""}" onclick="met='${k}';selPt=-1;draw()"><small>${t}</small><b>${v}</b></div>`,
    n = (v, u, d = 2) => (v == null ? "–" : f(v, d) + " " + u);
  const days =
    s.rem != null && s.perDay > 0
      ? " · " + dt(Date.now() + (s.rem / s.perDay) * MS_PER_DAY)
      : "";
  return `<div class=card><div id=sv style="color:var(--p);font-weight:600;min-height:24px"></div><canvas id=cv></canvas><div class=g>${C("Ø Verbrauch", n(s.avg, consUnit(car)), "cons")}${C("Ø " + priceLabel(car), n(s.ppl.length ? s.ppl.reduce((a, p) => a + p[1], 0) / s.ppl.length : null, priceUnit(car), 3), "ppl")}${C("Kosten gesamt", n(s.tot, "€"), "cost")}${C("Kosten pro km", n(s.perKm, "€"), "cost")}${C(ev ? "Nächstes Laden" : "Nächstes Tanken", s.refuel != null ? "in ~" + f(Math.max(0, s.refuel), 0) + " km" : "–", "km")}${C(ev ? "Akku leer ca." : "Tank leer ca.", s.rem != null ? "in ~" + f(Math.max(0, s.rem), 0) + " km" + days : "–", "km")}</div></div>`;
}

function renderEntryForm(car) {
  const ev = isElectric(car);
  const opts = allowedFuels(car);
  const fuelField =
    opts.length > 1
      ? `<select id=efuel>${opts.map((x) => `<option ${x == car.fuel ? "selected" : ""}>${esc(x)}</option>`).join("")}</select>`
      : "";
  const catOpts = (ev ? ["Reifen", "Reparatur", "TÜV", "Sonstiges"] : ["Reifen", "Reparatur", "Ölwechsel", "TÜV", "Sonstiges"])
    .map((c) => `<option>${c}`)
    .join("");
  return `<div class=card><b>Neuer Eintrag</b><select id=et onchange=ef()><option value=fuel>${ev ? "Laden" : "Tanken"}<option value=reading>Ablesung<option value=expense>Ausgabe</select><input id=ek placeholder="Kilometerstand" inputmode=numeric value=${curKm(car)}><input id=ed type=date value=${isoDate()}><span id=ff>${fuelField}<input id=el placeholder="${ev ? "Geladen (kWh)" : "Liter"}" inputmode=decimal><input id=eg placeholder="Gesamtpreis (€)" inputmode=decimal><input id=ep placeholder="${priceLabel(car)} (€)" inputmode=decimal><label style=display:flex;gap:8px;align-items:center><input type=checkbox id=ev checked style=width:auto> ${ev ? "Voll geladen" : "Voll getankt"}</label><small>Zwei der drei Werte genügen. Ohne Haken = ${ev ? "Teilladung: Verbrauch wird erst ab der nächsten Vollladung berechnet." : "Teilbetankung: Verbrauch wird erst ab der nächsten Volltankung berechnet."}</small></span><span id=fx hidden><select id=ec>${catOpts}</select><input id=eg2 placeholder="Kosten (€)" inputmode=decimal><input id=en placeholder=Notiz></span><button onclick=addE()>Speichern</button></div>`;
}

function renderEntriesTable(car, s) {
  const ev = isElectric(car);
  const rows = D.entries
    .filter((e) => e.carId == sel && !e.del)
    .sort((a, b) => day(b.date) - day(a.date) || b.km - a.km)
    .map((e) => {
      const fopts = e.type == "fuel" ? fuelOptionsForEntry(car, e) : [];
      const isEditing = editingEntryId == e.id && e.type == "fuel";
      const title =
        e.type == "expense"
          ? esc(e.cat)
          : e.type == "fuel"
            ? isEditing
              ? `<select id=eef style="width:auto;display:inline-block" onchange="saveEntryFuel('${esc(e.id)}',this.value)">${fopts.map((x) => `<option ${x == entryFuelLabel(car, e) ? "selected" : ""}>${esc(x)}</option>`).join("")}</select>`
              : esc(entryFuelLabel(car, e))
            : "Ablesung";
      const editBtn =
        e.type == "fuel" && fopts.length > 1
          ? `<button class=x onclick="editingEntryId=editingEntryId=='${esc(e.id)}'?null:'${esc(e.id)}';draw()">✎</button>`
          : "";
      return `<tr><td>${{ fuel: ev ? "⚡" : "⛽", reading: "🔢", expense: "🔧" }[e.type]}</td><td><b>${title}</b><br><small>${f(e.km, 0)} km${e.type == "fuel" ? (s.consMap[e.id] != null ? " · " + f(s.consMap[e.id]) + " " + consUnit(car) : e.full === false ? " · " + (ev ? "Teilladung" : "Teilbetankung") : "") + " · " + f(e.liters) + " " + energyUnit(car) + " · " + f(e.total / e.liters, 3) + " " + priceUnit(car) : ""} ${esc(e.note || "")}</small></td><td style=text-align:right>${e.total ? f(e.total) + " €" : ""}<br><small>${dt(e.date)}</small></td><td style="white-space:nowrap">${editBtn}<button class=x onclick="del('${esc(e.id)}')">✕</button></td></tr>`;
    })
    .join("");
  return `<div class=card><table>${rows}</table></div>`;
}

function draw() {
  const A = $("#app");
  if (!T) {
    const showTabs = authConfig.signupEnabled;
    const isSignup = showTabs && authMode == "signup";
    const tabs = showTabs
      ? `<div class=tabs><button class="${isSignup ? "" : "on"}" onclick="authMode='login';draw()">Anmelden</button><button class="${isSignup ? "on" : ""}" onclick="authMode='signup';draw()">Registrieren</button></div>`
      : "";
    const form = isSignup
      ? `<input id=su placeholder="Benutzername (3–32 Zeichen)" autocomplete=username><input id=spw type=password placeholder="Passwort (min. ${authConfig.minPw} Zeichen)" autocomplete=new-password><input id=spw2 type=password placeholder="Passwort wiederholen" autocomplete=new-password><button onclick=signup()>Konto erstellen</button>`
      : `<input id=u placeholder=Benutzer autocomplete=username><input id=pw type=password placeholder=Passwort autocomplete=current-password><button onclick=login()>Anmelden</button>`;
    A.innerHTML = `<main><div class=card style="max-width:360px;margin:12vh auto"><h2>carfoo</h2>${tabs}${form}<p id=err class=msg></p></div></main>`;
    return;
  }
  const cars = D.cars.filter((c) => !c.del);
  if (!cars.find((c) => c.id == sel)) sel = cars[0]?.id || "";
  localStorage.sel = sel;
  const car = cars.find((c) => c.id == sel);
  const autoYear = yearReviewTarget();
  const activeReviewYear = autoYear || manualReviewYear;
  let h = `<header><b style="font-size:1.3em">carfoo</b><select onchange="sel=this.value;selPt=-1;editingRem=null;editingCar=false;editingEntryId=null;draw()">${cars.map((c) => `<option value=${esc(c.id)} ${c.id == sel ? "selected" : ""}>${esc(c.name)}</option>`).join("")}</select>${car ? esc(carFuelSummary(car)) + " · " + f(curKm(car), 0) + " km" : ""}<span style=flex:1></span>${car ? `<button class="sm sec" onclick="editingCar=!editingCar;draw()">Auto bearbeiten</button><button class=sm onclick="toggleReview()">Rückblick</button>` : ""}${me.isAdmin ? `<button class="sm sec" onclick="toggleAdmin()">Admin</button>` : ""}<button class="sm sec" onclick="pwOpen=!pwOpen;draw()">Passwort</button><button onclick="logout()">Abmelden</button></header><main>`;
  if (adminOpen && me.isAdmin) h += renderAdminPanel();
  if (pwOpen)
    h += `<div class=card><b>Passwort ändern</b><input id=pwo type=password placeholder="Aktuelles Passwort" autocomplete=current-password><input id=pwn type=password placeholder="Neues Passwort (min. ${authConfig.minPw} Zeichen)" autocomplete=new-password><input id=pwn2 type=password placeholder="Neues Passwort wiederholen" autocomplete=new-password><div class=row><button onclick=changePw()>Speichern</button><button class="sm sec" onclick="pwOpen=false;draw()">Abbrechen</button></div><p id=pwm></p></div>`;
  if (car && editingCar)
    h += `<div class=card><b>Auto bearbeiten</b><input id=ecn placeholder=Name value="${esc(car.name)}"><select id=ecf onchange="toggleE10Option('ec')">${fuelSelectOptions(car.fuel)}</select><label id=ece10w style="display:${car.fuel == "Super E5" ? "flex" : "none"};gap:8px;align-items:center"><input type=checkbox id=ece10 ${car.canUseE10 ? "checked" : ""} style=width:auto> Kann auch Super E10 tanken</label><small id=ece10h ${car.fuel == "Super E10" ? "" : "hidden"}>Kann automatisch auch Super E5 tanken.</small><input id=ect placeholder="${capacityPlaceholder(car.fuel)}" inputmode=decimal value="${car.tank || ""}"><input id=eck placeholder=Kilometerstand inputmode=numeric value="${car.km || 0}"><div class=row><button onclick=saveCar()>Speichern</button><button class="sm sec" onclick="editingCar=false;draw()">Abbrechen</button></div></div>`;
  if (car && activeReviewYear) h += renderYearReviewCard(car, activeReviewYear, autoYear);
  if (car) h += renderReminderAlertBanner(car);
  h += `<details class=card><summary>Auto hinzufügen</summary><input id=cn placeholder=Name><select id=cf onchange="toggleE10Option('c')">${fuelSelectOptions("Super E5")}</select><label id=ce10w style="display:flex;gap:8px;align-items:center"><input type=checkbox id=ce10 style=width:auto> Kann auch Super E10 tanken</label><small id=ce10h hidden>Kann automatisch auch Super E5 tanken.</small><input id=ct placeholder="${capacityPlaceholder("Super E5")}" inputmode=decimal><input id=ck placeholder=Kilometerstand inputmode=numeric><button onclick=addCar()>Speichern</button></details>`;
  if (car) {
    const s = calc();
    h += renderStatsCard(car, s);
    h += renderRemindersCard(car);
    h += renderEntryForm(car);
    h += renderEntriesTable(car, s);
  }
  A.innerHTML = h + "</main>";
  if (car) chart();
}

function ef() {
  const x = $("#et").value == "expense";
  $("#ff").hidden = $("#et").value != "fuel";
  $("#fx").hidden = !x;
}

function toggleE10Option(prefix) {
  const fval = $("#" + prefix + "f").value;
  $("#" + prefix + "e10w").style.display = fval == "Super E5" ? "flex" : "none";
  $("#" + prefix + "e10h").hidden = fval != "Super E10";
  if (fval != "Super E5") $("#" + prefix + "e10").checked = false;
  const tankInput = $("#" + prefix + "t");
  if (tankInput) tankInput.placeholder = capacityPlaceholder(fval);
}

function addCar() {
  if (!$("#cn").value) return;
  const fuel = $("#cf").value;
  const c = {
    id: uid(),
    name: $("#cn").value,
    fuel,
    canUseE10: fuel == "Super E5" && $("#ce10").checked,
    tank: num($("#ct").value) || 0,
    km: parseInt($("#ck").value) || 0,
    reminders: [],
    upd: Date.now(),
    del: false,
  };
  sel = c.id;
  sync({ cars: [c] });
}

function saveCar() {
  const car = D.cars.find((c) => c.id == sel);
  if (!car || !$("#ecn").value) return;
  const fuel = $("#ecf").value;
  const updated = {
    ...car,
    name: $("#ecn").value,
    fuel,
    canUseE10: fuel == "Super E5" && $("#ece10").checked,
    tank: num($("#ect").value) || 0,
    km: parseInt($("#eck").value) || 0,
    upd: Date.now(),
  };
  editingCar = false;
  sync({ cars: [updated] });
}

function saveEntryFuel(id, fuel) {
  const e = D.entries.find((x) => x.id == id);
  if (!e) return;
  editingEntryId = null;
  sync({ entries: [{ ...e, fuel, upd: Date.now() }] });
}

function addE() {
  const car = D.cars.find((c) => c.id == sel),
    t = $("#et").value,
    km = parseInt($("#ek").value);
  if (isNaN(km)) return;
  let l = 0,
    g = 0;
  if (t == "fuel") {
    const a = num($("#el").value),
      b = num($("#eg").value),
      p = num($("#ep").value);
    if (a && b) {
      l = a;
      g = b;
    } else if (a && p) {
      l = a;
      g = a * p;
    } else if (b && p) {
      l = b / p;
      g = b;
    } else return alert("Zwei Werte nötig");
  }
  if (t == "expense") {
    g = num($("#eg2").value);
    if (g == null) return;
  }
  const eDate = $("#ed").value ? new Date($("#ed").value + "T12:00").getTime() : Date.now();
  const cat = t == "expense" ? $("#ec").value : "";
  const e = {
    id: uid(),
    carId: sel,
    type: t,
    date: eDate,
    km,
    liters: l,
    total: g,
    fuel: t == "fuel" ? ($("#efuel")?.value || car.fuel) : "",
    cat,
    note: t == "expense" ? $("#en").value : "",
    full: t == "fuel" ? $("#ev").checked : true,
    upd: Date.now(),
    del: false,
  };
  let updatedCar = { ...car };
  let carChanged = false;
  if (km > car.km) {
    updatedCar.km = km;
    carChanged = true;
  }
  if (t == "expense" && (car.reminders || []).length) {
    const cl = cat.toLowerCase();
    const rems = car.reminders.map((r) => {
      const match =
        r.enabled !== false &&
        ((cl == "tüv" && (r.kind == "tuv" || r.title.toLowerCase().includes("tüv"))) ||
          (cl == "ölwechsel" && (r.kind == "oil" || r.title.toLowerCase().includes("öl"))));
      if (match && (eDate >= (r.lastDate || 0) || km >= (r.lastKm || 0))) {
        carChanged = true;
        return {
          ...r,
          lastDate: Math.max(r.lastDate || 0, eDate),
          lastKm: Math.max(r.lastKm || 0, km),
        };
      }
      return r;
    });
    if (carChanged) updatedCar.reminders = rems;
  }
  if (carChanged) updatedCar.upd = Date.now();
  sync({
    entries: [e],
    cars: carChanged ? [updatedCar] : [],
  });
}

function del(id) {
  const e = D.entries.find((e) => e.id == id);
  if (confirm("Löschen?")) sync({ entries: [{ ...e, del: true, upd: Date.now() }] });
}

addEventListener("resize", () => T && D.cars.length && chart());
fetchAuthConfig();
if (T) {
  fetchMe().then(() => T && sync().catch(() => draw()));
} else {
  draw();
}
