// SearchTalent - модуль «Найм»: вебінтерфейс без фреймворків (AGENTS.md, «Вебінтерфейс»).
// Екрани = варіанти використання: UC35 (вакансії, відгук), UC32 (компанії й команда), UC33 (верифікація),
// UC34 (вакансія й переходи діаграми станів), UC36 (відгуки кандидатів), UC41/UC42 (щоденне обслуговування).
// Правила перевіряє сервер (домен); інтерфейс лише показує дії й повідомлення про відмови.
"use strict";

const STATE = { DRAFT: "Чернетка", OPEN: "Відкрита", CLOSED: "Закрита", EXPIRED: "Прострочена", TRASH: "Кошик", ERASED: "Стерта" };
const KIND = { JOB: "Робота", INTERNSHIP: "Стажування", FREELANCE: "Фриланс", COLLABORATION: "Співпраця" };
const ROLE = { OWNER: "Власник", ADMIN: "Адміністратор", RECRUITER: "Рекрутер" };
const INVITE = { PENDING: "запрошення надіслано", ACCEPTED: "у команді", DECLINED: "відхилено" };
const MODERATION = { APPROVED: "схвалена", UNDER_REVIEW: "на перевірці модератора", RESTRICTED: "обмежена", REMOVED: "прибрана модератором" };
const APP_STATUS = { NEW: "Новий", VIEWED: "Переглянуто", SHORTLISTED: "У короткому списку", REJECTED: "Відмова", HIRED: "Найнято", WITHDRAWN: "Відкликано" };
// Кнопки подій діаграми станів (номери переходів - Лаб. 10)
const EVENT = {
  PUBLISH: ["Опублікувати", "T2", "primary"],
  EXTEND: ["Продовжити на 60 днів", "I1 / T5 / T6", ""],
  CLOSE: ["Закрити", "T3", ""],
  DELETE: ["Видалити в кошик", "T7", "danger"],
  RESTORE: ["Відновити", "T8, H*", "primary"],
  ERASE: ["Стерти назавжди", "T9", "danger"],
};
const NOTE = {
  APPLICATION_RECEIVED: "Новий відгук на вакансію",
  APPLICATION_STATUS: "Змінено статус вашого відгуку",
  VACANCY_EXPIRED: "Термін дії вакансії минув",
  VACANCY_APPROVED: "Модератор схвалив вакансію",
  MODERATION_DECISION: "Рішення модератора щодо вакансії",
  COMPANY_INVITE: "Вас запрошено до команди компанії",
  COMPANY_INVITE_ACCEPTED: "Запрошення до команди прийнято",
  COMPANY_INVITE_DECLINED: "Запрошення до команди відхилено",
  COMPANY_VERIFIED: "Компанію верифіковано",
};

const $ = (sel, root = document) => root.querySelector(sel);
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const date = (iso) => (iso ? new Date(iso).toLocaleDateString("uk-UA") : "-");
const dateTime = (iso) => (iso ? new Date(iso).toLocaleString("uk-UA", { dateStyle: "short", timeStyle: "short" }) : "");
const pill = (cls, text) => `<span class="pill ${cls}">${esc(text)}</span>`;

let session = { users: [] };
let me = null;
const userId = () => localStorage.getItem("st-user") || "u-maria";

// ---------- API ----------

async function api(method, path, data) {
  const opts = { method, headers: { "X-User": userId() } };
  if (data) {
    opts.headers["Content-Type"] = "application/x-www-form-urlencoded; charset=utf-8";
    opts.body = new URLSearchParams(data).toString();
  }
  const res = await fetch("/api/" + path, opts);
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(body.error || "Помилка " + res.status);
  return body;
}

function toast(text, kind = "") {
  const t = $("#toast");
  t.textContent = text;
  t.className = "toast " + kind;
  t.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (t.hidden = true), 4200);
}

/** Виконати дію й перемалювати екран; помилку сервера показати повідомленням. */
async function act(fn, okText) {
  try {
    const r = await fn();
    if (okText) toast(okText, "ok");
    await refreshHeader();
    await render();
    return r;
  } catch (e) {
    toast(e.message, "error");
  }
}

// ---------- шапка ----------

