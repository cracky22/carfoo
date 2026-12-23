const MS_PER_DAY = 864e5;

const day = (t) => {
  const d = new Date(t);
  d.setHours(0, 0, 0, 0);
  return +d;
};

const addMonths = (t, m) => {
  const d = new Date(day(t));
  d.setMonth(d.getMonth() + m);
  return +d;
};

function chronoCarEntries(carId) {
  return D.entries
    .filter((e) => e.carId == carId && !e.del)
    .sort((a, b) => day(a.date) - day(b.date) || a.km - b.km);
}

// aktueller km-Stand = letzter Eintrag nach angegebenem Datum (nicht car.km)
function curKm(car) {
  const es = chronoCarEntries(car.id);
  return es.length ? es[es.length - 1].km : car.km;
}

function fuelSegments(es) {
  const fu = es.filter((e) => e.type == "fuel" && e.liters > 0);
  const segs = [];
  let base = null,
    acc = 0;
  fu.forEach((e) => {
    if (base !== null) acc += e.liters;
    if (e.full !== false) {
      if (base !== null) {
        const d = e.km - base;
        if (d > 0) segs.push({ e, liters: acc, dist: d });
      }
      base = e.km;
      acc = 0;
    }
  });
  return segs;
}

function calc() {
  const es = chronoCarEntries(sel),
    fu = es.filter((e) => e.type == "fuel" && e.liters > 0),
    segs = fuelSegments(es),
    cons = [],
    consMap = {},
    ppl = [];
  fu.forEach((e) => ppl.push([e.date, e.total / e.liters]));
  let sl = 0,
    sd = 0;
  segs.forEach((s) => {
    const c = (s.liters / s.dist) * 100;
    cons.push([s.e.date, c]);
    consMap[s.e.id] = c;
    sl += s.liters;
    sd += s.dist;
  });
  const m = {};
  es.filter((e) => e.total > 0).forEach((e) => {
    const dd = new Date(e.date),
      k = dd.getFullYear() + "-" + dd.getMonth();
    m[k] = m[k] || [e.date, 0];
    m[k][1] += e.total;
  });
  const kms = es.map((e) => [e.date, e.km]),
    tot = es.reduce((a, e) => a + e.total, 0),
    span = es.length
      ? Math.max(...es.map((e) => e.km)) - Math.min(...es.map((e) => e.km))
      : 0;
  const days = es.length
      ? Math.max(
          1,
          (Math.max(...es.map((e) => e.date)) - Math.min(...es.map((e) => e.date))) / MS_PER_DAY,
        )
      : 1,
    avg = sd ? (sl / sd) * 100 : null,
    car = D.cars.find((c) => c.id == sel),
    li = fu.map((e) => e.full !== false).lastIndexOf(true),
    last = li >= 0 ? fu[li] : null,
    extra = fu.slice(li + 1).reduce((a, e) => a + e.liters, 0);
  let rem = null,
    re = null;
  if (avg && last && car && car.tank > 0) {
    const r = (car.tank / avg) * 100;
    rem = Math.min(r, r - Math.max(0, curKm(car) - last.km) + (extra / avg) * 100);
    re = rem - r * 0.15;
  }
  return {
    cons,
    consMap,
    ppl,
    cost: Object.values(m),
    km: kms,
    avg,
    tot,
    perKm: span > 0 ? tot / span : null,
    perDay: span / days,
    rem,
    refuel: re,
  };
}
