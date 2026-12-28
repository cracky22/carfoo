let adminOpen = false,
  adminUsers = [],
  adminLoading = false,
  adminMsg = "",
  adminMsgOk = false,
  adminPwTarget = null,
  adminCreateOpen = false;

function setAdminMsg(msg, ok = false) {
  adminMsg = msg;
  adminMsgOk = ok;
}

function adminErrorText(e, fallback) {
  const code = e && e.code;
  const map = {
    user_exists: "Benutzername existiert bereits",
    invalid_username: "Ungültiger Benutzername (3–32 Zeichen: A–Z, 0–9, _, ., -)",
    too_short: `Passwort mindestens ${authConfig.minPw} Zeichen`,
    not_found: "Benutzer nicht gefunden",
    cannot_demote_self: "Du kannst dir selbst die Admin-Rechte nicht entziehen",
    cannot_delete_self: "Du kannst deinen eigenen Account nicht löschen",
    last_admin: "Es muss mindestens ein Admin übrig bleiben",
    forbidden: "Keine Admin-Berechtigung",
  };
  return map[code] || fallback;
}

async function toggleAdmin() {
  adminOpen = !adminOpen;
  adminPwTarget = null;
  if (adminOpen) {
    setAdminMsg("");
    await loadAdminUsers();
  } else {
    draw();
  }
}

async function loadAdminUsers() {
  if (!me.isAdmin) return;
  adminLoading = true;
  draw();
  try {
    const r = await api("admin/users", {}, 1);
    adminUsers = r.users || [];
    authConfig.signupEnabled = !!r.signupEnabled;
  } catch (e) {
    if (e && e.status == 401) return logout();
    setAdminMsg(adminErrorText(e, "Benutzerliste konnte nicht geladen werden"));
  } finally {
    adminLoading = false;
    draw();
  }
}

async function toggleSignupSetting() {
  const next = !authConfig.signupEnabled;
  try {
    const r = await api("admin/settings", { signupEnabled: next }, 1);
    authConfig.signupEnabled = !!r.signupEnabled;
    setAdminMsg(
      authConfig.signupEnabled
        ? "Öffentliche Registrierung aktiviert"
        : "Öffentliche Registrierung deaktiviert",
      true,
    );
    draw();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Einstellung konnte nicht gespeichert werden"));
    draw();
  }
}

async function adminCreateUser() {
  const user = ($("#acu")?.value || "").trim(),
    password = $("#acp")?.value || "",
    isAdmin = !!$("#aca")?.checked;
  if (!/^[A-Za-z0-9_.-]{3,32}$/.test(user)) {
    setAdminMsg("Benutzername: 3–32 Zeichen (A–Z, 0–9, _, ., -)");
    return draw();
  }
  if (password.length < authConfig.minPw) {
    setAdminMsg(`Passwort mindestens ${authConfig.minPw} Zeichen`);
    return draw();
  }
  try {
    await api("admin/users/create", { user, password, isAdmin }, 1);
    adminCreateOpen = false;
    setAdminMsg(`Benutzer "${user}" angelegt`, true);
    await loadAdminUsers();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Benutzer konnte nicht angelegt werden"));
    draw();
  }
}

async function adminSavePassword() {
  const target = adminPwTarget,
    password = $("#arp")?.value || "";
  if (!target) return;
  if (password.length < authConfig.minPw) {
    setAdminMsg(`Passwort mindestens ${authConfig.minPw} Zeichen`);
    return draw();
  }
  try {
    await api("admin/users/password", { user: target, password }, 1);
    adminPwTarget = null;
    setAdminMsg(`Passwort für "${target}" zurückgesetzt`, true);
    await loadAdminUsers();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Passwort konnte nicht zurückgesetzt werden"));
    draw();
  }
}

async function adminToggleRole(name, nextAdmin) {
  const action = nextAdmin ? "Admin-Rechte geben" : "Admin-Rechte entziehen";
  if (!confirm(`"${name}" wirklich ${action}?`)) return;
  try {
    await api("admin/users/role", { user: name, isAdmin: nextAdmin }, 1);
    setAdminMsg(`Rolle für "${name}" aktualisiert`, true);
    await loadAdminUsers();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Rolle konnte nicht geändert werden"));
    draw();
  }
}

async function adminPurgeUser(name) {
  const label = name ? `für "${name}"` : "für ALLE Nutzer";
  if (!confirm(`Endgültig gelöschte Einträge ${label} bereinigen?`)) return;
  try {
    const r = await api("admin/users/purge", name ? { user: name } : {}, 1);
    setAdminMsg(`Bereinigt (${label}): ${r.cars} Autos, ${r.entries} Einträge`, true);
    await loadAdminUsers();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Bereinigung fehlgeschlagen"));
    draw();
  }
}