async function refreshHeader() {
  session = await api("GET", "session");
  me = await api("GET", "me");
  const sel = $("#user");
  sel.innerHTML = session.users.map((u) => `<option value="${esc(u.id)}">${esc(u.name)}${u.admin ? " (адмін)" : ""}</option>`).join("");
  sel.value = userId();
  $("#today").textContent = date(session.now) + (session.offsetDays ? ` (+${session.offsetDays} дн.)` : "");
  $("#nav-moderation").hidden = !me.user.admin;
  const badge = $("#unread");
  badge.hidden = !me.unread;
  badge.textContent = me.unread;
}

// ---------- маршрутизація ----------

const routes = [
  [/^#?\/?$/, viewVacancies, "vacancies"],
  [/^#\/v\/([^/]+)$/, viewVacancy, "vacancies"],
  [/^#\/my$/, viewMyApplications, "my"],
  [/^#\/companies$/, viewCompanies, "companies"],
  [/^#\/c\/([^/]+)$/, viewCompany, "companies"],
  [/^#\/moderation$/, viewModeration, "moderation"],
  [/^#\/inbox$/, viewInbox, "inbox"],
];

async function render() {
  const hash = location.hash || "#/";
  for (const [re, view, nav] of routes) {
    const m = hash.match(re);
    if (!m) continue;
    document.querySelectorAll("[data-nav]").forEach((a) => a.classList.toggle("active", a.dataset.nav === nav));
    try {
      $("#view").innerHTML = await view(...m.slice(1).map(decodeURIComponent));
    } catch (e) {
      $("#view").innerHTML = `<div class="empty">${esc(e.message)}</div>`;
    }
    return;
  }
  $("#view").innerHTML = `<div class="empty">Сторінку не знайдено</div>`;
}

// ---------- спільні фрагменти ----------

function payText(v) {
  if (v.payFrom == null && v.payTo == null) return "Оплата не вказана";
  if (v.payFrom != null && v.payTo != null) return `$${v.payFrom} - $${v.payTo}`;
  return v.payFrom != null ? `від $${v.payFrom}` : `до $${v.payTo}`;
}

function vacancyRow(v, { showState = false } = {}) {
  const badges = [];
  if (showState) badges.push(pill("s-" + v.state, STATE[v.state]));
  if (showState && v.moderation !== "APPROVED") badges.push(pill("m-" + v.moderation, MODERATION[v.moderation]));
  return `<div class="card vac">
    <div>
      <h3><a href="#/v/${esc(v.id)}">${esc(v.title)}</a></h3>
      <div class="meta">${esc(v.company.name)}${v.company.verified ? " ✓" : ""} · ${KIND[v.kind]}
        ${v.validUntil && v.state === "OPEN" ? ` · діє до ${date(v.validUntil)}` : ""}
        ${showState ? ` · відгуків: ${v.applicationsCount}` : ""}</div>
      <div class="tags">${v.skills.map((s) => `<span class="tag">${esc(s)}</span>`).join("")}</div>
    </div>
    <div style="text-align:right">
      <div class="pay">${esc(payText(v))}</div>
      <div class="tags" style="justify-content:flex-end">${badges.join("")}</div>
    </div>
  </div>`;
}

// ---------- UC35: вакансії ----------

async function viewVacancies() {
  const f = viewVacancies.filters || {};
  const query = new URLSearchParams(Object.entries(f).filter(([, v]) => v)).toString();
  const list = await api("GET", "vacancies" + (query ? "?" + query : ""));
  return `<div class="head"><div><h1>Вакансії</h1>
      <p class="muted">Відкриті вакансії, схвалені модерацією. Добір - <code>Вакансія.відповідає(ЗбереженийПошук)</code>.</p></div></div>
    <form class="filters" onsubmit="return searchVacancies(event)">
      <input name="q" placeholder="Пошук за назвою" value="${esc(f.q)}">
      <select name="kind"><option value="">Будь-який вид</option>
        ${Object.entries(KIND).map(([k, t]) => `<option value="${k}" ${f.kind === k ? "selected" : ""}>${t}</option>`).join("")}</select>
      <input name="skill" placeholder="Навичка, напр. Java" value="${esc(f.skill)}">
      <button class="primary">Знайти</button>
    </form>
    <div class="list">${list.length ? list.map((v) => vacancyRow(v)).join("") : `<div class="empty">Нічого не знайдено</div>`}</div>`;
}

function searchVacancies(e) {
  e.preventDefault();
  viewVacancies.filters = Object.fromEntries(new FormData(e.target));
  render();
  return false;
}

async function viewVacancy(id) {
  const v = await api("GET", "vacancies/" + encodeURIComponent(id));
  const side = v.isMember || v.isAdmin ? manageBlock(v) : candidateBlock(v);
  const status = [pill("s-" + v.state, STATE[v.state])];
  if (v.moderation !== "APPROVED") status.push(pill("m-" + v.moderation, MODERATION[v.moderation]));
  return `<p class="muted"><a href="#/">← Вакансії</a> · <a href="#/c/${esc(v.company.slug)}">${esc(v.company.name)}</a></p>
    <div class="head"><div><h1>${esc(v.title)}</h1>
      <div class="muted">${esc(v.company.name)}${v.company.verified ? " ✓ верифікована" : " · неверифікована"} · ${KIND[v.kind]} · автор ${esc(v.author.name)}</div></div>
      <div style="text-align:right"><div class="pay">${esc(payText(v))}</div><div class="tags" style="justify-content:flex-end">${status.join("")}</div></div></div>
    <div class="grid">
      <div>
        <div class="card"><h2>Опис</h2><p class="desc">${esc(v.description) || '<span class="muted">Опис порожній</span>'}</p>
          <div class="tags">${v.skills.map((s) => `<span class="tag">${esc(s)}</span>`).join("")}</div>
          ${v.validUntil ? `<p class="muted" style="margin-top:12px">Дійсна до ${date(v.validUntil)}</p>` : ""}</div>
        ${v.isMember ? editBlock(v) + applicationsBlock(v) : ""}
      </div>
      <div>${side}</div>
    </div>`;
}

function candidateBlock(v) {
  if (!me) return "";
  const mine = v.myApplication;
  if (mine) {
    return `<div class="card"><h2>Ваш відгук</h2>
      <p>${pill("a-" + mine.status, APP_STATUS[mine.status])} <span class="muted">від ${dateTime(mine.submittedAt)}</span></p>
      ${mine.projects.length ? `<p class="muted">Проєкти: ${mine.projects.map((p) => esc(p.title)).join(", ")}</p>` : ""}
      ${mine.status !== "WITHDRAWN" ? `<button class="danger" onclick="withdraw('${esc(v.id)}')">Відкликати відгук</button>` : ""}</div>`;
  }
  const projects = v.myProjects || [];
  return `<div class="card"><h2>Відгукнутися</h2>
    <form onsubmit="return applyTo(event, '${esc(v.id)}')">
      <label class="field"><span>Супровідний лист</span><textarea name="coverLetter" placeholder="Коротко про себе"></textarea></label>
      <div class="field checks"><span class="muted">Проєкти з портфоліо (1-3)</span>
        ${projects.length ? projects.map((p) => `<label><input type="checkbox" name="project" value="${esc(p.id)}"> ${esc(p.title)}</label>`).join("")
          : '<p class="muted">У вас немає проєктів</p>'}</div>
      <button class="primary">Надіслати відгук</button>
    </form></div>`;
}

function applyTo(e, id) {
  e.preventDefault();
  const fd = new FormData(e.target);
  act(() => api("POST", `vacancies/${encodeURIComponent(id)}/apply`, {
    coverLetter: fd.get("coverLetter"),
    projects: fd.getAll("project").join(","),
  }), "Відгук надіслано");
  return false;
}

function withdraw(id) {
  if (confirm("Відкликати відгук? Прикріплені проєкти буде знято.")) {
    act(() => api("POST", `vacancies/${encodeURIComponent(id)}/withdraw`), "Відгук відкликано");
  }
}

// ---------- UC34: керування вакансією ----------

function manageBlock(v) {
  const buttons = (v.buttons || []).filter((e) => v.isMember || e === "ERASE").map((e) => {
    const [text, tr, cls] = EVENT[e];
    return `<button class="${cls}" onclick="fireEvent('${esc(v.id)}','${e}')">${text} <span class="muted">${tr}</span></button>`;
  });
  return `<div class="card"><h2>Стан: ${esc(STATE[v.state])}</h2>
      ${v.state === "TRASH" ? `<div class="note">У кошику з ${date(v.deletedAt)}. ${v.trashCopy ? "Копію збережено (entry / зберегтиКопію)." : ""}
        Відновлення поверне вакансію в попередній стан (історія H*).</div>` : ""}
      ${v.moderation === "UNDER_REVIEW" ? `<div class="note">Вакансія на перевірці модератора й прихована від кандидатів
        (${v.company.verified ? "текст має ознаки шахрайства" : "компанія не верифікована"}).</div>` : ""}
      <div class="actions" style="flex-direction:column;align-items:stretch">${buttons.join("") || '<span class="muted">Дій немає</span>'}</div></div>
    <div class="card"><h3>Журнал переходів</h3>
      <ol class="history">${(v.history || []).map((h) => `<li>${esc(h)}</li>`).join("") || "<li>порожній</li>"}</ol></div>`;
}

function fireEvent(id, event) {
  if (event === "ERASE" && !confirm("Стерти вакансію назавжди?")) return;
  act(async () => {
    const r = await api("POST", `vacancies/${encodeURIComponent(id)}/events/${event}`);
    if (r.erased) location.hash = "#/companies";
    return r;
  }, EVENT[event][0] + ": виконано");
}

function editBlock(v) {
  if (v.state === "TRASH") return "";
  return `<div class="card"><h2>Редагування</h2>
    <form onsubmit="return saveVacancy(event, '${esc(v.id)}')">
      <label class="field"><span>Назва</span><input name="title" value="${esc(v.title)}" required></label>
      <label class="field"><span>Опис (для публікації - не менше 80 символів)</span><textarea name="description">${esc(v.description)}</textarea></label>
      <div class="row">
        <label class="field"><span>Оплата від, $</span><input name="payFrom" type="number" min="0" value="${v.payFrom ?? ""}"></label>
        <label class="field"><span>Оплата до, $</span><input name="payTo" type="number" min="0" value="${v.payTo ?? ""}"></label>
      </div>
      <label class="field"><span>Додати навички (через кому; не більше 15)</span><input name="skills" placeholder="Docker, Kafka"></label>
      <button class="primary">Зберегти</button>
    </form></div>`;
}

function saveVacancy(e, id) {
  e.preventDefault();
  act(() => api("POST", `vacancies/${encodeURIComponent(id)}/edit`, Object.fromEntries(new FormData(e.target))), "Збережено");
  return false;
}

// ---------- UC36: відгуки кандидатів ----------

function applicationsBlock(v) {
  const apps = v.applications || [];
  return `<div class="card"><h2>Відгуки кандидатів (${apps.length})</h2>
    ${apps.length ? apps.map((a) => `<div class="app">
        <div class="vac"><div><h3>${esc(a.candidate.name)}</h3><div class="muted">${dateTime(a.submittedAt)}</div></div>
          <div>${pill("a-" + a.status, APP_STATUS[a.status])}</div></div>
        ${a.coverLetter ? `<p class="desc" style="margin-top:8px">${esc(a.coverLetter)}</p>` : ""}
        ${a.projects.length ? `<div class="tags">${a.projects.map((p) => `<span class="tag" title="${esc(p.description)}">📁 ${esc(p.title)}</span>`).join("")}</div>` : ""}
        ${a.status !== "WITHDRAWN" ? `<div class="actions" style="margin-top:10px">
          ${["VIEWED", "SHORTLISTED", "REJECTED", "HIRED"].filter((s) => s !== a.status)
            .map((s) => `<button onclick="setStatus('${esc(v.id)}','${esc(a.candidate.id)}','${s}')">${APP_STATUS[s]}</button>`).join("")}</div>` : ""}
      </div>`).join("") : '<p class="muted">Відгуків ще немає</p>'}</div>`;
}

function setStatus(vacancyId, candidateId, status) {
  act(() => api("POST", `vacancies/${encodeURIComponent(vacancyId)}/applications/${encodeURIComponent(candidateId)}/status`, { status }),
    "Статус відгуку: " + APP_STATUS[status]);
}

// ---------- мої відгуки ----------

async function viewMyApplications() {
  const list = await api("GET", "my/applications");
  return `<h1>Мої відгуки</h1><p class="muted">Відгук можна відкликати, поки його не відкликано.</p>
    <div class="list" style="margin-top:16px">${list.length ? list.map((a) => `<div class="card vac">
      <div><h3><a href="#/v/${esc(a.vacancy.id)}">${esc(a.vacancy.title)}</a></h3>
        <div class="meta">${esc(a.vacancy.company.name)} · подано ${dateTime(a.submittedAt)}${a.viewedAt ? " · переглянуто " + dateTime(a.viewedAt) : ""}</div>
        ${a.projects.length ? `<div class="tags">${a.projects.map((p) => `<span class="tag">${esc(p.title)}</span>`).join("")}</div>` : ""}</div>
      <div>${pill("a-" + a.status, APP_STATUS[a.status])}</div></div>`).join("")
      : `<div class="empty">Ви ще не відгукувалися. <a href="#/">Переглянути вакансії</a></div>`}</div>`;
}

// ---------- UC32: компанії ----------

async function viewCompanies() {
  const all = await api("GET", "companies");
  const mine = me.companies;
  const pending = mine.filter((m) => m.status === "PENDING");
  return `<div class="grid"><div>
      <h1>Компанії</h1><p class="muted">Сторінки компаній і їхні відкриті вакансії.</p>
      ${pending.map((m) => `<div class="card note" style="border-left-color:var(--warn)">
        Вас запрошено до команди <b>${esc(m.company.name)}</b> як «${ROLE[m.role]}».
        <div class="actions" style="margin-top:8px">
          <button class="primary" onclick="respond('${esc(m.company.slug)}','accept')">Прийняти</button>
          <button onclick="respond('${esc(m.company.slug)}','decline')">Відхилити</button></div></div>`).join("")}
      <div class="list" style="margin-top:16px">${all.map((c) => {
        const my = mine.find((m) => m.company.slug === c.slug && m.status === "ACCEPTED");
        return `<div class="card vac"><div><h3><a href="#/c/${esc(c.slug)}">${esc(c.name)}</a></h3>
          <div class="meta">${esc(c.type)} · ${c.verified ? "верифікована ✓" : "неверифікована"} · відкритих вакансій: ${c.openVacancies}</div></div>
          <div>${my ? pill("s-OPEN", ROLE[my.role]) : ""}</div></div>`;
      }).join("")}</div>
    </div>
    <div class="card"><h2>Створити сторінку компанії</h2>
      <form onsubmit="return createCompany(event)">
        <label class="field"><span>Назва</span><input name="name" required></label>
        <label class="field"><span>Slug (адреса сторінки)</span><input name="slug" placeholder="my-company" required pattern="[a-z0-9]+(-[a-z0-9]+)*"></label>
        <label class="field"><span>Тип</span><select name="type"><option value="product">Продуктова</option>
          <option value="outsourcing">Аутсорсинг</option><option value="startup">Стартап</option><option value="agency">Агенція</option></select></label>
        <p class="muted">Ви станете власником компанії. Нові вакансії неверифікованої компанії спершу перевіряє модератор.</p>
        <button class="primary">Створити</button>
      </form></div></div>`;
}

function createCompany(e) {
  e.preventDefault();
  const data = Object.fromEntries(new FormData(e.target));
  act(async () => {
    const c = await api("POST", "companies", data);
    location.hash = "#/c/" + c.slug;
  }, "Компанію створено");
  return false;
}

function respond(slug, answer) {
  act(() => api("POST", `companies/${encodeURIComponent(slug)}/members/respond`, { answer }),
    answer === "accept" ? "Ви в команді" : "Запрошення відхилено");
}

async function viewCompany(slug) {
  const c = await api("GET", "companies/" + encodeURIComponent(slug));
  const groups = ["DRAFT", "OPEN", "CLOSED", "EXPIRED", "TRASH"].map((s) => [s, c.vacancies.filter((v) => v.state === s)]);
  const vacancies = c.isMember
    ? groups.filter(([, l]) => l.length).map(([s, l]) => `<div class="stategroup"><h3>${STATE[s]} (${l.length})</h3>
        <div class="list">${l.map((v) => vacancyRow(v, { showState: true })).join("")}</div></div>`).join("") || '<div class="empty">Вакансій ще немає</div>'
    : `<div class="list">${c.vacancies.map((v) => vacancyRow(v)).join("") || '<div class="empty">Відкритих вакансій немає</div>'}</div>`;
  return `<p class="muted"><a href="#/companies">← Компанії</a></p>
    <div class="head"><div><h1>${esc(c.name)}</h1>
      <div class="muted">${esc(c.type)} · ${c.verified ? "верифікована " + date(c.verifiedAt) + " ✓" : "неверифікована"}
      ${c.myRole && c.myStatus === "ACCEPTED" ? " · ваша роль: " + ROLE[c.myRole] : ""}</div></div></div>
    <div class="grid"><div>
        ${c.isMember ? newVacancyBlock(c) : ""}
        <h2>Вакансії</h2>${vacancies}
      </div>
      <div>${c.canEdit && !c.verified ? verifyBlock(c) : ""}${teamBlock(c)}</div></div>`;
}

function newVacancyBlock(c) {
  return `<details class="card"><summary><b>Створити вакансію</b> <span class="muted">- чернетка (T1), опублікувати можна зі сторінки вакансії</span></summary>
    <form style="margin-top:14px" onsubmit="return createVacancy(event, '${esc(c.slug)}')">
      <div class="row"><label class="field"><span>Назва</span><input name="title" required></label>
        <label class="field"><span>Вид</span><select name="kind">${Object.entries(KIND).map(([k, t]) => `<option value="${k}">${t}</option>`).join("")}</select></label></div>
      <label class="field"><span>Опис (не менше 80 символів для публікації)</span><textarea name="description"></textarea></label>
      <div class="row"><label class="field"><span>Оплата від, $</span><input name="payFrom" type="number" min="0"></label>
        <label class="field"><span>Оплата до, $</span><input name="payTo" type="number" min="0"></label>
        <label class="field"><span>Навички через кому</span><input name="skills"></label></div>
      <button class="primary">Створити чернетку</button>
    </form></details>`;
}

function createVacancy(e, slug) {
  e.preventDefault();
  const data = Object.fromEntries(new FormData(e.target));
  act(async () => {
    const v = await api("POST", `companies/${encodeURIComponent(slug)}/vacancies`, data);
    location.hash = "#/v/" + v.id;
  }, "Чернетку створено");
  return false;
}

// UC33: верифікація
function verifyBlock(c) {
  return `<div class="card"><h2>Верифікація компанії</h2>
    <p class="muted">Код надсилається листом на робочу адресу. У демо лист приходить у розділ «Сповіщення».</p>
    <div class="actions" style="margin-bottom:12px"><button onclick="requestCode('${esc(c.slug)}')">Надіслати код</button></div>
    <form class="actions" onsubmit="return confirmCode(event, '${esc(c.slug)}')">
      <input name="code" placeholder="6 цифр" maxlength="6" style="width:110px" required>
      <button class="primary">Підтвердити</button></form></div>`;
}

function requestCode(slug) {
  act(() => api("POST", `companies/${encodeURIComponent(slug)}/verification/request`), "Код надіслано - перевірте «Сповіщення»");
}

function confirmCode(e, slug) {
  e.preventDefault();
  act(() => api("POST", `companies/${encodeURIComponent(slug)}/verification/confirm`, Object.fromEntries(new FormData(e.target))),
    "Компанію верифіковано");
  return false;
}

function teamBlock(c) {
  return `<div class="card"><h2>Команда (${c.team.length} з 25)</h2>
    ${c.team.map((m) => `<div class="vac" style="padding:6px 0"><span>${esc(m.user.name)}</span>
      <span class="muted">${ROLE[m.role]}${m.status === "PENDING" ? " · " + INVITE[m.status] : ""}</span></div>`).join("")}
    ${c.canEdit && c.candidates?.length ? `<form style="margin-top:14px" onsubmit="return invite(event, '${esc(c.slug)}')">
      <h3>Запросити учасника</h3>
      <div class="row"><select name="userId">${c.candidates.map((u) => `<option value="${esc(u.id)}">${esc(u.name)}</option>`).join("")}</select>
        <select name="role"><option value="RECRUITER">Рекрутер</option><option value="ADMIN">Адміністратор</option></select></div>
      <button style="margin-top:10px">Запросити</button></form>` : ""}</div>`;
}

function invite(e, slug) {
  e.preventDefault();
  act(() => api("POST", `companies/${encodeURIComponent(slug)}/members`, Object.fromEntries(new FormData(e.target))), "Запрошення надіслано");
  return false;
}

// ---------- модерація (адміністратор платформи) ----------

async function viewModeration() {
  if (!me.user.admin) return `<div class="empty">Доступно лише адміністратору платформи</div>`;
  const list = await api("GET", "moderation");
  return `<h1>Модерація вакансій</h1>
    <p class="muted">Вакансії неверифікованих компаній і з підозрілим текстом (UC34, А1) приховані до рішення модератора.</p>
    <div class="list" style="margin-top:16px">${list.length ? list.map((v) => `<div class="card">
      <div class="vac"><div><h3><a href="#/v/${esc(v.id)}">${esc(v.title)}</a></h3>
        <div class="meta">${esc(v.company.name)} · ${v.company.verified ? "верифікована" : "неверифікована"}
        ${v.fraudSuspected ? ' · <b style="color:var(--bad)">ознаки шахрайства</b>' : ""}</div></div>
        <div>${pill("s-" + v.state, STATE[v.state])}</div></div>
      <p class="desc" style="margin-top:10px">${esc(v.description)}</p>
      <div class="actions"><button class="primary" onclick="moderate('${esc(v.id)}','APPROVED')">Схвалити</button>
        <button class="danger" onclick="moderate('${esc(v.id)}','REMOVED')">Прибрати</button></div></div>`).join("")
      : `<div class="empty">Черга порожня</div>`}</div>`;
}

function moderate(id, decision) {
  act(() => api("POST", "moderation/" + encodeURIComponent(id), { decision }), decision === "APPROVED" ? "Вакансію схвалено" : "Вакансію прибрано");
}

// ---------- сповіщення й листи ----------

async function viewInbox() {
  const list = await api("GET", "notifications");
  const html = `<div class="head"><h1>Сповіщення</h1>
      ${list.some((n) => !n.read) ? `<button onclick="markRead()">Позначити все прочитаним</button>` : ""}</div>
    <div class="card">${list.length ? list.map((n) => `<div class="inbox-item ${n.read ? "" : "unread"}">
      <div>${n.kind === "mail" ? `✉ Лист: ${esc(n.subject)}<div class="mail">${esc(n.body)}</div>`
        : `${esc(NOTE[n.type] || n.type)}${n.objectId ? ` · ${objectLink(n)}` : ""}`}</div>
      <span class="when">${dateTime(n.at)}</span></div>`).join("") : '<p class="muted">Сповіщень немає</p>'}</div>`;
  return html;
}

function objectLink(n) {
  const company = n.type.startsWith("COMPANY_");
  return `<a href="#/${company ? "c" : "v"}/${esc(n.objectId)}">${esc(n.objectId)}</a>`;
}

function markRead() {
  act(() => api("POST", "notifications/read"));
}

// ---------- демо-панель ----------

document.addEventListener("click", (e) => {
  const adv = e.target.closest("[data-advance]");
  if (adv) {
    act(() => api("POST", "system/advance", { days: adv.dataset.advance }), `Час зсунуто на ${adv.dataset.advance} дн.`);
  }
});

$("#daily").addEventListener("click", () => {
  act(async () => {
    const r = await api("POST", "system/daily");
    toast(`Щоденне обслуговування: прострочено вакансій - ${r.expired} (T4)`, "ok");
  });
});

$("#user").addEventListener("change", (e) => {
  localStorage.setItem("st-user", e.target.value);
  refreshHeader().then(render);
});

window.addEventListener("hashchange", render);
refreshHeader().then(render).catch((e) => toast(e.message, "error"));
