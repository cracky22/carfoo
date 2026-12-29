function evalReminder(r, kmNow, now = Date.now()) {
  const dueDate = r.months > 0 && r.lastDate > 0 ? addMonths(r.lastDate, r.months) : null;
  const daysLeft = dueDate != null ? Math.round((day(dueDate) - day(now)) / MS_PER_DAY) : null;
  const dueKm =
    r.kmInterval > 0 && (r.lastKm > 0 || r.lastDate > 0) ? r.lastKm + r.kmInterval : null;
  const kmLeft = dueKm != null ? dueKm - kmNow : null;
  let urgency = "ok";
  if (dueDate == null && dueKm == null) urgency = "unset";
  else if ((daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft <= 0)) urgency = "over";
  else if ((daysLeft != null && daysLeft <= 30) || (kmLeft != null && kmLeft <= 1000)) urgency = "due";
  const parts = [];
  if (daysLeft != null) {
    if (daysLeft < 0)
      parts.push(`seit ${-daysLeft} ${daysLeft == -1 ? "Tag" : "Tagen"} überfällig (${dt(dueDate)})`);
    else if (daysLeft == 0) parts.push(`heute fällig (${dt(dueDate)})`);
    else parts.push(`in ${daysLeft} ${daysLeft == 1 ? "Tag" : "Tagen"} (${dt(dueDate)})`);
  }
  if (kmLeft != null) {
    if (kmLeft <= 0) parts.push(`${f(-kmLeft, 0)} km drüber (bei ${f(dueKm, 0)} km)`);
    else parts.push(`in ${f(kmLeft, 0)} km (bei ${f(dueKm, 0)} km)`);
  }
  return {
    r,
    dueDate,
    daysLeft,
    dueKm,
    kmLeft,
    urgency,
    text: parts.length ? parts.join(" · ") : "Letzter Termin nicht gesetzt",
  };
}

function renderReminderAlertBanner(car) {
  const kmNow = curKm(car);
  const rems = (car.reminders || []).map((r) => evalReminder(r, kmNow));
  const alerts = rems.filter(
    (x) => x.r.enabled !== false && (x.urgency == "over" || x.urgency == "due"),
  );
  if (!alerts.length) return "";
  const hasOver = alerts.some((x) => x.urgency == "over");
  return `<div class="card ${hasOver ? "err" : "warn"}"><b>${hasOver ? "⚠ Fällige Erinnerungen" : "🔔 Bald fällig"}</b>${alerts.map((x) => `<div style="margin-top:4px"><b>${esc(x.r.title)}:</b> ${esc(x.text)}</div>`).join("")}</div>`;
}

function renderRemindersCard(car) {
  const rems = car.reminders || [];
  const kmNow = curKm(car);
  const hasTuv = rems.some((r) => r.kind == "tuv");
  const hasOil = rems.some((r) => r.kind == "oil");
  let h = `<div class=card><div class=row style="justify-content:space-between"><b>Erinnerungen</b><div class=row>${!hasTuv ? `<button class="sm sec" onclick="presetRem('tuv')">+ TÜV (2 J.)</button>` : ""}${!hasOil && !isElectric(car) ? `<button class="sm sec" onclick="presetRem('oil')">+ Ölwechsel</button>` : ""}<button class="sm sec" onclick="presetRem('custom')">+ Eigene</button></div></div>`;
  if (!rems.length) h += `<p style="margin:8px 0 0"><small>Noch keine Erinnerungen eingerichtet.</small></p>`;
  rems.forEach((r) => {
    const st = evalReminder(r, kmNow);
    const cls = r.enabled === false ? "" : st.urgency == "over" ? "over" : st.urgency == "due" ? "due" : "";
    const badgeLabel =
      r.enabled === false
        ? "Aus"
        : st.urgency == "over"
          ? "Überfällig"
          : st.urgency == "due"
            ? "Bald fällig"
            : st.urgency == "unset"
              ? "Offen"
              : "OK";
    const iv = [
      r.months > 0 ? `alle ${r.months} Mon.` : "",
      r.kmInterval > 0 ? `alle ${f(r.kmInterval, 0)} km` : "",
    ]
      .filter(Boolean)
      .join(" / ");
    h += `<div class="rem-item ${cls}"><div class=row style="justify-content:space-between"><div><b>${esc(r.title)}</b> <span class="badge ${cls}">${badgeLabel}</span>${iv ? ` <small>(${iv})</small>` : ""}<br><small>${r.enabled === false ? "Deaktiviert" : esc(st.text)}</small></div><div class=row><button class="sm sec" onclick="doneRem('${esc(r.id)}')">Erledigt</button><button class="sm sec" onclick="toggleRem('${esc(r.id)}')">${r.enabled === false ? "An" : "Aus"}</button><button class="sm sec" onclick="startEditRem('${esc(r.id)}')">Bearbeiten</button><button class=x onclick="delRem('${esc(r.id)}')">✕</button></div></div></div>`;
  });
  if (editingRem) {
    h += `<div class=rem-item style="margin-top:10px"><b>${editingRem.isNew ? "Neue Erinnerung" : "Erinnerung bearbeiten"}</b><input id=rt placeholder="Titel (z. B. TÜV, Ölwechsel)" value="${esc(editingRem.title)}"><div class=row><input id=rm style="flex:1" placeholder="Intervall (Monate)" inputmode=numeric value="${editingRem.months || ""}"><input id=rk style="flex:1" placeholder="Intervall (km)" inputmode=numeric value="${editingRem.kmInterval || ""}"></div><div class=row><input id=rd style="flex:1" type=date value="${editingRem.lastDate ? isoDate(editingRem.lastDate) : ""}"><input id=rlk style="flex:1" placeholder="Letzter km-Stand" inputmode=numeric value="${editingRem.lastKm || ""}"></div><div class=row><button class=sm onclick="saveRem()">Speichern</button><button class="sm sec" onclick="editingRem=null;draw()">Abbrechen</button></div></div>`;
  }
  return h + `</div>`;
}

