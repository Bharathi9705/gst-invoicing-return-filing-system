// Shared shell for every page: sidebar navigation, top bar, API helper, formatting, theme.
(function () {
  try { var t = localStorage.getItem('theme'); if (t) document.documentElement.setAttribute('data-theme', t); } catch (e) {}
})();

const ICONS = {
  grid: '<rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="14" y="14" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/>',
  briefcase: '<rect x="2" y="7" width="20" height="14" rx="2" ry="2"/><path d="M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16"/>',
  hash: '<line x1="4" y1="9" x2="20" y2="9"/><line x1="4" y1="15" x2="20" y2="15"/><line x1="10" y1="3" x2="8" y2="21"/><line x1="16" y1="3" x2="14" y2="21"/>',
  users: '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
  truck: '<rect x="1" y="3" width="15" height="13"/><polygon points="16 8 20 8 23 11 23 16 16 16 16 8"/><circle cx="5.5" cy="18.5" r="2.5"/><circle cx="18.5" cy="18.5" r="2.5"/>',
  tag: '<path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"/><line x1="7" y1="7" x2="7.01" y2="7"/>',
  file: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/>',
  cart: '<circle cx="9" cy="21" r="1"/><circle cx="20" cy="21" r="1"/><path d="M1 1h4l2.68 13.39a2 2 0 0 0 2 1.61h9.72a2 2 0 0 0 2-1.61L23 6H6"/>',
  refresh: '<polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/>',
  percent: '<line x1="19" y1="5" x2="5" y2="19"/><circle cx="6.5" cy="6.5" r="2.5"/><circle cx="17.5" cy="17.5" r="2.5"/>',
  calendar: '<rect x="3" y="4" width="18" height="18" rx="2" ry="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/>',
  chart: '<line x1="18" y1="20" x2="18" y2="10"/><line x1="12" y1="20" x2="12" y2="4"/><line x1="6" y1="20" x2="6" y2="14"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  usercheck: '<path d="M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="8.5" cy="7" r="4"/><polyline points="17 11 19 13 23 9"/>',
  sliders: '<line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/><line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/>',
  plus: '<line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>',
  menu: '<line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="18" x2="21" y2="18"/>',
  search: '<circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>',
  bell: '<path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/>',
  chevron: '<polyline points="6 9 12 15 18 9"/>',
  user: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>',
  key: '<path d="M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4"/>',
  logout: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>',
  x: '<line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>',
  warn: '<path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/>',
  info: '<circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/>',
  check: '<path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/>',
  moon: '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>'
};
function icon(name, size) {
  const s = size || 18;
  return `<svg viewBox="0 0 24 24" width="${s}" height="${s}" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${ICONS[name] || ''}</svg>`;
}


// [file, label, icon, adminOnly]; file = null means the module is not built yet (shown as "Soon")
const NAV = [
  { group: 'Overview', items: [['index.html', 'Dashboard', 'grid']] },
  { group: 'Client Portfolio', items: [['clients.html', 'Client Management', 'briefcase'], ['gstin.html', 'GSTIN Management', 'hash']] },
  { group: 'Masters', items: [['customers.html', 'Customers', 'users'], ['suppliers.html', 'Suppliers', 'truck'], ['products.html', 'HSN & Tax Rates', 'tag']] },
  { group: 'Transactions', items: [['invoices.html', 'Sales Invoices', 'file'], ['purchases.html', 'Purchase Invoices', 'cart']] },
  { group: 'GST Compliance', items: [['itc.html', 'ITC Reconciliation', 'refresh'], ['returns.html', 'GST Returns', 'percent'], ['filing.html', 'Filing Status', 'calendar'], ['reports.html', 'Reports', 'chart']] },
  { group: 'Administration', items: [['audit.html', 'Audit Logs', 'shield', true], ['users.html', 'User Management', 'usercheck', true], ['settings.html', 'Settings', 'sliders', true]] }
];
const EXTRA_PAGES = { 'invoice-new.html': ['Transactions', 'New Sales Invoice'], 'invoice.html': ['Transactions', 'Invoice'] };
let META = { business: null, states: [], bank: {} };
let ME = null;
function isAdmin() { return !!ME && ME.role === 'ADMIN'; }

