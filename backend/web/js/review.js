function yearReviewTarget(now = Date.now()) {
  const d = new Date(now),
    m = d.getMonth() + 1,
    dayNum = d.getDate(),
    y = d.getFullYear();
  if (m === 12 && dayNum >= 20) return y;
  if (m === 1 && dayNum <= 20) return y - 1;
  return null;
}

function calcYearReview(car, year) {
  const es = chronoCarEntries(car.id),
    yes = es.filter((e) => new Date(e.date).getFullYear() === year);
  if (!yes.length) return null;
  const prev = es.filter((e) => new Date(e.date).getFullYear() < year);
  const baseKm = prev.length ? prev[prev.length - 1].km : yes[0].km;
  const maxKm = Math.max(...yes.map((e) => e.km));
  const distKm = Math.max(0, maxKm - baseKm);
  const fu = yes.filter((e) => e.type == "fuel" && e.liters > 0);
  const liters = fu.reduce((a, e) => a + e.liters, 0);
  const fuelCost = fu.reduce((a, e) => a + e.total, 0);
  const expenseCost = yes.filter((e) => e.type == "expense").reduce((a, e) => a + e.total, 0);
  const totalCost = yes.reduce((a, e) => a + e.total, 0);
  const ySegs = fuelSegments(es).filter((s) => new Date(s.e.date).getFullYear() === year);
  const segL = ySegs.reduce((a, s) => a + s.liters, 0);
  const segD = ySegs.reduce((a, s) => a + s.dist, 0);
  const avgCons = segD > 0 ? (segL / segD) * 100 : null;
  const avgPpl = liters > 0 ? fuelCost / liters : null;
  const costPerKm = distKm > 0 ? totalCost / distKm : null;
  const mMap = {};
  yes
    .filter((e) => e.total > 0)
    .forEach((e) => {
      const m = new Date(e.date).toLocaleDateString("de-DE", { month: "long" });
      mMap[m] = (mMap[m] || 0) + e.total;
    });
  const topEntry = Object.entries(mMap).sort((a, b) => b[1] - a[1])[0];
  return {
    year,
    distKm,
    refuels: fu.length,
    liters,
    fuelCost,
    expenseCost,
    totalCost,
    avgCons,
    avgPpl,
    costPerKm,
    topMonth: topEntry ? `${topEntry[0]} (${f(topEntry[1])} €)` : null,
    entryCount: yes.length,
  };
}

function renderYearReviewCard(car, activeReviewYear, autoYear) {
  const rv = calcYearReview(car, activeReviewYear);
  const closeBtn = !autoYear
    ? `<button class="sm sec" onclick="manualReviewYear=null;draw()">Schließen</button>`
    : "";
  const ev = isElectric(car);
  const body = rv
    ? `<div class=g style="margin-top:10px">
        <div class=s><small>Gefahren</small><b>${f(rv.distKm, 0)} km</b></div>
        <div class=s><small>${ev ? "Geladen" : "Getankt"}</small><b>${rv.refuels}× · ${f(rv.liters)} ${energyUnit(car)}</b></div>
        <div class=s><small>Ø Verbrauch</small><b>${rv.avgCons != null ? f(rv.avgCons) + " " + consUnit(car) : "–"}</b></div>
        <div class=s><small>Ø ${priceLabel(car)}</small><b>${rv.avgPpl != null ? f(rv.avgPpl, 3) + " " + priceUnit(car) : "–"}</b></div>
        <div class=s><small>${ev ? "Stromkosten" : "Spritkosten"}</small><b>${f(rv.fuelCost)} €</b></div>
        <div class=s><small>Ausgaben</small><b>${f(rv.expenseCost)} €</b></div>
        <div class=s><small>Gesamtkosten</small><b>${f(rv.totalCost)} €</b></div>
        <div class=s><small>Kosten / km</small><b>${rv.costPerKm != null ? f(rv.costPerKm) + " €" : "–"}</b></div>
      </div>${rv.topMonth ? `<p style="margin:10px 0 0"><small>Teuerster Monat: <b>${esc(rv.topMonth)}</b> · ${rv.entryCount} Einträge insgesamt</small></p>` : ""}`
    : `<p style="margin:8px 0 0"><small>Für ${activeReviewYear} liegen noch keine Einträge vor.</small></p>`;
  return `<div class="card review"><div class=row style="justify-content:space-between"><h3 style="margin:0">✨ Jahresrückblick ${activeReviewYear} · ${esc(car.name)}</h3>${closeBtn}</div>${body}</div>`;
}

function toggleReview() {
  if (manualReviewYear) {
    manualReviewYear = null;
  } else {
    const car = D.cars.find((c) => c.id == sel);
    const years = car
      ? [...new Set(chronoCarEntries(car.id).map((e) => new Date(e.date).getFullYear()))].sort(
          (a, b) => b - a,
        )
      : [];
    manualReviewYear = yearReviewTarget() || years[0] || new Date().getFullYear();
  }
  draw();
}
