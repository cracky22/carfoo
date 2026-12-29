function chart() {
  const cv = $("#cv"),
    car = D.cars.find((c) => c.id == sel),
    pts = calc()[met],
    u = { cons: consUnit(car), ppl: priceUnit(car), cost: "€", km: "km" }[met];
  const r = devicePixelRatio || 1,
    W = cv.clientWidth,
    H = cv.clientHeight;
  cv.width = W * r;
  cv.height = H * r;
  const x = cv.getContext("2d");
  x.scale(r, r);
  if (pts.length < 2) {
    x.fillStyle = "#888";
    x.fillText("Noch zu wenig Daten", 16, 40);
    return;
  }
  if (selPt < 0 || selPt >= pts.length) selPt = pts.length - 1;
  const mn = Math.min(...pts.map((p) => p[1])),
    mx = Math.max(...pts.map((p) => p[1])),
    rg = mx > mn ? mx - mn : 1,
    X = (i) => 24 + (i * (W - 48)) / (pts.length - 1),
    Y = (v) => H - 24 - ((v - mn) / rg) * (H - 48),
    col = "#00838f";
  $("#sv").textContent = f(pts[selPt][1]) + " " + u + " · " + dt(pts[selPt][0]);
  let t0 = null;
  function fr(ts) {
    t0 = t0 || ts;
    const k = Math.min(1, (ts - t0) / 800),
      e = 1 - Math.pow(1 - k, 3);
    x.clearRect(0, 0, W, H);
    x.strokeStyle = "#8884";
    for (let g = 0; g < 4; g++) {
      x.beginPath();
      x.moveTo(0, 24 + (g * (H - 48)) / 3);
      x.lineTo(W, 24 + (g * (H - 48)) / 3);
      x.stroke();
    }
    x.save();
    x.beginPath();
    x.rect(0, 0, W * e, H);
    x.clip();
    x.beginPath();
    pts.forEach((p, i) => (i ? x.lineTo(X(i), Y(p[1])) : x.moveTo(X(i), Y(p[1]))));
    x.strokeStyle = col;
    x.lineWidth = 3;
    x.lineJoin = "round";
    x.stroke();
    x.lineTo(X(pts.length - 1), H);
    x.lineTo(X(0), H);
    x.fillStyle = "#00838f26";
    x.fill();
    pts.forEach((p, i) => {
      x.beginPath();
      x.arc(X(i), Y(p[1]), 4, 0, 7);
      x.fillStyle = col;
      x.fill();
    });
    x.restore();
    x.beginPath();
    x.arc(X(selPt), Y(pts[selPt][1]), 9, 0, 7);
    x.fillStyle = col;
    x.fill();
    x.beginPath();
    x.arc(X(selPt), Y(pts[selPt][1]), 4, 0, 7);
    x.fillStyle = "#fff";
    x.fill();
    if (k < 1) requestAnimationFrame(fr);
  }
  requestAnimationFrame(fr);
  const pick = (ev) => {
    const b = cv.getBoundingClientRect();
    selPt = Math.max(
      0,
      Math.min(
        pts.length - 1,
        Math.round(((ev.clientX - b.left - 24) / (W - 48)) * (pts.length - 1)),
      ),
    );
    chart2();
  };
  cv.onclick = pick;
  cv.onmousemove = (ev) => ev.buttons && pick(ev);
  function chart2() {
    const k = selPt;
    $("#sv").textContent = f(pts[k][1]) + " " + u + " · " + dt(pts[k][0]);
    x.clearRect(0, 0, W, H);
    requestAnimationFrame((ts) => {
      t0 = ts - 9999;
      fr(ts);
    });
  }
}