function esc(s) {
  return String(s === null || s === undefined ? '' : s).replace(/[&<>"']/g, c =>
    ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}
function inr(v) {
  return Number(v || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}
function stateName(code) {
  const s = META.states.find(x => x.code === code);
  return s ? s.name : '';
}
function stateOptions(selected) {
  return META.states.map(s =>
    `<option value="${s.code}" ${s.code === selected ? 'selected' : ''}>${s.code} - ${esc(s.name)}</option>`).join('');
}
function badge(gstin) {
  return `<span class="badge ${gstin ? '' : 'b2c'}">${gstin ? 'B2B' : 'B2C'}</span>`;
}

const STATUS_CLASS = { MATCHED: 'ok', FILED: 'ok', PREPARED: '', IN_PROGRESS: 'warn', NOT_STARTED: 'gray', OVERDUE: 'err',
  MISMATCH_TAXABLE: 'warn', MISMATCH_TAX: 'warn', MISMATCH_INVOICE_NO: 'warn', MISMATCH_GSTIN: 'warn',
  MISSING_IN_LEDGER: 'err', NOT_IN_BOOKS: 'gray', ACTIVE: 'ok', INACTIVE: 'gray' };
function statusLabel(s) { return String(s || '').toLowerCase().replace(/_/g, ' ').replace(/^./, c => c.toUpperCase()); }
function statusBadge(s) { return `<span class="badge ${STATUS_CLASS[s] || 'gray'}">${esc(statusLabel(s))}</span>`; }
const RECON_REASON = {
  MATCHED: 'Found in the ITC ledger and the amounts agree',
  MISMATCH_TAXABLE: 'Same invoice, but the taxable value differs',
  MISMATCH_TAX: 'Same invoice, but the tax amount differs',
  MISMATCH_INVOICE_NO: 'The ledger has the same GSTIN and amounts under a different invoice number',
  MISMATCH_GSTIN: 'The ledger has the same invoice number under a different GSTIN',
  MISSING_IN_LEDGER: 'No ITC ledger entry exists for this purchase',
  NOT_IN_BOOKS: 'In the ITC ledger, but no purchase is recorded' };

let CLIENT_OPTIONS = null;
async function clientOptions() {
  if (!CLIENT_OPTIONS) CLIENT_OPTIONS = await api('/api/client-options');
  return CLIENT_OPTIONS;
}
async function clientSelectHtml(selectedId, allLabel) {
  const opts = await clientOptions();
  return (allLabel ? `<option value="">${esc(allLabel)}</option>` : '<option value="">Select client</option>') +
    opts.map(c => `<option value="${c.id}" ${String(c.id) === String(selectedId) ? 'selected' : ''}>${esc(c.name)} (${esc(c.gstin)})</option>`).join('');
}
function currentMonth(offset) {
  const d = new Date(); d.setDate(1); d.setMonth(d.getMonth() + (offset || 0));
  return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
}
function pager(d, onPage) {
  return `<div class="pager"><span>${d.total} record(s)</span><span><button class="sec sm" ${d.page <= 1 ? 'disabled' : ''} data-pg="${d.page - 1}">‹ Prev</button>
    Page ${d.page} of ${Math.max(d.pages, 1)} <button class="sec sm" ${d.page >= d.pages ? 'disabled' : ''} data-pg="${d.page + 1}">Next ›</button></span></div>`;
}
function wirePager(root, fn) {
  root.querySelectorAll('[data-pg]').forEach(b => b.onclick = () => fn(Number(b.dataset.pg)));
}

function goLogin(expired) {
  const here = (location.pathname.split('/').pop() || 'index.html') + location.search;
  location.href = 'login.html?' + (expired ? 'expired=1&' : '') + 'next=' + encodeURIComponent(here);
}

async function api(path, opts) {
  const o = Object.assign({ headers: {} }, opts || {});
  if (o.body && typeof o.body !== 'string') {
    o.body = JSON.stringify(o.body);
    o.headers['Content-Type'] = 'application/json';
  }
  const res = await fetch(path, o);
  let data = null;
  try { data = await res.json(); } catch (e) { /* no body */ }
  if (res.status === 401) { goLogin(true); await new Promise(() => {}); }
  if (!res.ok) throw new Error((data && data.error) || ('Request failed (' + res.status + ')'));
  return data;
}

// ---------- toasts and modals ----------
function toast(msg, type) {
  let box = document.getElementById('toasts');
  if (!box) { box = document.createElement('div'); box.id = 'toasts'; document.body.appendChild(box); }
  const t = document.createElement('div');
  const kind = type === 'error' ? 'error' : (type === 'info' ? 'info' : 'ok');
  t.className = 'toast ' + kind;
  t.innerHTML = icon(kind === 'error' ? 'warn' : (kind === 'info' ? 'info' : 'check'), 18) + `<span>${esc(msg)}</span>`;
  t.onclick = () => t.remove();
  box.appendChild(t);
  setTimeout(() => t.remove(), kind === 'error' ? 6500 : 4000);
}

function closeModal() { const m = document.getElementById('modalRoot'); if (m) m.remove(); }
function openModal(title, bodyHtml, footHtml) {
  closeModal();
  const back = document.createElement('div');
  back.className = 'modal-back'; back.id = 'modalRoot';
  back.innerHTML = `<div class="modal" role="dialog" aria-modal="true"><div class="modal-head"><h3>${esc(title)}</h3>
    <button class="icon-btn" aria-label="Close" onclick="closeModal()">${icon('x', 16)}</button></div>
    <div class="modal-body">${bodyHtml}</div>${footHtml ? '<div class="modal-foot">' + footHtml + '</div>' : ''}</div>`;
  back.addEventListener('mousedown', e => { if (e.target === back) closeModal(); });
  document.body.appendChild(back);
  const first = back.querySelector('input, select, button.primary');
  if (first) first.focus();
  return back;
}

function toggleTheme() {
  const next = document.documentElement.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
  document.documentElement.setAttribute('data-theme', next);
  try { localStorage.setItem('theme', next); } catch (e) {}
  window.dispatchEvent(new Event('themechange'));
}

async function logout() {
  try { await fetch('/api/auth/logout', { method: 'POST' }); } catch (e) { /* ignore */ }
  location.href = 'login.html?loggedout=1';
}

function showProfile() {
  openModal('My profile', `<div class="kv">
    <div><div class="k">Name</div><div class="vv">${esc(ME.full_name)}</div></div>
    <div><div class="k">Username</div><div class="vv">${esc(ME.username)}</div></div>
    <div><div class="k">Email</div><div class="vv">${esc(ME.email)}</div></div>
    <div><div class="k">Role</div><div class="vv"><span class="badge ${ME.role === 'ADMIN' ? '' : 'ok'}">${esc(ME.role)}</span></div></div>
    <div><div class="k">Last sign-in</div><div class="vv">${esc(ME.last_login_s || 'First sign-in')}</div></div></div>`,
    `<button class="sec" onclick="closeModal()">Close</button><button onclick="showChangePassword()">Change password</button>`);
}

function showChangePassword() {
  const m = openModal('Change password', `<div class="stack">
    <div><label>Current password</label><input id="cpOld" type="password" autocomplete="current-password"></div>
    <div><label>New password</label><input id="cpNew" type="password" autocomplete="new-password"><div class="muted">At least 8 characters with a letter and a digit.</div></div>
    <div><label>Confirm new password</label><input id="cpNew2" type="password" autocomplete="new-password"></div></div>`,
    `<button class="sec" onclick="closeModal()">Cancel</button><button class="primary" id="cpGo">Update password</button>`);
  m.querySelector('#cpGo').onclick = async () => {
    const a = m.querySelector('#cpOld').value, b = m.querySelector('#cpNew').value, c = m.querySelector('#cpNew2').value;
    if (b !== c) { toast('The new passwords do not match', 'error'); return; }
    try {
      const r = await api('/api/auth/change-password', { method: 'POST', body: { currentPassword: a, newPassword: b } });
      closeModal(); toast(r.message);
    } catch (e) { toast(e.message, 'error'); }
  };
}

// ---------- shell ----------
function initials(name) {
  return String(name || '?').split(/\s+/).filter(Boolean).slice(0, 2).map(w => w[0].toUpperCase()).join('');
}
function closePanels() {
  ['notifPanel', 'profMenu', 'sres'].forEach(id => { const el = document.getElementById(id); if (el) el.hidden = true; });
}

async function loadNotifications(openPanel) {
  try {
    const d = await api('/api/notifications');
    const badgeEl = document.getElementById('bellBadge');
    badgeEl.textContent = d.unread; badgeEl.hidden = !d.unread;
    document.getElementById('notifPanel').innerHTML =
      `<div class="panel-head"><span>Notifications</span><span class="muted">${d.unread ? d.unread + ' need attention' : 'All clear'}</span></div>` +
      (d.items.length ? d.items.map(i => `<div class="n-item ${i.level}"><div class="n-ico">${icon(i.level === 'warn' ? 'warn' : (i.type === 'deadline' ? 'calendar' : 'file'), 16)}</div>
        <div><b>${esc(i.title)}</b><small>${esc(i.detail)}</small></div></div>`).join('')
        : '<div class="sr-empty">No notifications right now.</div>');
    if (openPanel) document.getElementById('notifPanel').hidden = false;
  } catch (e) { /* the bell stays empty */ }
}

function wireSearch() {
  const input = document.getElementById('gsearch'), box = document.getElementById('sres');
  let timer = null, seq = 0;
  const render = d => {
    const group = (label, rows, href) => rows.length ? `<div class="sr-group">${label}</div>` +
      rows.map(r => `<a class="sr-item" href="${href(r)}">${esc(r.title)}<small>${esc(r.subtitle || '')}</small></a>`).join('') : '';
    const html = group('Clients', d.clients, r => 'clients.html?q=' + encodeURIComponent(r.title)) +
      group('Customers', d.customers, r => 'customers.html') +
      group('Invoices', d.invoices, r => 'invoice.html?id=' + r.id);
    box.innerHTML = html || '<div class="sr-empty">No matches found.</div>';
    box.hidden = false;
  };
  input.addEventListener('input', () => {
    clearTimeout(timer);
    const q = input.value.trim();
    if (q.length < 2) { box.hidden = true; return; }
    timer = setTimeout(async () => {
      const mine = ++seq;
      try { const d = await api('/api/search?q=' + encodeURIComponent(q)); if (mine === seq) render(d); } catch (e) { /* ignore */ }
    }, 250);
  });
  input.addEventListener('keydown', e => {
    if (e.key === 'Enter') { const a = box.querySelector('.sr-item'); if (a) location.href = a.getAttribute('href'); }
    if (e.key === 'Escape') { box.hidden = true; input.blur(); }
  });
  document.addEventListener('keydown', e => {
    if (e.key === '/' && !/INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName)) { e.preventDefault(); input.focus(); }
    if (e.key === 'Escape') { closeModal(); closePanels(); }
  });
}

async function initPage() {
  const file = location.pathname.split('/').pop() || 'index.html';
  const navFile = (file === 'invoice.html' || file === 'invoice-new.html') ? 'invoices.html' : file;
  const view = document.getElementById('view');
  if (view) view.innerHTML = '<div class="skel" style="height:34px;width:260px;margin-bottom:16px"></div><div class="grid"><div class="skel" style="height:92px"></div><div class="skel" style="height:92px"></div><div class="skel" style="height:92px"></div><div class="skel" style="height:92px"></div></div><div class="skel" style="height:260px"></div>';

  ME = await api('/api/auth/me');                       // 401 sends the browser to the login page
  try { META = await api('/api/meta'); } catch (e) { toast(e.message, 'error'); }
  document.title = META.firmName || 'GST Compliance Suite';

  let section = 'Home', label = '';
  NAV.forEach(g => g.items.forEach(i => { if (i[0] === file) { section = g.group; label = i[1]; } }));
  if (EXTRA_PAGES[file]) { section = EXTRA_PAGES[file][0]; label = EXTRA_PAGES[file][1]; }

  if (!isAdmin() && NAV.some(g => g.items.some(i => i[0] === file && i[3]))) {
    location.href = 'index.html?denied=1'; await new Promise(() => {});
  }

  document.getElementById('sidebar').innerHTML =
    `<div class="brand"><div class="logo">G</div><div><b>${esc(META.firmName || 'GST Compliance Suite')}</b><small>CA Firm Console</small></div></div>` +
    NAV.map(g => {
      const items = g.items.filter(i => isAdmin() || !i[3]);
      if (!items.length) return '';
      return `<div class="nav-group">${g.group}</div>` + items.map(i => i[0]
        ? `<a class="nav ${i[0] === navFile ? 'active' : ''}" href="${i[0]}" title="${esc(i[1])}">${icon(i[2])}<span>${i[1]}</span></a>`
        : `<span class="nav soon" title="${esc(i[1])} (not built yet)">${icon(i[2])}<span>${i[1]}</span><span class="tag-soon">Soon</span></span>`).join('');
    }).join('') + `<div class="foot">Oracle · PL/SQL · Spring Boot</div>`;

  if (!document.getElementById('sbOverlay')) {
    const ov = document.createElement('div'); ov.className = 'sb-overlay'; ov.id = 'sbOverlay';
    ov.onclick = () => document.body.classList.remove('sb-open'); document.body.appendChild(ov);
  }
  try { if (localStorage.getItem('sb') === '1') document.body.classList.add('sb-collapsed'); } catch (e) {}

  const today = new Date().toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
  const bar = `<header class="topbar noprint">
    <button class="icon-btn" id="sbToggle" aria-label="Toggle sidebar" title="Toggle sidebar">${icon('menu', 18)}</button>
    <div class="crumbs">Home › ${esc(section)}${label ? ' › <b>' + esc(label) + '</b>' : ''}</div>
    <div class="top-spacer"></div>
    <div class="search">${icon('search', 16)}<input id="gsearch" placeholder="Search...  ( / )" autocomplete="off"><div class="search-results" id="sres" hidden></div></div>
    <span class="chip">${today}</span>
    <a class="btn sm" href="invoice-new.html">${icon('plus', 14)} New Invoice</a>
    <div class="menu-wrap"><button class="icon-btn" id="bellBtn" aria-label="Notifications" title="Notifications">${icon('bell', 17)}<span class="dot-badge" id="bellBadge" hidden>0</span></button>
      <div class="panel notif" id="notifPanel" hidden></div></div>
    <button class="icon-btn" id="themeBtn" title="Light / Dark" onclick="toggleTheme()">${icon('moon', 16)}</button>
    <div class="menu-wrap"><button class="profile-btn" id="profBtn" aria-haspopup="true"><span class="avatar">${esc(initials(ME.full_name))}</span>
      <span class="pname">${esc(ME.full_name)}<small>${esc(ME.role === 'ADMIN' ? 'Administrator' : 'Accountant')}</small></span>${icon('chevron', 14)}</button>
      <div class="panel menu" id="profMenu" hidden>
        <div class="menu-head"><b>${esc(ME.full_name)}</b><span>${esc(ME.email)}</span></div>
        <button class="mi" id="miProfile">${icon('user', 16)} My profile</button>
        <button class="mi" id="miPwd">${icon('key', 16)} Change password</button>
        <button class="mi danger" id="miOut">${icon('logout', 16)} Sign out</button></div></div>
  </header>`;
  const content = document.querySelector('.content');
  if (content && !content.querySelector('.topbar')) content.insertAdjacentHTML('afterbegin', bar);

  document.getElementById('sbToggle').onclick = () => {
    if (window.matchMedia('(max-width:900px)').matches) { document.body.classList.toggle('sb-open'); return; }
    const c = document.body.classList.toggle('sb-collapsed');
    try { localStorage.setItem('sb', c ? '1' : '0'); } catch (e) {}
  };
  const toggle = (id, other) => e => {
    e.stopPropagation();
    const el = document.getElementById(id); const was = el.hidden;
    closePanels(); el.hidden = !was;
    if (id === 'notifPanel' && was) loadNotifications(true);
  };
  document.getElementById('bellBtn').onclick = toggle('notifPanel');
  document.getElementById('profBtn').onclick = toggle('profMenu');
  document.getElementById('miProfile').onclick = () => { closePanels(); showProfile(); };
  document.getElementById('miPwd').onclick = () => { closePanels(); showChangePassword(); };
  document.getElementById('miOut').onclick = logout;
  document.addEventListener('click', e => { if (!e.target.closest('.menu-wrap') && !e.target.closest('.search')) closePanels(); });
  wireSearch();
  loadNotifications(false);

  if (new URLSearchParams(location.search).get('denied')) toast('You do not have permission to open that page.', 'error');
}
