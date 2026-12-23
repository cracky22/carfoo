let T = localStorage.t || "",
  D = { cars: [], entries: [] },
  sel = localStorage.sel || "",
  met = "cons",
  selPt = -1,
  manualReviewYear = null,
  editingRem = null,
  pwOpen = false;

function renderStatsCard(s) {
  const C = (t, v, k) =>
      `<div class="s ${met == k ? "on" : ""}" onclick="met='${k}';selPt=-1;draw()"><small>${t}</small><b>${v}</b></div>`,
    n = (v, u, d = 2) => (v == null ? "–" : f(v, d) + " " + u);
  const days =
    s.rem != null && s.perDay > 0
      ? " · " + dt(Date.now() + (s.rem / s.perDay) * MS_PER_DAY)
      : "";
  return `<div class=card><div id=sv style="color:var(--p);font-weight:600;min-height:24px"></div><canvas id=cv></canvas><div class=g>${C("Ø Verbrauch", n(s.avg, "L/100km"), "cons")}${C("Ø Literpreis", n(s.ppl.length ? s.ppl.reduce((a, p) => a + p[1], 0) / s.ppl.length : null, "€/L", 3), "ppl")}${C("Kosten gesamt", n(s.tot, "€"), "cost")}${C("Kosten pro km", n(s.perKm, "€"), "cost")}${C("Nächstes Tanken", s.refuel != null ? "in ~" + f(Math.max(0, s.refuel), 0) + " km" : "–", "km")}${C("Tank leer ca.", s.rem != null ? "in ~" + f(Math.max(0, s.rem), 0) + " km" + days : "–", "km")}</div></div>`;
}

function renderEntryForm(car) {
  return `<div class=card><b>Neuer Eintrag</b><select id=et onchange=ef()><option value=fuel>Tanken<option value=reading>Ablesung<option value=expense>Ausgabe</select><input id=ek placeholder="Kilometerstand" inputmode=numeric value=${curKm(car)}><input id=ed type=date value=${isoDate()}><span id=ff><input id=el placeholder="Liter" inputmode=decimal><input id=eg placeholder="Gesamtpreis (€)" inputmode=decimal><input id=ep placeholder="Literpreis (€)" inputmode=decimal><label style=display:flex;gap:8px;align-items:center><input type=checkbox id=ev checked style=width:auto> Voll getankt</label><small>Zwei der drei Werte genügen. Ohne Haken = Teilbetankung: Verbrauch wird erst ab der nächsten Volltankung berechnet.</small></span><span id=fx hidden><select id=ec><option>Reifen<option>Reparatur<option>Ölwechsel<option>TÜV<option>Sonstiges</select><input id=eg2 placeholder="Kosten (€)" inputmode=decimal><input id=en placeholder=Notiz></span><button onclick=addE()>Speichern</button></div>`;
}

function renderEntriesTable(car, s) {
  const rows = D.entries
    .filter((e) => e.carId == sel && !e.del)
    .sort((a, b) => day(b.date) - day(a.date) || b.km - a.km)
    .map(
      (e) =>
        `<tr><td>${{ fuel: "⛽", reading: "🔢", expense: "🔧" }[e.type]}</td><td><b>${esc(e.type == "expense" ? e.cat : e.type == "fuel" ? car.fuel : "Ablesung")}</b><br><small>${f(e.km, 0)} km${e.type == "fuel" ? (s.consMap[e.id] != null ? " · " + f(s.consMap[e.id]) + " L/100km" : e.full === false ? " · Teilbetankung" : "") + " · " + f(e.liters) + " L · " + f(e.total / e.liters, 3) + " €/L" : ""} ${esc(e.note || "")}</small></td><td style=text-align:right>${e.total ? f(e.total) + " €" : ""}<br><small>${dt(e.date)}</small></td><td><button class=x onclick="del('${esc(e.id)}')">✕</button></td></tr>`,
    )
    .join("");
  return `<div class=card><table>${rows}</table></div>`;
}

function draw() {
  const A = $("#app");
  if (!T) {
    A.innerHTML = `<main><div class=card style="max-width:360px;margin:12vh auto"><h2>carfoo</h2><input id=u placeholder=Benutzer><input id=pw type=password placeholder=Passwort><button onclick=login()>Anmelden</button><p id=err></p></div></main>`;
    return;
  }
  const cars = D.cars.filter((c) => !c.del);
  if (!cars.find((c) => c.id == sel)) sel = cars[0]?.id || "";
  localStorage.sel = sel;
  const car = cars.find((c) => c.id == sel);
  const autoYear = yearReviewTarget();
  const activeReviewYear = autoYear || manualReviewYear;
  let h = `<header><b style="font-size:1.3em">carfoo</b><select onchange="sel=this.value;selPt=-1;editingRem=null;draw()">${cars.map((c) => `<option value=${esc(c.id)} ${c.id == sel ? "selected" : ""}>${esc(c.name)}</option>`).join("")}</select>${car ? f(curKm(car), 0) + " km" : ""}<span style=flex:1></span>${car ? `<button class=sm onclick="toggleReview()">Rückblick</button>` : ""}<button class="sm sec" onclick="pwOpen=!pwOpen;draw()">Passwort</button><button onclick="T='';localStorage.t='';draw()">Abmelden</button></header><main>`;
  if (pwOpen)
    h += `<div class=card><b>Passwort ändern</b><input id=pwo type=password placeholder="Aktuelles Passwort" autocomplete=current-password><input id=pwn type=password placeholder="Neues Passwort (min. 8 Zeichen)" autocomplete=new-password><input id=pwn2 type=password placeholder="Neues Passwort wiederholen" autocomplete=new-password><div class=row><button onclick=changePw()>Speichern</button><button class="sm sec" onclick="pwOpen=false;draw()">Abbrechen</button></div><p id=pwm></p></div>`;
  if (car && activeReviewYear) h += renderYearReviewCard(car, activeReviewYear, autoYear);
  if (car) h += renderReminderAlertBanner(car);
  h += `<details class=card><summary>Auto hinzufügen</summary><input id=cn placeholder=Name><select id=cf><option>Super E5<option>Super E10<option>Super Plus<option>Diesel<option>LPG</select><input id=ct placeholder="Tankgröße (L)" inputmode=decimal><input id=ck placeholder=Kilometerstand inputmode=numeric><button onclick=addCar()>Speichern</button></details>`;
  if (car) {
    const s = calc();
    h += renderStatsCard(s);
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

function addCar() {
  if (!$("#cn").value) return;
  const c = {
    id: uid(),
    name: $("#cn").value,
    fuel: $("#cf").value,
    tank: num($("#ct").value) || 0,
    km: parseInt($("#ck").value) || 0,
    reminders: [],
    upd: Date.now(),
    del: false,
  };
  sel = c.id;
  sync({ cars: [c] });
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
T ? sync().catch(() => draw()) : draw();