async function adminDeleteUser(name) {
  if (
    !confirm(
      `Benutzer "${name}" wirklich löschen? Alle Autos, Einträge und Sessions dieses Nutzers werden unwiderruflich entfernt.`,
    )
  )
    return;
  try {
    await api("admin/users/delete", { user: name }, 1);
    if (adminPwTarget == name) adminPwTarget = null;
    setAdminMsg(`Benutzer "${name}" gelöscht`, true);
    await loadAdminUsers();
  } catch (e) {
    setAdminMsg(adminErrorText(e, "Benutzer konnte nicht gelöscht werden"));
    draw();
  }
}

function renderAdminPanel() {
  const totalDeleted = adminUsers.reduce((sum, u) => sum + (u.deletedCount || 0), 0);
  const rows = adminUsers
    .map((u) => {
      const isSelf = u.name == me.user;
      const safe = esc(u.name);
      const jsName = u.name.replace(/\\/g, "\\\\").replace(/'/g, "\\'");
      return `<tr>
        <td><b>${safe}</b> ${u.isAdmin ? `<span class="badge admin">Admin</span>` : ""} ${isSelf ? `<span class="badge me">Du</span>` : ""}<br>
        <small>${u.carsCount} Autos · ${u.entriesCount} Einträge · ${u.tokensCount} Sessions${u.deletedCount ? ` · ${u.deletedCount} gelöscht` : ""}</small></td>
        <td style="text-align:right">
          <div class="admin-actions">
            <button class="sm sec" onclick="adminPwTarget='${jsName}';setAdminMsg('');draw()">Passwort</button>
            <button class="sm sec" ${isSelf && u.isAdmin ? "disabled" : ""} onclick="adminToggleRole('${jsName}', ${!u.isAdmin})">${u.isAdmin ? "Entmachten" : "Admin +"}</button>
            <button class="sm sec" ${!u.deletedCount ? "disabled" : ""} onclick="adminPurgeUser('${jsName}')">Bereinigen</button>
            <button class="sm danger" ${isSelf ? "disabled" : ""} onclick="adminDeleteUser('${jsName}')">Löschen</button>
          </div>
        </td>
      </tr>`;
    })
    .join("");

  let sub = "";
  if (adminCreateOpen) {
    sub += `<div class="admin-sub">
      <b>Neuen Benutzer anlegen</b>
      <input id="acu" placeholder="Benutzername (3–32 Zeichen)" autocomplete="off">
      <input id="acp" type="password" placeholder="Passwort (min. ${authConfig.minPw} Zeichen)" autocomplete="new-password">
      <label style="display:flex;gap:8px;align-items:center;margin:6px 0"><input type="checkbox" id="aca" style="width:auto;min-height:0"> Als Admin anlegen</label>
      <div class="row">
        <button class="sm" onclick="adminCreateUser()">Anlegen</button>
        <button class="sm sec" onclick="adminCreateOpen=false;draw()">Abbrechen</button>
      </div>
    </div>`;
  }
  if (adminPwTarget) {
    sub += `<div class="admin-sub">
      <b>Passwort zurücksetzen: ${esc(adminPwTarget)}</b>
      <input id="arp" type="password" placeholder="Neues Passwort (min. ${authConfig.minPw} Zeichen)" autocomplete="new-password">
      <small>Andere aktive Sessions des Nutzers werden abgemeldet.</small>
      <div class="row" style="margin-top:6px">
        <button class="sm" onclick="adminSavePassword()">Speichern</button>
        <button class="sm sec" onclick="adminPwTarget=null;draw()">Abbrechen</button>
      </div>
    </div>`;
  }

  return `<div class="card">
    <div class="row" style="justify-content:space-between;margin-bottom:8px">
      <b style="font-size:1.1em">Admin-Panel · Benutzerverwaltung</b>
      <div class="row">
        <button class="sm sec" onclick="loadAdminUsers()">Aktualisieren</button>
        <button class="sm sec" onclick="adminOpen=false;adminPwTarget=null;draw()">Schließen</button>
      </div>
    </div>
    <div class="row" style="margin-bottom:8px">
      <button class="sm ${authConfig.signupEnabled ? "" : "sec"}" onclick="toggleSignupSetting()">Registrierung: ${authConfig.signupEnabled ? "An" : "Aus"}</button>
      <button class="sm" onclick="adminCreateOpen=!adminCreateOpen;adminPwTarget=null;setAdminMsg('');draw()">+ Benutzer</button>
      <button class="sm sec" ${totalDeleted ? "" : "disabled"} onclick="adminPurgeUser(null)">Alle gelöschten bereinigen (${totalDeleted})</button>
    </div>
    ${adminMsg ? `<p class="msg ${adminMsgOk ? "ok" : ""}" style="margin-bottom:8px">${esc(adminMsg)}</p>` : ""}
    ${sub}
    ${adminLoading ? `<p><small>Lade Benutzer…</small></p>` : `<div class="admin-scroll"><table>${rows || `<tr><td><small>Keine Benutzer gefunden</small></td></tr>`}</table></div>`}
  </div>`;
}