function presetRem(kind) {
  const car = D.cars.find((c) => c.id == sel);
  if (!car) return;
  const km = curKm(car);
  if (kind == "tuv")
    editingRem = { id: uid(), kind: "tuv", title: "TÜV", enabled: true, months: 24, kmInterval: 0, lastDate: Date.now(), lastKm: km, isNew: true };
  else if (kind == "oil")
    editingRem = { id: uid(), kind: "oil", title: "Ölwechsel", enabled: true, months: 12, kmInterval: 15000, lastDate: Date.now(), lastKm: km, isNew: true };
  else
    editingRem = { id: uid(), kind: "custom", title: "", enabled: true, months: 12, kmInterval: 0, lastDate: Date.now(), lastKm: km, isNew: true };
  draw();
}

function startEditRem(id) {
  const car = D.cars.find((c) => c.id == sel);
  const r = (car?.reminders || []).find((x) => x.id == id);
  if (!r) return;
  editingRem = { ...r, isNew: false };
  draw();
}

function saveRem() {
  const car = D.cars.find((c) => c.id == sel);
  if (!car || !editingRem) return;
  const title = $("#rt").value.trim();
  const months = parseInt($("#rm").value) || 0;
  const kmInterval = parseInt($("#rk").value) || 0;
  if (!title || (months <= 0 && kmInterval <= 0))
    return alert("Titel und mindestens ein Intervall (Monate oder km) angeben.");
  const lastDate = $("#rd").value ? new Date($("#rd").value + "T12:00").getTime() : 0;
  const lastKm = parseInt($("#rlk").value) || 0;
  const next = {
    id: editingRem.id,
    kind: editingRem.kind || "custom",
    title,
    enabled: editingRem.enabled !== false,
    months,
    kmInterval,
    lastDate,
    lastKm,
  };
  const list = car.reminders || [];
  const rems = editingRem.isNew ? [...list, next] : list.map((x) => (x.id == next.id ? next : x));
  editingRem = null;
  sync({ cars: [{ ...car, reminders: rems, upd: Date.now() }] });
}

function doneRem(id) {
  const car = D.cars.find((c) => c.id == sel);
  if (!car) return;
  const km = curKm(car);
  const rems = (car.reminders || []).map((x) =>
    x.id == id ? { ...x, lastDate: Date.now(), lastKm: km } : x,
  );
  sync({ cars: [{ ...car, reminders: rems, upd: Date.now() }] });
}

function toggleRem(id) {
  const car = D.cars.find((c) => c.id == sel);
  if (!car) return;
  const rems = (car.reminders || []).map((x) =>
    x.id == id ? { ...x, enabled: x.enabled === false } : x,
  );
  sync({ cars: [{ ...car, reminders: rems, upd: Date.now() }] });
}

function delRem(id) {
  const car = D.cars.find((c) => c.id == sel);
  if (!car || !confirm("Erinnerung löschen?")) return;
  const rems = (car.reminders || []).filter((x) => x.id != id);
  sync({ cars: [{ ...car, reminders: rems, upd: Date.now() }] });
}
