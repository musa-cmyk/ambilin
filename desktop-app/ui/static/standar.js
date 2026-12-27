/* Fitur standar Ambilin (laptop, Tauri): lonceng notifikasi & update, dukung pengembang, tentang, laporan.
   Semua lewat perintah "api" ke mesin Rust; mesin yang mengambil data dari GitHub. */
(function () {
  const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
  const $ = s => document.querySelector(s);
  let S = null;

  async function call(path, post) {
    return window.__TAURI__.core.invoke("api", {path: "/standar" + path, body: post ? {} : null});
  }

  function modal(html) {
    const m = document.createElement("div");
    m.className = "std-modal";
    m.innerHTML = `<div class="std-box">${html}</div>`;
    m.addEventListener("click", e => { if (e.target === m) close(m); });
    document.body.appendChild(m);
    return m;
  }
  function close(m) { m.dispatchEvent(new Event("close")); m.remove(); }

  // ---------------------------------------------------------------- lonceng
  function renderBell() {
    const b = $("#stdBell");
    if (!b || !S) return;
    const n = S.unread;
    b.querySelector(".std-badge")?.remove();
    if (n > 0) b.insertAdjacentHTML("beforeend", `<span class="std-badge">${n > 9 ? "9+" : n}</span>`);
    b.title = n ? `Notifikasi (${n} belum dibaca)` : "Notifikasi";
  }

  function panelHtml() {
    const items = [];
    const u = S.update;
    if (u) items.push(`<div class="std-item">${u.unread ? '<span class="std-dot"></span>' : ""}<span class="std-tag update">Update</span>
      <span class="std-date">${esc(u.date)}</span><b>Update tersedia v${esc(u.version)}</b><p>${esc(u.notes || "")}</p>
      <div id="stdUpd"></div></div>`);
    for (const a of S.announcements) {
      const tag = {penting: "Penting", update: "Update"}[a.type] || "Info";
      items.push(`<div class="std-item">${a.unread ? '<span class="std-dot"></span>' : ""}<span class="std-tag ${esc(a.type)}">${tag}${a.pinned ? " · Disematkan" : ""}</span>
        <span class="std-date">${esc(a.date)}</span><b>${esc(a.title)}</b><p>${esc(a.body)}</p>
        ${a.url ? `<div class="std-row"><a class="link" href="${esc(a.url)}" target="_blank" rel="noopener">Buka</a></div>` : ""}</div>`);
    }
    if (!items.length) items.push(`<p class="std-muted">Belum ada info baru. ${esc(S.config.app_name)} v${esc(S.version)} adalah versi terbaru yang diketahui.</p>`);
    const last = S.last_checked ? new Date(S.last_checked * 1000).toLocaleString("id-ID", {day:"numeric", month:"short", hour:"2-digit", minute:"2-digit"}) : "-";
    return `<h3>Notifikasi</h3>${items.join("")}
      <div class="std-row"><button class="btn ghost" id="stdCheck">Periksa sekarang</button>
      <span class="std-muted">Terakhir diperiksa: ${last}</span><span style="flex:1"></span><button class="btn" id="stdClose">Tutup</button></div>`;
  }

  // Download → check → install, without the browser. The engine does the work; this draws its progress.
  function wireUpdate(m) {
    const box = m.querySelector("#stdUpd"), u = S.update;
    if (!box || !u) return;
    const page = `<a class="link" href="${esc(u.page)}" target="_blank" rel="noopener">Halaman rilis</a>`;
    const fail = e => draw({status: "error", message: String(e)});
    async function poll() {
      if (!document.body.contains(box)) return;
      let st; try { st = await call("/update"); } catch (e) { return fail(e); }
      draw(st);
      if (st.status === "downloading") setTimeout(poll, 500);
    }
    async function install() {
      box.innerHTML = `<p class="std-muted" style="margin-top:8px">Memasang… Ambilin akan menutup dan terbuka lagi sendiri.</p>`;
      try { await call("/update/install", true); } catch (e) { draw({status: "ready", message: String(e)}); }
    }
    function draw(st) {
      const warn = st.message ? `<p style="color:var(--warn);margin-top:8px">${esc(st.message)}</p>` : "";
      if (st.status === "downloading") {
        box.innerHTML = `<div class="bar" style="margin-top:12px"><div style="width:${st.percent}%"></div></div>
          <div class="std-row" style="margin-top:4px"><span class="std-muted" style="flex:1">Mengunduh… ${st.percent}%</span><button class="link" id="stdUpdNo">Batalkan</button></div>`;
        box.querySelector("#stdUpdNo").onclick = () => call("/update/cancel", true).catch(() => {});
      } else if (st.status === "ready") {
        box.innerHTML = `${warn}<div class="std-row"><button class="btn" id="stdUpdGo">Pasang sekarang</button></div>
          <p class="std-muted" style="margin-top:8px">Ambilin menutup sebentar lalu terbuka lagi sendiri. Pengaturan dan riwayat tetap tersimpan.</p>`;
        box.querySelector("#stdUpdGo").onclick = install;
      } else {
        box.innerHTML = `${warn}<div class="std-row"><button class="btn" id="stdUpdGo">Perbarui sekarang${u.size ? ` (${Math.round(u.size / 1048576)} MB)` : ""}</button>${page}</div>`;
        box.querySelector("#stdUpdGo").onclick = async () => { try { draw(await call("/update/start", true)); poll(); } catch (e) { fail(e); } };
      }
    }
    draw({status: "idle"});
    poll();
  }

  function openPanel() {
    const m = modal(panelHtml());
    const wire = () => {
      wireUpdate(m);
      m.querySelector("#stdClose").onclick = () => close(m);
      m.querySelector("#stdCheck").onclick = async e => {
        e.target.disabled = true; e.target.textContent = "Memeriksa…";
        try { S = await call("/refresh", true); } catch {}
        m.querySelector(".std-box").innerHTML = panelHtml(); wire();
      };
    };
    wire();
    m.addEventListener("close", async () => { try { await call("/read", true); S.unread = 0; } catch {} renderBell(); });
  }

  function showImportant(a) {
    const m = modal(`<h3>${esc(a.title)}</h3><p style="white-space:pre-line">${esc(a.body)}</p>
      <div class="std-row" style="justify-content:flex-end">${a.url ? `<a class="btn" href="${esc(a.url)}" target="_blank" rel="noopener">Buka</a>` : ""}
      <button class="btn ${a.url ? "ghost" : ""}" id="stdOk">${a.url ? "Tutup" : "Mengerti"}</button></div>`);
    m.querySelector("#stdOk").onclick = () => close(m);
    m.addEventListener("close", () => call("/important/" + encodeURIComponent(a.id), true).catch(() => {}));
  }

  // ---------------------------------------------------------------- dukung pengembang
  function openSupport() {
    const d = (S && S.donation) || {saweria: "https://saweria.co/pixeldev", message: "", note: ""};
    const extra = [
      d.trakteer ? `<a class="btn ghost" href="${esc(d.trakteer)}" target="_blank" rel="noopener">Trakteer</a>` : "",
      d.github ? `<a class="btn ghost" href="${esc(d.github)}" target="_blank" rel="noopener">GitHub Sponsors</a>` : "",
    ].join("");
    const m = modal(`<h3>☕ Dukung Pengembang</h3><p>${esc(d.message)}</p><p class="std-muted">${esc(d.note)}</p>
      <div class="std-row"><a class="btn" href="${esc(d.saweria)}" target="_blank" rel="noopener">Dukung lewat Saweria</a>${extra}</div>
      ${S && S.qr ? `<img class="std-qr" src="/static/qr_dukung.png" alt="Kode QR halaman dukungan">
        <p class="std-muted" style="text-align:center">Pindai dengan HP. <a class="link" href="#" id="stdSaveQr">Simpan gambar QR</a></p>` : ""}
      <div class="std-row" style="justify-content:flex-end"><button class="btn ghost" id="stdSupClose">Tutup</button></div>`);
    m.querySelector("#stdSupClose").onclick = () => close(m);
    const sq = m.querySelector("#stdSaveQr");
    if (sq) sq.onclick = async e => { e.preventDefault(); try { await call("/save-qr", true); sq.textContent = "Tersimpan di folder unduhan ✓"; } catch (x) { sq.textContent = String(x); } };
  }

  function showNudge() {
    let chosen = false;
    const m = modal(`<h3>Sudah ${S.nudge_after} unduhan berhasil 🎉</h3>
      <p>Senang ${esc(S.config.app_name)} bisa membantu. Aplikasi ini gratis dan tanpa iklan; kalau berkenan, dukung pengembangannya
      supaya terus diperbaiki dan diperbarui. Semua fitur tetap gratis, apa pun pilihan Anda.</p>
      <div class="std-row" style="justify-content:flex-end">
        <button class="link" data-c="jangan">Jangan tampilkan lagi</button>
        <button class="btn ghost" data-c="nanti">Nanti saja</button>
        <button class="btn" data-c="dukung">Dukung</button></div>`);
    m.querySelectorAll("[data-c]").forEach(b => b.onclick = () => {
      chosen = true; call("/nudge/" + b.dataset.c, true).catch(() => {}); S.nudge = false; close(m);
      if (b.dataset.c === "dukung") openSupport();
    });
    m.addEventListener("close", () => { if (!chosen) { call("/nudge/nanti", true).catch(() => {}); S.nudge = false; } });
  }

  /** Dipanggil halaman utama setelah unduhan selesai: tampilkan ajakan bila sudah waktunya. */
  async function afterSuccess() {
    try { S = await call("/state"); } catch { return; }
    renderBell();
    if (S.nudge && !document.querySelector(".std-modal")) showNudge();
  }

  // ---------------------------------------------------------------- tentang & atribusi
  const kredit = teks => esc(teks).replace("Ruang Digital", '<a style="color:inherit" href="https://ruangdigital-id.vercel.app/" target="_blank" rel="noopener">Ruang Digital</a>');
  function openAbout() {
    const c = S.config;
    const m = modal(`<h3>${esc(c.app_name)}</h3><p class="std-muted" style="margin-top:0">Versi ${esc(S.version)}</p>
      <p><b>${kredit(c.attribution)}</b><br><span class="std-muted">Pengunduh video, audio, dan foto dari media sosial. Gratis, tanpa iklan, open source.</span></p>
      <p style="background:var(--warn-soft);color:var(--warn);padding:10px 12px;border-radius:10px;font-size:14px">${esc(c.usage_note)}</p>
      <p><a class="link" href="${esc(c.repo_url)}" target="_blank" rel="noopener">Kode sumber (GitHub)</a> ·
         <a class="link" href="#" id="stdAboutSup">☕ Dukung pengembangan</a> ·
         <a class="link" href="${esc(c.license_url)}" target="_blank" rel="noopener">Lisensi GPL-3.0-or-later</a> ·
         <a class="link" href="${esc(c.notice_url)}" target="_blank" rel="noopener">Ketentuan tambahan (NOTICE)</a></p>
      <p class="std-muted">Program ini perangkat lunak bebas: boleh dibagikan dan/atau diubah di bawah GNU General Public License
      versi 3 atau yang lebih baru, dengan ketentuan tambahan di NOTICE (atribusi pembuat wajib tetap tampil). Dibagikan dengan harapan
      bermanfaat, TANPA JAMINAN apa pun.</p>
      <p class="std-muted">Komponen pihak ketiga: Tauri (MIT/Apache-2.0), yt-dlp (Unlicense), FFmpeg versi ramping (LGPL),
      QuickJS-ng (MIT); gallery-dl (GPL-2.0) diunduh terpisah saat pertama kali mengunduh foto dan dijalankan sebagai program terpisah.</p>
      <div class="std-row" style="justify-content:flex-end"><button class="btn ghost" id="stdAboutClose">Tutup</button></div>`);
    m.querySelector("#stdAboutClose").onclick = () => close(m);
    m.querySelector("#stdAboutSup").onclick = e => { e.preventDefault(); close(m); openSupport(); };
  }

  function byline() {
    const sub = document.querySelector("header .sub");
    if (sub && S && !document.querySelector(".std-byline")) sub.insertAdjacentHTML("afterend", `<div class="std-byline">${kredit(S.config.byline)}</div>`);
  }

  // ---------------------------------------------------------------- laporan masalah
  async function openReport() {
    let r; try { r = await call("/report"); } catch { return; }
    const m = modal(`<h3>Laporkan masalah</h3>
      <p class="std-muted">Laporan ini hanya tersimpan di komputer Anda dan tidak dikirim otomatis. Periksa isinya dulu:
      link sudah dibersihkan dari kode pelacak, tetapi alamat postingan tetap terlihat.</p>
      <pre id="stdRep" style="background:var(--soft);padding:10px;border-radius:10px;max-height:300px;overflow:auto;font-size:12px;white-space:pre-wrap"></pre>
      <div class="std-row"><a class="btn" id="stdIssue" target="_blank" rel="noopener">Kirim ke GitHub</a>
      <button class="btn ghost" id="stdCopy">Salin</button><span style="flex:1"></span>
      <button class="link" id="stdClear">Hapus catatan</button><button class="btn ghost" id="stdRepClose">Tutup</button></div>
      <p class="std-muted">"Kirim ke GitHub" membuka halaman Issue baru (perlu akun GitHub). Tanpa akun, Salin lalu kirim ke pengembang.</p>`);
    const fill = x => { m.querySelector("#stdRep").textContent = x.text; m.querySelector("#stdIssue").href = x.issue_url; };
    fill(r);
    m.querySelector("#stdCopy").onclick = async e => {
      try { await navigator.clipboard.writeText(m.querySelector("#stdRep").textContent); e.target.textContent = "Tersalin ✓"; }
      catch { const sel = getSelection(); sel.selectAllChildren(m.querySelector("#stdRep")); e.target.textContent = "Tekan Ctrl+C"; }
    };
    m.querySelector("#stdClear").onclick = async () => fill(await call("/report/clear", true));
    m.querySelector("#stdRepClose").onclick = () => close(m);
  }

  // ---------------------------------------------------------------- mulai
  window.Standar = {
    get state() { return S; }, modal, close, esc, call,
    openPanel, openSupport, afterSuccess, openAbout, openReport,
  };

  async function start() {
    const header = document.querySelector("header");
    if (header && !$("#stdBell")) {
      const bell = document.createElement("button");
      bell.className = "iconbtn std-bell"; bell.id = "stdBell"; bell.textContent = "🔔";
      bell.onclick = openPanel;
      const right = document.createElement("div");
      right.style.cssText = "display:flex;gap:8px";
      const settings = $("#btnSettings");
      header.appendChild(right);
      const theme = $("#btnTheme");
      if (theme) right.appendChild(theme);
      right.appendChild(bell);
      if (settings) right.appendChild(settings);
    }
    try { S = await call("/state"); } catch { return; }
    renderBell();
    byline();
    if (S.important) showImportant(S.important);
    else if (S.nudge) showNudge();
    document.dispatchEvent(new CustomEvent("standar:ready"));
  }
  document.readyState === "loading" ? document.addEventListener("DOMContentLoaded", start) : start();
})();
