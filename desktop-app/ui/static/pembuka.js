/* Opening animation: small video/music/photo cards in the platforms' colours drop into Ambilin's tray, the arrow lands, the name appears,
   then the green closes into the tray and the app is there. The app keeps loading underneath.
   Same timeline as android/.../ui/Pembuka.kt (times in ms). Click or press a key to skip. */
(function () {
  "use strict";
  const CARDS = ["#ff4b3e", "#fe2c55", "#e1559b", "#4a8df8", "#ffffff", "#b9b4aa", "#e0525c", "#43b5ea"];
  const GREEN = "#1f4d3a", GOLD = "#f2c879", NAME = "Ambilin", TAG = "Ambil video, audio, dan foto dari sosmed", BY = "Dibuat oleh musa-cmyk · Ruang Digital";
  const DOT0 = 180, GAP = 85, FALL = 500, DROP = 1230, WORD = 1420, EXIT = 2300, END = 2680;

  const clamp = x => Math.max(0, Math.min(1, x));
  const span = (t, a, b) => clamp((t - a) / (b - a));
  const out = x => 1 - Math.pow(1 - x, 3);
  const io = x => x < .5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
  const back = x => { const c = 1.9; return 1 + (c + 1) * Math.pow(x - 1, 3) + c * Math.pow(x - 1, 2); };

  // Tray squash: a short damped wobble after every landing.
  function squash(t) {
    let s = 0;
    const hit = (at, k) => { const d = t - at; if (d > 0 && d < 420) s += k * Math.exp(-d / 95) * Math.cos(d / 34); };
    for (let i = 0; i < CARDS.length; i++) hit(DOT0 + i * GAP + FALL, .07);
    hit(DROP + 190, .2);
    return s;
  }

  function draw(c, W, H, t) {
    c.clearRect(0, 0, W, H);
    c.save();
    const G = Math.max(1, Math.min(1.6, Math.min(W, H) / 560)); // bigger on bigger windows
    c.scale(G, G); W /= G; H /= G;
    const p = io(span(t, 0, 480)), u = 2.2 - .6 * p;          // px per icon unit: starts at the app icon's size
    const cx = W / 2, cy = H / 2 - 62 * p;                      // icon centre moves up to make room for the name
    const Y = y => cy + (y - 54) * u, trayY = Y(66);
    // Exit: the green screen closes like an iris into the tray
    const e = io(span(t, EXIT, END));
    if (e > 0) { c.beginPath(); c.arc(cx, trayY, Math.hypot(W, H) * (1 - e), 0, 7); c.clip(); }
    c.fillStyle = GREEN; c.fillRect(0, 0, W, H);

    // Cards: curved, turning fall from an arc above, with a fading tail
    const R = Math.min(W * .46, H / 2 - 90, 330);
    CARDS.forEach((col, i) => {
      const k = span(t, DOT0 + i * GAP, DOT0 + i * GAP + FALL);
      if (k <= 0 || k >= 1) return;
      const a = -Math.PI * (.08 + .84 * ((i * 3) % 8) / 7), sx = cx + Math.cos(a) * R, sy = trayY + Math.sin(a) * R;
      const at = q => [sx + (cx - sx) * (1 - Math.pow(1 - q, 1.7)), sy + (trayY - sy) * q * q - Math.sin(q * Math.PI) * 26];
      c.fillStyle = col;
      for (let n = 5; n > 0; n--) {
        const q = k - n * .04; if (q <= 0) continue;
        const [x, y] = at(q); c.globalAlpha = .3 - n * .05; c.beginPath(); c.arc(x, y, 9 - n, 0, 7); c.fill();
      }
      const [x, y] = at(k);
      c.save(); c.globalAlpha = Math.min(1, k * 6); c.translate(x, y); c.rotate((i % 2 ? 1 : -1) * (1 - k) * 1.1); const z = 1 - .45 * k * k; c.scale(z, z);
      card(c, col, i); c.restore();
    });

    // Gold ring when the arrow lands
    const r = span(t, DROP + 180, DROP + 720);
    if (r > 0 && r < 1) { c.globalAlpha = (1 - r) * .7; c.strokeStyle = GOLD; c.lineWidth = 3 * (1 - r) + .5; c.beginPath(); c.arc(cx, trayY - 8, 30 + out(r) * 120, 0, 7); c.stroke(); c.globalAlpha = 1; }

    // Arrow: lifts away first, then drops in
    const up = span(t, 60, 330), down = span(t, DROP, DROP + 330);
    let dy = 0, al = 1;
    if (t < DROP) { dy = -70 * up * up; al = 1 - up; } else { dy = -110 * (1 - back(down)); al = span(t, DROP, DROP + 90); }
    c.globalAlpha = al; c.fillStyle = "#fff"; poly(c, cx, Y, u, dy, [[50.5, 32], [57.5, 32], [57.5, 56.5], [63, 47.5], [68, 52.5], [54, 66.5], [40, 52.5], [45, 47.5], [50.5, 53]].map((q, i) => i === 2 ? [57.5, 53] : q));
    c.globalAlpha = 1;

    // Tray, squashed from its base
    const s = squash(t); c.save(); c.translate(cx, Y(76)); c.scale(1 + s * .6, 1 - s); c.translate(-cx, -Y(76));
    c.fillStyle = GOLD; poly(c, cx, Y, u, 0, [[34, 62], [40, 62], [40, 70], [68, 70], [68, 62], [74, 62], [74, 76], [34, 76]]); c.restore();

    // Name, letter by letter, then the line below
    c.textBaseline = "alphabetic"; c.textAlign = "left"; c.fillStyle = "#fff"; c.font = "600 46px Georgia, 'Times New Roman', serif";
    let x = cx - c.measureText(NAME).width / 2; const base = cy + 108;
    for (let i = 0; i < NAME.length; i++) {
      const k = span(t, WORD + i * 42, WORD + i * 42 + 300);
      if (k > 0) { c.globalAlpha = k; c.fillText(NAME[i], x, base + 26 * (1 - out(k))); }
      x += c.measureText(NAME[i]).width;
    }
    c.textAlign = "center"; c.globalAlpha = .85 * span(t, WORD + 330, WORD + 580); c.font = "15px 'Segoe UI', system-ui, sans-serif"; c.fillText(TAG, cx, base + 32);
    c.globalAlpha *= .75; c.font = "12px 'Segoe UI', system-ui, sans-serif"; c.fillText(BY, cx, H - 28);
    c.restore();
  }
  // 30 px rounded card with a play mark, a note or a picture
  function card(c, col, i) {
    c.fillStyle = col; c.beginPath(); c.roundRect(-15, -15, 30, 30, 8); c.fill();
    c.fillStyle = col === "#ffffff" ? "#1d1b18" : "#fff"; c.beginPath();
    if (i % 3 === 0) { c.moveTo(-5, -7.5); c.lineTo(8, 0); c.lineTo(-5, 7.5); c.closePath(); }
    else if (i % 3 === 1) { c.ellipse(-3, 6, 4.2, 3.4, 0, 0, 7); c.rect(-.8, -8, 2, 14); c.moveTo(1.2, -8); c.lineTo(7, -5); c.lineTo(7, -1); c.lineTo(1.2, -4); c.closePath(); }
    else { c.moveTo(-9, 7); c.lineTo(-3, -2); c.lineTo(1, 3); c.lineTo(4, 0); c.lineTo(9, 7); c.closePath(); c.moveTo(7, -5); c.arc(4.5, -5, 2.5, 0, 7); }
    c.fill();
  }
  function poly(c, cx, Y, u, dy, pts) { c.beginPath(); pts.forEach(([x, y], i) => c[i ? "lineTo" : "moveTo"](cx + (x - 54) * u, Y(y) + dy)); c.closePath(); c.fill(); }

  const cv = document.getElementById("pembuka"); if (!cv) return;
  const c = cv.getContext("2d");
  let W, H, start = null, jump = 0, done = false;
  function size() { const d = window.devicePixelRatio || 1; W = innerWidth; H = innerHeight; cv.width = W * d; cv.height = H * d; c.setTransform(d, 0, 0, d, 0, 0); }
  size(); addEventListener("resize", size);
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches; // show the finished picture, briefly
  function close() { if (done) return; done = true; cv.remove(); removeEventListener("resize", size); removeEventListener("keydown", skip); }
  function skip() { if (start !== null) jump = Math.max(jump, EXIT - (performance.now() - start)); }
  cv.addEventListener("pointerdown", skip); addEventListener("keydown", skip);
  function frame(now) {
    if (done) return;
    if (start === null) { start = now; cv.style.background = "none"; document.documentElement.classList.remove("buka"); }
    const real = now - start;
    if (calm) { draw(c, W, H, EXIT - 1); if (real > 700) return close(); return requestAnimationFrame(frame); }
    const t = real + jump;
    draw(c, W, H, t);
    if (t >= END) return close();
    requestAnimationFrame(frame);
  }
  if (window.__pembukaUji) { window.__pembukaUji = t => draw(c, W, H, t); return; } // tests step the clock themselves
  requestAnimationFrame(frame);
  setTimeout(close, 6000); // never stay in the way
})();
