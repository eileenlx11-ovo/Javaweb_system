(() => {
  'use strict';

  const API_BASE = (window.APP_CONFIG && window.APP_CONFIG.apiBase) || './api';
  let passwordMin = 6;
  const {weekdays:DAYS, slot:fmtSlot, sameSubject, overlaps:periodOverlap} = window.Timetable;
  const ROLE_LABEL = { ADMIN: '教务管理员', TEACHER: '授课教师', STUDENT: '本科生' };
  const NOTIF_TYPE_LABEL = {
    SEAT_OPEN: '余量提醒',
    WAITLIST_PROMOTED: '候补递补成功',
    COURSE_NOTICE: '课程公告',
    REQUEST_RESULT: '审批结果'
  };

  const state = {
    session: null,
    csrf: '',
    etag: '',
    tab: '',
    portalData: null,
    countdownTimer: null,
    portalTimer: null,
    notifTimer: null,
    notifications: { items: [], unreadCount: 0 },

    // 学生端状态
    stuFilter: defaultFilter(),
    stuViewMode: 'accordion', // 'accordion' | 'cards'
    expandedGroups: new Set(),
    stuCatalog: null,
    stuEnrollments: null,
    stuPlan: null,
    showDraftOverlay: true,

    // 教师端状态
    teacherData: null,

    // 管理员状态
    adminStats: null,
    adminCourses: null,
    adminCourseQ: '',
    adminUsers: null,
    adminUserFilter: { role: '', status: '', q: '' },
    adminRequests: null,
    adminReqStatus: '',
    adminBatches: null,
    adminTerm: null,
    adminLogs: null,
    adminLogFilter: { operator: '', action: '', result: '' }
  };

  const $ = (sel, root = document) => root.querySelector(sel);
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));

  function textNode(tag, className, text) {
    const element = document.createElement(tag);
    element.className = className;
    element.textContent = text;
    return element;
  }

  function toast(msg, type = 'info') {
    const box = $('#toast-container');
    const el = document.createElement('div');
    el.className = `toast ${type}`;
    el.textContent = msg;
    box.replaceChildren(el);
    setTimeout(() => {
      el.style.opacity = '0';
      el.style.transform = 'translateY(-6px)';
      el.style.transition = 'all 0.2s ease';
      setTimeout(() => el.remove(), 220);
    }, 3400);
  }

  async function withSubmitOverlay(text, fn) {
    $('#submit-overlay-text').textContent = text || '正在提交中，请耐心等待……';
    $('#submit-overlay').classList.remove('hidden');
    try {
      return await fn();
    } finally {
      $('#submit-overlay').classList.add('hidden');
    }
  }

  const campusFormat = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hourCycle:'h23'
  });
  const fmtTime = ms => ms ? campusFormat.format(new Date(Number(ms))) : '—';
  // 一次选课可能在同一秒内触发多个请求。日志保留毫秒，方便与本地文件对照。
  const logClock = new Intl.DateTimeFormat('en-GB', {
    timeZone:'Asia/Shanghai', hourCycle:'h23', hour:'2-digit', minute:'2-digit', second:'2-digit',
    fractionalSecondDigits:3
  });
  const fmtLogTime = ms => ms ? fmtTime(ms).slice(0,10) + ' ' + logClock.format(Number(ms)) : '—';
  const toDatetimeLocal = ms => ms ? fmtTime(ms).replace(' ', 'T') : '';
  const campusMillis = value => Date.parse(value + ':00+08:00');
  const campusNow = () => Date.now() + (state.clockOffset || 0);
  function entryYear(term = state.portalData?.term) {
    const year = term?.name?.match(/(?:19|20)\d{2}/);
    if (year) return Number(year[0]);
    const [y,m] = fmtTime(term?.selectionStart || campusNow()).split('-').map(Number);
    return m < 9 ? y - 1 : y;
  }

  function askAction(message, label = '确认', noteMode = '') {
    const dialog = $('#action-dialog'), note = $('#action-note');
    $('#action-title').textContent = label;
    $('#action-message').textContent = message;
    $('#review-submit').textContent = label;
    $('#action-note-label').hidden = !noteMode;
    note.required = noteMode === 'required';
    note.placeholder = note.required ? '请填写驳回原因' : '选填';
    note.value = '';
    dialog.returnValue = '';
    return new Promise(resolve => {
      dialog.onclose = () => resolve(dialog.returnValue === 'ok' ? note.value.trim() : null);
      $('#action-cancel').onclick = () => dialog.close();
      $('#action-form').onsubmit = event => {
        event.preventDefault();
        if (note.required && !note.value.trim()) { note.setCustomValidity('请填写驳回原因'); note.reportValidity(); return; }
        dialog.close('ok');
      };
      note.oninput = () => note.setCustomValidity('');
      note.setCustomValidity('');
      dialog.showModal();
      $('#action-cancel').focus();
    });
  }

  function fmtCountdown(msLeft) {
    if (msLeft <= 0) return '即将开放';
    const sec = Math.ceil(msLeft / 1000);
    const d = Math.floor(sec / 86400);
    const h = Math.floor((sec % 86400) / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    const pad = (n) => String(n).padStart(2, '0');
    return d > 0 ? `${d}天 ${pad(h)}:${pad(m)}:${pad(s)}` : `${pad(h)}:${pad(m)}:${pad(s)}`;
  }

  async function api(path, options = {}) {
    const requestedSession = state.session, view = pageRevision;
    const method = (options.method || 'GET').toUpperCase();
    const headers = Object.assign({ Accept: 'application/json' }, options.headers || {});
    if (options.body !== undefined) headers['Content-Type'] = 'application/json; charset=UTF-8';
    if (!['GET', 'HEAD', 'OPTIONS'].includes(method) && state.csrf) headers['X-CSRF-Token'] = state.csrf;
    if (options.ifMatch) headers['If-Match'] = options.ifMatch;

    const res = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      credentials: 'include',
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined
    });
    const minimum = Number(res.headers.get('X-Password-Min-Length'));
    if (minimum > 0) {
      passwordMin = minimum;
      const demo = $('.demo-accounts');
      if (demo && minimum > 6) demo.remove();
      else if (demo) demo.hidden = false;
    }
    const text = res.status === 204 ? '' : await res.text();
    if (requestedSession && (state.session !== requestedSession || (method === 'GET' && view !== pageRevision))) {
      throw new DOMException('页面已切换','AbortError');
    }
    const etag = res.headers.get('ETag');
    if (etag) state.etag = etag;
    if (res.status === 204) return null;
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { data = null; }
    if (!res.ok) {
      const msg = data?.error?.message || data?.message || `请求失败（HTTP ${res.status}）`;
      const err = new Error(msg);
      err.status = res.status;
      err.code = data?.error?.code;
      throw err;
    }
    return data;
  }

  // ===== 弹窗 =====
  let focusBeforeModal = null;
  function openModal(title, bodyHtml, { footerHtml = '', wide = false, onOpen = null } = {}) {
    if ($('#modal-backdrop').classList.contains('hidden')) focusBeforeModal = document.activeElement;
    $('#modal-title').textContent = title;
    const previousBody = $('#modal-body');
    const modalBody = previousBody.cloneNode(false);
    previousBody.replaceWith(modalBody);
    if (typeof bodyHtml === 'string') modalBody.innerHTML = bodyHtml;
    else modalBody.replaceChildren(bodyHtml);
    const previousFooter = $('#modal-footer');
    const footer = previousFooter.cloneNode(false);
    previousFooter.replaceWith(footer);
    if (footerHtml) {
      footer.innerHTML = footerHtml;
      footer.classList.remove('hidden');
    } else {
      footer.replaceChildren();
      footer.classList.add('hidden');
    }
    $('#modal-box').classList.toggle('wide', wide);
    $('#modal-backdrop').classList.remove('hidden');
    $('#app-view').inert = true;
    $('#drawer-handle').inert = true;
    if (onOpen) onOpen($('#modal-body'), footer);
    $('#modal-close').focus({preventScroll:true});
  }

  function closeModal() {
    $('#modal-backdrop').classList.add('hidden');
    $('#modal-body').replaceChildren();
    $('#modal-footer').replaceChildren();
    $('#app-view').inert = false;
    $('#drawer-handle').inert = false;
    if (focusBeforeModal?.isConnected) focusBeforeModal.focus({preventScroll:true});
    focusBeforeModal = null;
  }

  // ===== 右侧悬浮选课抽屉 =====
  function openDrawer() {
    renderSelectedDrawer();
    $('#app-view').inert = true;
    $('#drawer-backdrop').classList.remove('hidden');
    $('#selected-drawer').classList.add('open');
    $('#selected-drawer').inert = false;
    $('#drawer-handle').setAttribute('aria-expanded','true');
    $('#drawer-close').focus({preventScroll:true});
  }

  function closeDrawer() {
    $('#app-view').inert = false;
    $('#drawer-backdrop').classList.add('hidden');
    if ($('#selected-drawer').classList.contains('open')) $('#drawer-handle').focus({preventScroll:true});
    $('#selected-drawer').classList.remove('open');
    $('#selected-drawer').inert = true;
    $('#drawer-handle').setAttribute('aria-expanded','false');
  }

  function selectionWindowAttributes(summary) {
    return summary.selectionOpen ? '' : 'disabled title="' + esc(summary.closedReason || '本批次未开放') + '"';
  }

  function renderSelectedDrawer() {
    if (!state.stuEnrollments) return;
    const { items = [], draftCourses = [], summary, term } = state.stuEnrollments;
    $('#drawer-count-badge').textContent = draftCourses.length ? `预选 ${draftCourses.length}` : '';
    $('#drawer-sub').textContent = `已选 ${items.length} 门 · ${summary.credits} / ${term.creditLimit} 学分`;

    const enrolledHtml = items.length ? items.map((e) => `
      <div class="notif-item" style="display:flex;justify-content:space-between;align-items:center;gap:10px;">
        <div>
          <strong>${esc(e.course.name)}</strong>
          <div class="muted" style="font-size:12px;">${esc(e.course.id)} · ${esc(e.course.teacher)} · ${e.course.credits} 学分</div>
          <div class="muted" style="font-size:12px;">${fmtSlot(e.course)} · ${esc(e.course.location)}</div>
        </div>
        <button type="button" class="btn btn-xs btn-danger-soft" ${selectionWindowAttributes(summary)} data-drawer-drop="${esc(e.id)}" data-name="${esc(e.course.name)}">退选</button>
      </div>`).join('') : '<div class="muted" style="font-size:13px;padding:8px 0;">暂未选修课程</div>';

    const draftHtml = draftCourses.length ? `
      <h4 style="margin:18px 0 8px;font-size:13.5px;color:var(--warning);">预选方案（${draftCourses.length} 门）</h4>
      ${draftCourses.map((c) => `
        <div class="notif-item" style="background:var(--row-planned);border-color:var(--row-planned-border);">
          <strong>${esc(c.name)}</strong>
          <div class="muted" style="font-size:12px;">${esc(c.id)} · ${esc(c.teacher)} · ${fmtSlot(c)}</div>${conflictHint(c)}
        </div>`).join('')}
    ` : '';

    $('#drawer-body').innerHTML = `
      <h4 style="margin:0 0 8px;font-size:13.5px;color:var(--success);">本学期已选课程（${items.length} 门）</h4>
      ${enrolledHtml}
      ${draftHtml}
    `;
  }

  // ===== 学生端常驻学分进度条 =====
  function renderStudentCreditStrip() {
    const bar = $('#student-credit-bar');
    if (!state.session || state.session.user.role !== 'STUDENT' || !state.stuEnrollments) {
      bar.classList.add('hidden');
      return;
    }
    const { summary, term } = state.stuEnrollments;
    const plan = state.stuPlan;
    const completedText = plan?.modules.length ? `方案内已获 <strong>${plan.completedCredits}</strong> 学分 · 必修缺口 <strong>${plan.requiredGapCredits}</strong> 学分` : '';
    bar.classList.remove('hidden');
    bar.innerHTML = `
      <div class="credit-strip-inner">
        <div class="credit-metrics">
          <span>本学期已选：<strong>${summary.credits}</strong> / ${term.creditLimit} 学分（共 ${summary.count} 门）</span>
          ${completedText ? `<span>${completedText}</span>` : ''}
          ${state.tab === 'stu-plan' ? '' : '<button type="button" class="link-btn" id="strip-goto-plan">查看我的培养方案</button>'}
        </div>
        ${state.tab === 'stu-catalog' ? '<div class="credit-hint">同一门课限选一个教学班</div>' : ''}
      </div>`;
    $('#strip-goto-plan')?.addEventListener('click', () => navigate('stu-plan'));
  }

  // 学生停留在已打开的页面时，跨过开选或截止时间就重新向服务端核对资格。
  function trackSelectionWindow(summary) {
    clearInterval(state.countdownTimer);
    const boundary = summary.selectionOpen ? summary.batchEnd + 1 : summary.batchStart;
    if (!boundary || boundary < campusNow() - 1000) return;
    state.countdownTimer = setInterval(() => {
      const remaining = boundary - campusNow();
      if (remaining > 0) {
        const counter = $('#batch-countdown');
        if (counter) counter.textContent = fmtCountdown(remaining);
        return;
      }
      clearInterval(state.countdownTimer);
      if (state.stuFilter.replacement) state.stuFilter = defaultFilter();
      loadCurrentTab();
    }, 1000);
  }

  function initTheme() {
    const saved = localStorage.getItem('campus_theme') || 'light';
    document.documentElement.setAttribute('data-theme', saved);
    $('#theme-icon').textContent = saved === 'dark' ? '☀️' : '🌙';
  }

  function toggleTheme() {
    const cur = document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
    const next = cur === 'dark' ? 'light' : 'dark';
    document.documentElement.setAttribute('data-theme', next);
    localStorage.setItem('campus_theme', next);
    $('#theme-icon').textContent = next === 'dark' ? '☀️' : '🌙';
  }

  async function loadPublicPortal() {
    clearInterval(state.portalTimer);
    try {
      const data = await api('/public/portal');
      state.portalData = data;
      state.clockOffset = data.serverTime - Date.now();
      $('#portal-term-name').textContent = data.term?.name || '当前学期';
      $('#portal-course-count').textContent = `${data.courseCount} 门课程 · ${data.classCount} 个教学班`;
      renderPortalBatches(data);
      if (!state.session) state.portalTimer = setInterval(updateBatchStatus, 1000);
    } catch {
      $('#portal-term-name').textContent = '暂时无法读取学期';
      $('#portal-course-count').textContent = '';
      $('#portal-batch-list').innerHTML = '<div class="portal-batch-empty">未连接到教务服务。<button type="button" class="link-btn" id="retry-portal">重新加载</button></div>';
      $('#retry-portal').onclick = loadPublicPortal;
    }
  }

  function renderPortalBatches(data) {
    const list = $('#portal-batch-list');
    if (!data.batches?.length) {
      list.innerHTML = '<div class="portal-batch-empty">' + (data.hasBatchSchedule ? '本学期暂无适用的年级批次。' : '全校统一选课时段 · ' + fmtTime(data.term.selectionStart) + ' 至 ' + fmtTime(data.term.selectionEnd)) + '</div>';
      return;
    }
    const when = ms => {
      const date = fmtTime(ms);
      const compact = date.slice(5).replace('-', '月').replace(' ', '日 ');
      return `<time datetime="${toDatetimeLocal(ms)}+08:00" title="${date}">${compact}</time>`;
    };
    list.innerHTML = data.batches.map(b => {
      const grade = b.targetGrade ? `${b.targetGrade}级` : '全校';
      const label = [b.targetMajor, b.name].filter(Boolean).join(' · ');
      return `<div class="portal-batch-item">
        <div class="portal-batch-name"><strong>${esc(grade)}</strong><span>${esc(label)}</span></div>
        <div class="portal-batch-time">${when(b.startTime)}${when(b.endTime)}</div>
        <span class="portal-batch-status"></span>
      </div>`;
    }).join('');
    updateBatchStatus();
  }

  function updateBatchStatus() {
    const now = campusNow();
    document.querySelectorAll('.portal-batch-item').forEach((row,index) => {
      const batch = state.portalData.batches[index];
      const status = now < batch.startTime ? 'upcoming' : now <= batch.endTime ? 'open' : 'ended';
      const counter = row.querySelector('.portal-batch-status');
      const label = status === 'upcoming' ? `距开放 ${fmtCountdown(batch.startTime - now)}`
        : status === 'open' ? `距截止 ${fmtCountdown(batch.endTime - now + 1)}` : '已结束';
      row.className = 'portal-batch-item ' + status;
      counter.className = 'portal-batch-status ' + status;
      counter.textContent = status === 'open' ? '选课中 ' + label : label;
    });
  }

  // ===== 会话与启动 =====
  async function bootstrap() {
    initTheme();
    bindStaticEvents();
    $('#login-submit').disabled = true;
    await loadPublicPortal();
    try {
      const sess = await api('/session');
      enterApp(sess);
    } catch {
      try {
        const restored = await api('/session', { method: 'POST', body: { source: 'cookie' } });
        enterApp(restored);
      } catch {
        showLogin(false);
      }
    } finally { $('#login-submit').disabled = false; }
  }

  function showLogin(reload = true) {
    state.session = null;
    pageRevision++;
    visits = [];
    history.replaceState(null,'');
    $('#main-content').replaceChildren();
    $('#drawer-body').replaceChildren();
    state.csrf = '';
    clearInterval(state.countdownTimer);
    state.teacherData = null;
    state.stuPlan = null;
    state.stuEnrollments = null;
    closeModal();
    closeDrawer();
    $('#drawer-handle').classList.add('hidden');
    $('#student-credit-bar').classList.add('hidden');
    if (state.notifTimer) { clearInterval(state.notifTimer); state.notifTimer = null; }
    $('#app-view').classList.add('hidden');
    $('#login-view').classList.remove('hidden');
    if (!reload) return;
    $('#login-form').reset();
    setPasswordVisible(false);
    $('#login-error').classList.add('hidden');
    $('.demo-accounts')?.removeAttribute('open');
    loadPublicPortal();
  }

  function enterApp(sess) {
    clearInterval(state.portalTimer);
    $('#login-password').value = '';
    $('.demo-accounts')?.removeAttribute('open');
    setPasswordVisible(false);
    Object.assign(state, {stuPlan:null,stuEnrollments:null,stuCatalog:null,adminStats:null,etag:'',
      notifications:{items:[],unreadCount:0},expandedGroups:new Set(),showDraftOverlay:true,
      stuFilter:defaultFilter()});
    state.session = sess;
    state.csrf = sess.csrfToken || '';
    if (state.countdownTimer) { clearInterval(state.countdownTimer); state.countdownTimer = null; }

    $('#login-view').classList.add('hidden');
    $('#app-view').classList.remove('hidden');

    const u = sess.user;
    $('#user-role-badge').textContent = ROLE_LABEL[u.role] || u.role;
    $('#user-name').textContent = u.name;
    const subParts = [];
    if (u.role === 'STUDENT' && u.grade) subParts.push(`${u.grade}级`);
    if (u.major) subParts.push(u.major);
    else if (u.department) subParts.push(u.department);
    subParts.push(u.id);
    $('#user-sub').textContent = subParts.join(' · ');

    if (state.portalData && state.portalData.term) $('#topbar-term').textContent = state.portalData.term.name;

    state.tab = getTabsForRole(u.role)[0].id;
    Object.assign(state, {adminCourseQ:'', adminUserFilter:{role:'',status:'',q:''}, adminReqStatus:'',
      adminLogFilter:{operator:'',action:'',result:''}, stuViewMode:'accordion'});
    resetVisits();
    renderTabs();
    window.scrollTo(0,0);
    refreshNotifications();
    if (state.notifTimer) clearInterval(state.notifTimer);
    state.notifTimer = setInterval(refreshNotifications, 25000);
    loadCurrentTab();
  }

  function getTabsForRole(role) {
    if (role === 'STUDENT') {
      return [
        { id: 'stu-catalog', label: '选课大厅' },
        { id: 'stu-schedule', label: '已选课程与课表' },
        { id: 'stu-plan', label: '我的培养方案' },
        { id: 'stu-wishlist', label: '收藏与候补' }
      ];
    }
    if (role === 'TEACHER') {
      return [
        { id: 'tea-courses', label: '我的授课' },
        { id: 'tea-timetable', label: '授课课表' },
        { id: 'tea-requests', label: '申请记录' }
      ];
    }
    return [
      { id: 'adm-overview', label: '教务概览' },
      { id: 'adm-courses', label: '课程管理' },
      { id: 'adm-users', label: '用户管理' },
      { id: 'adm-requests', label: '扩容审批' },
      { id: 'adm-batches', label: '批次与时间' },
      { id: 'adm-logs', label: '操作日志' }
    ];
  }

  // 浏览器历史只记本次登录内的索引。返回时恢复筛选、展开位置，课表和余量重新查询。
  let visits = [], pageIndex = 0, visitId = 0, pageRevision = 0;
  function defaultFilter() {
    return {q:'',state:'all',scope:'all',category:'',replacement:'',hideCompleted:false};
  }

  function capturePage() {
    const modules = [...document.querySelectorAll('.plan-module')];
    return {
      tab:state.tab, y:scrollY, modules:modules.map(m => m.open),
      scrolls:[...document.querySelectorAll('#main-content .timetable-wrap,#main-content .table-wrap')].map(t=>t.scrollLeft),
      filter:{...state.stuFilter}, groups:[...state.expandedGroups], view:state.stuViewMode, drafts:state.showDraftOverlay,
      adminCourseQ:state.adminCourseQ, adminUserFilter:{...state.adminUserFilter}, adminReqStatus:state.adminReqStatus,
      adminLogFilter:{...state.adminLogFilter}
    };
  }

  function resetVisits() {
    visitId = performance.timeOrigin + performance.now();
    pageIndex = 0;
    visits = [capturePage()];
    history.scrollRestoration = 'manual';
    history.replaceState({visitId,pageIndex},'');
  }

  function navigate(tab, filter) {
    if (!state.session || (tab === state.tab && !filter)) return;
    $('#toast-container').replaceChildren();
    visits[pageIndex] = capturePage();
    visits.length = ++pageIndex;
    history.pushState({visitId,pageIndex},'');
    state.tab = tab;
    if (filter) {
      if (visits[pageIndex-1]?.tab !== tab && filter.q) state.stuViewMode = 'accordion';
      state.stuFilter = {...filter};
      state.expandedGroups.clear();
    }
    visits.push(capturePage());
    renderTabs();
    window.scrollTo(0,0);
    return loadCurrentTab();
  }

  async function restoreVisit(event) {
    if (!state.session) return;
    const step = event.state;
    if (step?.visitId !== visitId || !visits[step.pageIndex]) {
      resetVisits();
      renderTabs();
      return;
    }
    if ($('#action-dialog').open) $('#action-dialog').close();
    closeModal();
    closeDrawer();
    visits[pageIndex] = capturePage();
    pageIndex = step.pageIndex;
    const previous = visits[pageIndex];
    Object.assign(state, {tab:previous.tab, stuFilter:{...previous.filter}, expandedGroups:new Set(previous.groups),
      stuViewMode:previous.view, showDraftOverlay:previous.drafts, adminCourseQ:previous.adminCourseQ,
      adminUserFilter:{...previous.adminUserFilter}, adminReqStatus:previous.adminReqStatus, adminLogFilter:{...previous.adminLogFilter}});
    renderTabs();
    await loadCurrentTab();
    if (!state.session || pageIndex !== step.pageIndex || visitId !== step.visitId) return;
    document.querySelectorAll('.plan-module').forEach((m,i) => m.open = !!previous.modules[i]);
    document.querySelectorAll('#main-content .timetable-wrap,#main-content .table-wrap').forEach((el,i) => {
      el.scrollLeft = previous.scrolls[i] || 0;
    });
    window.scrollTo(0,previous.y);
  }

  function exitReplacement() {
    state.stuFilter = defaultFilter();
    if (visits[pageIndex-1]?.tab === 'stu-schedule') history.back();
    else navigate('stu-schedule');
  }

  function renderTabs() {
    if (!state.session) return;
    const tabs = getTabsForRole(state.session.user.role);
    $('#drawer-handle').classList.toggle('hidden',state.session.user.role !== 'STUDENT' || state.tab === 'stu-schedule' || !state.stuEnrollments);
    const prev = tabs.find(t=> t.id === visits[pageIndex-1]?.tab);
    $('#return-row').classList.toggle('hidden', !prev);
    $('#back-label').textContent = prev && prev.id !== state.tab ? '返回' + prev.label : '返回上一页';
    $('#nav-tabs').innerHTML = tabs.map((t) => {
      let badge = '';
      if (t.id === 'adm-requests' && state.adminStats && state.adminStats.overview.pendingRequests > 0) {
        badge = `<span class="tab-count">${state.adminStats.overview.pendingRequests}</span>`;
      }
      if (t.id === 'stu-schedule' && state.stuEnrollments) {
        badge = `<span class="tab-count">${state.stuEnrollments.summary.count}</span>`;
      }
      return `<button type="button" class="nav-tab ${state.tab === t.id ? 'active' : ''}" data-tab="${t.id}" ${state.tab === t.id ? 'aria-current="page"' : ''}>${esc(t.label)}${badge}</button>`;
    }).join('');
  }

  async function refreshNotifications() {
    if (!state.session) return;
    try {
      const data = await api('/notifications');
      state.notifications = data;
      const badge = $('#notif-badge');
      if (data.unreadCount > 0) {
        badge.textContent = data.unreadCount > 99 ? '99+' : String(data.unreadCount);
        badge.classList.remove('hidden');
      } else {
        badge.classList.add('hidden');
      }
    } catch { /* ignore */ }
  }

  function openNotificationsModal() {
    const items = state.notifications.items || [];
    const title = n => n.type==='COURSE_NOTICE' ? n.title.replace(/^课程公告[：:]\s*/,'') : n.title;
    const content = document.createDocumentFragment();
    if (!items.length) content.append(textNode('div', 'empty-state', '暂无站内消息通知。'));
    for (const n of items) {
      const item = document.createElement('div');
      item.className = n.isRead ? 'notif-item' : 'notif-item unread';
      const head = document.createElement('div');
      head.className = 'notif-item-head';
      const label = document.createElement('div');
      const color = n.type === 'SEAT_OPEN' ? 'accent' : n.type === 'WAITLIST_PROMOTED' ? 'success' : 'primary';
      label.append(textNode('span', 'tag tag-' + color, NOTIF_TYPE_LABEL[n.type] || '通知'),
                   textNode('strong', 'notif-title', title(n)));
      head.append(label, textNode('span', 'muted notif-time', fmtTime(n.createdAt)));
      item.append(head, textNode('p', 'notif-item-body', n.content));
      if (!n.isRead) {
        const actions = document.createElement('div');
        actions.className = 'notif-actions';
        const mark = textNode('button', 'btn btn-xs btn-outline', '标为已读');
        mark.type = 'button';
        mark.dataset.markRead = n.id;
        actions.append(mark);
        item.append(actions);
      }
      content.append(item);
    }

    openModal('消息通知中心', content, {
      footerHtml: items.some((n) => !n.isRead)
        ? '<button type="button" class="btn btn-primary btn-sm" id="btn-read-all">全部标为已读</button>'
        : '',
      onOpen: (body, footer) => {
        body.addEventListener('click', async (e) => {
          const btn = e.target.closest('[data-mark-read]');
          if (!btn) return;
          await api(`/notifications/${encodeURIComponent(btn.dataset.markRead)}`, { method: 'PATCH', body: {isRead:true} });
          await refreshNotifications();
          openNotificationsModal();
        });
        const allBtn = $('#btn-read-all', footer);
        if (allBtn) {
          allBtn.addEventListener('click', async () => {
            await api('/notifications', { method: 'PATCH', body: {isRead:true} });
            await refreshNotifications();
            openNotificationsModal();
            toast('已全部标为已读', 'success');
          });
        }
      }
    });
  }

  function openPasswordModal() {
    openModal('修改登录密码', `
      <form id="pwd-form" class="form-stack">
        <div class="field"><label>当前密码</label><input type="password" name="oldPassword" required></div>
        <div class="field"><label>新密码（${passwordMin}-64 位）</label><input type="password" name="newPassword" required minlength="${passwordMin}" maxlength="64"></div>
        <div class="field"><label>确认新密码</label><input type="password" name="confirmPassword" required minlength="${passwordMin}" maxlength="64"></div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="pwd-save">保存新密码</button>',
      onOpen: (body, footer) => {
        $('#pwd-save', footer).addEventListener('click', async () => {
          const form = $('#pwd-form', body);
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          if (fd.get('newPassword') !== fd.get('confirmPassword')) { toast('两次输入的新密码不一致', 'error'); return; }
          try {
            const res = await api('/account/password', { method: 'PUT', body: { oldPassword: fd.get('oldPassword'), newPassword: fd.get('newPassword') } });
            closeModal();
            toast(res.message || '密码修改成功', 'success');
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  function setPasswordVisible(show) {
    $('#login-password').type = show ? 'text' : 'password';
    $('#login-reveal').setAttribute('aria-pressed', String(show));
    $('#login-reveal').setAttribute('aria-label', show ? '隐藏密码' : '显示密码');
  }

  function bindStaticEvents() {
    $('#login-reveal').onclick = () => setPasswordVisible($('#login-password').type === 'password');
    $('#login-form').oninput = () => $('#login-error').classList.add('hidden');
    document.addEventListener('click', e => {
      if (!e.target.closest('.demo-accounts')) $('.demo-accounts')?.removeAttribute('open');
    });
    $('#login-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = $('#login-submit');
      btn.disabled = true;
      $('#login-error').classList.add('hidden');
      try {
        const sess = await api('/session', {
          method: 'POST',
          body: { username: $('#login-username').value.trim(), password: $('#login-password').value, remember: $('#login-remember').checked }
        });
        enterApp(sess);
      } catch (err) {
        $('#login-error').textContent = err.status ? err.message : '暂时无法连接教务服务，请稍后重试。';
        $('#login-error').classList.remove('hidden');
      }
      finally { btn.disabled = false; }
    });

    document.querySelectorAll('.demo-chip').forEach((chip) => {
      chip.addEventListener('click', () => {
        $('#login-username').value = chip.dataset.user;
        $('#login-password').value = chip.dataset.pass;
        setPasswordVisible(false);
        $('.demo-accounts')?.removeAttribute('open');
        $('#login-error').classList.add('hidden');
        $('#login-submit').focus();
      });
    });

    $('#main-content').addEventListener('keydown',e => {
      if (e.target.matches('[data-toggle-group]') && (e.key === 'Enter' || e.key === ' ')) {
        e.preventDefault();
        e.target.click();
      }
    });
    $('#btn-theme').addEventListener('click', toggleTheme);
    $('#btn-notifications').addEventListener('click', openNotificationsModal);
    $('#btn-password').addEventListener('click', openPasswordModal);
    $('#btn-logout').addEventListener('click', async () => {
      try { await api('/session', { method: 'DELETE' }); } catch (err) { if (err.status !== 401) { toast(err.message, 'error'); return; } }
      toast('已安全退出登录', 'info');
      showLogin();
    });

    $('#nav-tabs').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-tab]');
      if (!btn || btn.dataset.tab === state.tab) return;
      navigate(btn.dataset.tab);
    });

    $('#drawer-handle').addEventListener('click', openDrawer);
    $('#drawer-close').addEventListener('click', closeDrawer);
    $('#drawer-backdrop').addEventListener('click', closeDrawer);
    $('#drawer-goto-sched').addEventListener('click', () => {
      closeDrawer();
      navigate('stu-schedule');
    });
    $('#drawer-body').addEventListener('click', async (e) => {
      const btn = e.target.closest('[data-drawer-drop]');
      if (!btn) return;
      if (null === await askAction(`确定要退选「${btn.dataset.name}」吗？`)) return;
      try {
        await withSubmitOverlay('正在提交退选请求…', () =>
          api(`/enrollments/${encodeURIComponent(btn.dataset.drawerDrop)}`, { method: 'DELETE', ifMatch: state.etag })
        );
        toast(`已退选「${btn.dataset.name}」`, 'success');
        await loadCurrentTab();
        renderSelectedDrawer();
      } catch (err) { toast(err.message, 'error'); }
    });

    $('#page-back').addEventListener('click', () => { if (pageIndex > 0) history.back(); });
    window.addEventListener('popstate', restoreVisit);
    document.addEventListener('keydown', e => {
      if (e.key !== 'Escape' || $('#action-dialog').open) return;
      if (!$('.demo-accounts')?.open && !$('#modal-backdrop').classList.contains('hidden')) closeModal();
      else if ($('#selected-drawer').classList.contains('open')) closeDrawer();
      else $('.demo-accounts')?.removeAttribute('open');
    });
    $('#modal-close').addEventListener('click', closeModal);
    $('#modal-backdrop').addEventListener('click', (e) => {
      if (e.target === $('#modal-backdrop')) closeModal();
    });
  }

  async function loadCurrentTab() {
    pageRevision++;
    const main = $('#main-content');
    if (state.tab !== 'stu-catalog' && state.stuFilter.replacement) state.stuFilter=defaultFilter();
    main.onclick = null;
    main.replaceChildren(textNode('div', 'empty-state', '正在加载数据…'));
    try {
      switch (state.tab) {
        case 'stu-catalog': await loadStudentCatalog(); break;
        case 'stu-schedule': await loadStudentSchedule(); break;
        case 'stu-plan': await loadStudentPlan(); break;
        case 'stu-wishlist': await loadStudentWishlist(); break;
        case 'tea-courses': await loadTeacherCourses(); break;
        case 'tea-timetable': await loadTeacherTimetable(); break;
        case 'tea-requests': await loadTeacherRequests(); break;
        case 'adm-overview': await loadAdminOverview(); break;
        case 'adm-courses': await loadAdminCourses(); break;
        case 'adm-users': await loadAdminUsers(); break;
        case 'adm-requests': await loadAdminRequests(); break;
        case 'adm-batches': await loadAdminBatches(); break;
        case 'adm-logs': await loadAdminLogs(); break;
      }
    } catch (err) {
      if (err.name === 'AbortError') return;
      if (err.status === 401) { toast('登录状态已失效，请重新登录', 'warning'); showLogin(); return; }
      const card = document.createElement('div');
      card.className = 'card';
      card.append(textNode('div', 'empty-state', err.message));
      main.replaceChildren(card);
    }
  }

  // =========================================================================
  // 学生选课大厅
  // =========================================================================
  async function loadStudentCatalog() {
    const f = state.stuFilter;
    const qs = new URLSearchParams();
    if (f.q) qs.set('q', f.q);
    qs.set('scope', f.scope);
    qs.set('state', f.state);
    if (f.category) qs.set('category', f.category);
    if (f.replacement) qs.set('replacement', f.replacement);
    if (f.hideCompleted) qs.set('hideCompleted', 'true');

    const [catalog, enrolls, plan] = await Promise.all([
      api(`/courses?${qs.toString()}`), api('/enrollments'), api('/study-plan')
    ]);
    state.stuCatalog = catalog;
    state.stuEnrollments = enrolls;
    if (plan) state.stuPlan = plan;
    if (catalog.term) $('#topbar-term').textContent = catalog.term.name;
    trackSelectionWindow(catalog.summary);

    renderTabs();
    renderStudentCreditStrip();
    renderSelectedDrawer();
    renderStudentCatalog();

  }

  function groupCoursesBySubject(items) {
    const map = new Map();
    items.forEach((c) => {
      const key = c.courseGroup?.trim() || c.id;
      if (!map.has(key)) {
        map.set(key, { key, name: c.name, credits: c.credits, category: c.category, planType: c.planType, completed: c.completed, classes: [] });
      }
      const g = map.get(key);
      g.classes.push(c);
      if (c.planType && !g.planType) g.planType = c.planType;
      if (c.completed) g.completed = true;
    });
    return Array.from(map.values());
  }

  function renderStudentCatalog() {
    const { items, summary } = state.stuCatalog;
    const f = state.stuFilter;
    const main = $('#main-content');
    const now = campusNow();

    let bannerHtml = '';
    if (f.replacement) {
      bannerHtml = `
        <div class="banner banner-info">
          <div><strong>换课</strong>　原班 ${esc(state.stuEnrollments.items.find(e=>e.id===f.replacement)?.course.id)} · 仅列出可换的教学班，返回课表可退出。</div>
        </div>`;
    } else if (!summary.selectionOpen) {
      const countdown = summary.batchStart && now < summary.batchStart
        ? `距开放 <strong id="batch-countdown">${fmtCountdown(summary.batchStart - now)}</strong>`
        : '';
      bannerHtml = `
        <div class="banner banner-warn">
          <div>
            ${countdown ? `<strong>${esc(summary.batchName)}</strong> · ${countdown}` : `<strong>${esc(summary.closedReason || '本批次未开放')}</strong>`}
            <div class="batch-sub">${countdown ? `<span>${fmtTime(summary.batchStart)} 开放（北京时间）</span>` : ''}<span>预选不占名额</span></div>
          </div>
          <div style="display:flex;gap:8px;">
            <button type="button" class="btn btn-sm btn-outline" id="btn-goto-schedule">预览课表</button>
          </div>
        </div>`;
    } else {
      bannerHtml = `<div class="banner banner-success"><strong>${esc(summary.batchName)} · 已开放</strong>
        <span class="batch-sub"><span>${fmtTime(summary.batchEnd)} 截止（北京时间）</span><span>剩余 <strong id="batch-countdown">${fmtCountdown(summary.batchEnd - now + 1)}</strong></span></span></div>`;
    }

    const scopes = [['all','全部课程'],['recommended','本学期建议'],['plan','培养方案内']];
    const groups = groupCoursesBySubject(items);
    // 默认展开前 2 个课程组，方便一眼看到平行班比对
    if (groups.length && !groups.some(g => state.expandedGroups.has(g.key))) {
      groups.slice(0, 2).forEach((g) => state.expandedGroups.add(g.key));
    }

    main.innerHTML = `
      ${bannerHtml}

      <div class="category-pills" aria-label="课程范围">
        ${scopes.map(([key,label])=>`<button type="button" class="cat-pill ${f.scope===key?'active':''}"
          data-qst="${key}" aria-pressed="${f.scope===key}">${label}</button>`).join('')}
      </div>
      <div class="toolbar catalog-tools">
        <input type="search" class="search-input" id="stu-q" aria-label="搜索课程" value="${esc(f.q)}" placeholder="搜课程名、编号、教师或教室">
        <select id="stu-category" aria-label="课程类别">
          <option value="">全部类别</option>
          ${state.stuCatalog.categories.map(c=>`<option value="${esc(c.name)}" ${f.category===c.name?'selected':''}>${esc(c.name)} · ${c.classCount} 班</option>`).join('')}
        </select>
        <select id="stu-state" aria-label="选课状态" ${f.replacement ? 'disabled' : ''}>
          <option value="all" ${f.state === 'all' ? 'selected' : ''}>全部状态</option>
          <option value="available" ${f.state === 'available' ? 'selected' : ''}>当前可选</option>
          <option value="selected" ${f.state === 'selected' ? 'selected' : ''}>正式已选</option>
          <option value="draft" ${f.state === 'draft' ? 'selected' : ''}>已预选</option>
          <option value="favorite" ${f.state === 'favorite' ? 'selected' : ''}>我的收藏</option>
        </select>
        <label class="checkbox-label">
          <input type="checkbox" id="stu-hide-completed" ${f.hideCompleted ? 'checked' : ''}>
          <span>隐藏已修课程</span>
        </label>
        <button type="button" class="btn btn-primary" id="stu-search-btn">查询</button>
        <button type="button" class="btn btn-outline" id="stu-reset-btn">重置</button>
      </div>

      <div class="legend-bar">
        <div class="legend-items">
          <span class="legend-item"><span class="legend-swatch swatch-unselected"></span>未选课程</span>
          <span class="legend-item"><span class="legend-swatch swatch-selected"></span>已选课程</span>
          <span class="legend-item"><span class="legend-swatch swatch-planned"></span>预选 / 候补</span>
          <span class="muted">共 ${groups.length} 门课程（${items.length} 个教学班）</span>
        </div>
        <div style="display:flex;gap:6px;">
          <button type="button" class="btn btn-xs ${state.stuViewMode === 'accordion' ? 'btn-primary' : 'btn-outline'}" data-view-mode="accordion">教学班对比</button>
          <button type="button" class="btn btn-xs ${state.stuViewMode === 'cards' ? 'btn-primary' : 'btn-outline'}" data-view-mode="cards">课程卡片</button>
        </div>
      </div>

      ${!items.length
        ? `<div class="card"><div class="empty-state">${!summary.selectionOpen && f.state==='available' ? '本批次未开放正式选课。切换到「全部状态」可预排课程。' : '没有符合条件的课程，请调整筛选条件。'}</div></div>`
        : state.stuViewMode === 'accordion'
          ? renderAccordionGroups(groups, f.replacement)
          : `<div class="course-grid">${items.map((c) => renderCourseCard(c, f.replacement)).join('')}</div>`}
    `;

    $('#stu-search-btn').addEventListener('click', applyStuFilter);
    $('#stu-q').addEventListener('keydown', (e) => { if (e.key === 'Enter') applyStuFilter(); });
    $('#stu-category').addEventListener('change',applyStuFilter);
    $('#stu-state').addEventListener('change', applyStuFilter);
    $('#stu-hide-completed').addEventListener('change', applyStuFilter);
    $('#stu-reset-btn').onclick = () => changeFilter({...defaultFilter(),replacement:f.replacement,state:f.replacement ? 'available' : 'all'});
    const gotoSched = $('#btn-goto-schedule');
    if (gotoSched) gotoSched.addEventListener('click', () => navigate('stu-schedule'));
    main.onclick = handleStudentCatalogClick;
  }

  function renderAccordionGroups(groups, replacementId) {
    return `<div class="accordion-list">${groups.map((g) => {
      const reference = g.classes[0];
      const hasSelected = enrolledPeer(reference)?.course;
      const draft = state.stuEnrollments.draftCourses.find(c=>sameSubject(reference,c));
      const waiting = state.stuEnrollments.waitlists?.some(w=>sameSubject(reference,w.course));
      const hasPlanned = draft || waiting;
      const stateCls = hasSelected ? 'state-selected' : hasPlanned ? 'state-planned' : '';
      const expanded = state.expandedGroups.has(g.key);
      const plannedStatus = waiting ? (draft ? '预选 · 候补中' : '候补中') : (draft ? '已预选' : '未选');
      const statusText = hasSelected ? '已选 '+hasSelected.id : g.completed ? '已修读'
        : draft ? plannedStatus+' '+draft.id : plannedStatus;
      const statusTagCls = hasSelected ? 'tag-success' : g.completed ? 'tag-neutral' : hasPlanned ? 'tag-warning' : 'tag-primary';

      return `
        <div class="course-group-box ${stateCls} ${expanded ? 'expanded' : ''}" data-group-key="${esc(g.key)}">
          <div class="course-group-head" data-toggle-group="${esc(g.key)}" role="button" tabindex="0" aria-expanded="${expanded}">
            <div class="cg-left">
              <span class="tag ${statusTagCls}">${esc(statusText)}</span>
              <span class="cg-title">${esc(g.name)}</span>
              <span class="cg-meta">${g.credits} 学分 · ${esc(g.category)}</span>
              ${g.planType ? `<span class="tag tag-accent">方案内 · ${esc(g.planType)}</span>` : ''}
            </div>
            <div class="cg-right">
              <span class="cg-meta">${g.classes.length} 个教学班</span>
              <span class="cg-chevron">⌄</span>
            </div>
          </div>
          <div class="course-group-body">
            <div class="table-wrap">
              <table>
                <thead>
                  <tr><th>教学班编号</th><th>授课教师</th><th>上课时间与地点</th><th>已选 / 容量</th><th>选课与辅助操作</th></tr>
                </thead>
                <tbody>
                  ${g.classes.map((c) => renderParallelClassRow(c, replacementId)).join('')}
                </tbody>
              </table>
            </div>
          </div>
        </div>`;
    }).join('')}</div>`;
  }

  // 不从筛选后的课程列表找同课班级。另一个班可能已被教师名、课程编号或收藏筛选隐藏。
  const enrolledPeer = c => state.stuEnrollments.items.find(e => sameSubject(e.course,c));
  const draftPeer = c => state.stuEnrollments.draftCourses.find(d => d.id !== c.id && sameSubject(d,c));

  function draftConflicts(c) {
    const {items, draftCourses} = state.stuEnrollments;
    return [...items.map(e=>e.course),...draftCourses]
      .filter(other => !sameSubject(c,other) && periodOverlap(c,other));
  }

  const conflictNames = courses => courses.map(c=>`《${c.name}》${c.id}`).join('、');
  function conflictHint(c) {
    const conflicts = draftConflicts(c);
    if (!conflicts.length) return '';
    return `<div class="conflict-hint">与${esc(conflictNames(conflicts))} 时间冲突${!c.inPlan && !c.selected && !enrolledPeer(c) ? '，仍可预选' : ''}</div>`;
  }

  function planButton(c, wishlist = false) {
    const enrolled = enrolledPeer(c);
    if (enrolled) return wishlist ? `<span class="tag tag-success">已选 ${esc(enrolled.course.id)}</span>` : '';
    const peer = draftPeer(c);
    const action = wishlist ? `data-wl-plan="${esc(c.id)}"` : `data-act="toggle-plan" data-id="${esc(c.id)}"`;
    const label = c.inPlan ? '移出预选' : peer ? '预选换到此班' : '加入预选';
    return `<button type="button" class="btn btn-xs ${c.inPlan ? 'btn-outline btn-active-pill' : 'btn-outline'}"
      ${action} data-inplan="${!!c.inPlan}" aria-label="${label} ${esc(c.name)} ${esc(c.id)}">${label}</button>`;
  }

  function watchButton(c, wishlist = false) {
    const action = wishlist ? `data-wl-watch="${esc(c.id)}"` : `data-act="toggle-watch" data-id="${esc(c.id)}"`;
    return `<button type="button" class="btn btn-xs btn-outline ${c.watchSeat ? 'btn-active-pill' : ''}"
      ${action} data-watch="${!!c.watchSeat}">${c.watchSeat ? '关闭提醒' : '余量提醒'}</button>`;
  }

  async function saveDraft(courseId, inPlan, course) {
    const c = course || state.stuEnrollments.draftCourses.find(d=>d.id===courseId)
      || state.stuCatalog?.items.find(item=>item.id===courseId);
    if (!c) throw new Error('课程已变化，请刷新后重试。');
    const peer = inPlan && draftPeer(c);
    const conflicts = inPlan ? draftConflicts(c) : [];
    const warning = conflicts.length ? `与${conflictNames(conflicts)} 时间冲突` : '';
    const body = {courseId,inPlan};
    if (peer) {
      const msg = `《${c.name}》只能预选一个教学班。\n原班　${peer.id} ${peer.teacher} · ${fmtSlot(peer)}\n新班　${c.id} ${c.teacher} · ${fmtSlot(c)}\n${warning ? warning+'，仍可预选。\n' : ''}换班后保留原班的收藏和提醒设置。`;
      if (null === await askAction(msg,'确认换班')) return false;
      body.previousCourseId = peer.id;
    }
    await withSubmitOverlay('正在更新预选课表…', () => api('/favorites',{method:'POST',body}));
    if (inPlan) state.showDraftOverlay = true;
    const msg = peer ? `已从 ${peer.id} 换到 ${c.id}` : inPlan ? `已预选 ${c.id}` : `已移出预选 ${c.id}，保留收藏`;
    toast(warning ? msg+'，'+warning : msg, warning ? 'warning' : 'success');
    return true;
  }

  async function saveWatch(courseId, watchSeat) {
    await api('/favorites',{method:'POST',body:{courseId,watchSeat}});
    toast(watchSeat ? '已开启余量提醒' : '已关闭余量提醒','success');
  }

  async function enrollCourse(c) {
    const peer = draftPeer(c);
    if (peer && null === await askAction(`已预选《${c.name}》${peer.id}。确定正式选 ${c.id}（${c.teacher}）吗？成功后将移出 ${peer.id} 的预选，收藏和提醒仍保留。`,'确认选课')) return false;
    await withSubmitOverlay('正在提交选课…',()=>api('/enrollments',{method:'POST',body:{courseId:c.id},ifMatch:state.etag}));
    toast(`已选 ${c.id}，个人课表已更新`,'success');
    return true;
  }

  // 折叠表和卡片共用操作与限制，正式选课与预选换班分别提交。
  function courseActions(c, replacementId) {
    const id = esc(c.id);
    const {summary} = state.stuEnrollments;
    const enrolled = enrolledPeer(c);
    const button = (act,label,css='outline',attrs='') => `<button type="button" class="btn btn-xs btn-${css}" data-act="${act}" data-id="${id}" ${attrs}>${label}</button>`;
    const actions = [];
    if (replacementId) {
      actions.push(c.available ? button('replace','更换为此班','primary') : `<span class="muted">${esc(c.reason)}</span>`);
    } else if (enrolled && enrolled.course.id === c.id) {
      actions.push(`<span class="tag tag-success">已选</span>`);
      if (summary.selectionOpen) actions.push(button('drop-direct','退选','danger-soft',`data-eid="${esc(enrolled.id)}" data-name="${esc(c.name)}"`));
    } else {
      if (enrolled) {
        actions.push(`<span class="muted">已选 ${esc(enrolled.course.id)}</span>`);
        if (summary.selectionOpen && !c.full) actions.push(button('switch-class','换到此班','primary',`data-eid="${esc(enrolled.id)}"`));
      } else if (c.available) {
        actions.push(button('enroll','选课','primary'));
      } else if (c.waitlisted) {
        actions.push(button('leave-wait','退出候补'));
      } else if (c.full && c.canWait) {
        actions.push(button('join-wait','加入候补','primary'));
      } else if (summary.selectionOpen && c.reason && !c.full && !c.completed && c.reasonCode !== 'TIME_CONFLICT') {
        actions.push(`<span class="tag tag-danger">${esc(c.reason)}</span>`);
      }
      if (c.full && !enrolled) actions.push(button('alternatives','查看替代课','warn-soft'));
      actions.push(planButton(c),watchButton(c));
    }
    actions.push(button('detail','详情','ghost'));
    return actions.join('');
  }

  function renderParallelClassRow(c, replacementId) {
    return `
      <tr>
        <td><strong>${esc(c.id)}</strong></td>
        <td>${esc(c.teacher)}</td>
        <td>${fmtSlot(c)}<div class="muted">${esc(c.location)}</div>${replacementId ? '' : conflictHint(c)}</td>
        <td>
          <span class="tag ${c.full ? 'tag-danger' : 'tag-neutral'}">${c.enrolledCount} / ${c.capacity}${c.full?' · 已满':''}</span>
          ${c.waitlistCount > 0 ? `<span class="muted"> 候补 ${c.waitlistCount}</span>` : ''}
        </td>
        <td><div class="class-actions">${courseActions(c,replacementId)}</div></td>
      </tr>`;
  }

  function changeFilter(changes) {
    const f = state.stuFilter;
    const next = {...f,...changes};
    if (Object.keys(next).every(k=>next[k]===f[k])) return loadStudentCatalog();
    if (!f.replacement) return navigate('stu-catalog',next);
    state.stuFilter = next;
    state.expandedGroups.clear();
    return loadCurrentTab();
  }

  function applyStuFilter() {
    return changeFilter({ q:$('#stu-q').value.trim(), state:$('#stu-state').value,category:$('#stu-category').value,
      hideCompleted:$('#stu-hide-completed').checked });
  }

  function renderCourseCard(c, replacementId) {
    const pct = c.capacity > 0 ? Math.min(100, Math.round((c.enrolledCount * 100) / c.capacity)) : 0;
    const fillCls = c.full ? 'full' : pct >= 80 ? 'near' : 'ok';
    const cardCls = ['course-card', c.selected ? 'is-selected' : '', !c.selected && c.inPlan ? 'is-planned' : '', c.completed ? 'is-completed' : ''].filter(Boolean).join(' ');

    return `
      <article class="${cardCls}">
        <div class="course-card-top">
          <div>
            <div class="course-badges">
              <span class="tag tag-neutral">${esc(c.id)}</span>
              <span class="tag tag-primary">${esc(c.category)}</span>
              ${c.planType ? `<span class="tag tag-accent">方案内 · ${esc(c.planType)}</span>` : ''}
              ${c.completed ? '<span class="tag tag-success">已修读</span>' : ''}
            </div>
            <h3 class="course-title">${esc(c.name)}</h3>
          </div>
          <span class="tag tag-neutral">${c.credits} 学分</span>
        </div>
        <div class="course-meta">
          <div>${esc(c.teacher)} · ${esc(c.location)}</div>
          <div>${fmtSlot(c)}</div>
          ${replacementId ? '' : conflictHint(c)}
        </div>
        <p class="course-desc">${esc(c.description || '暂无简介')}</p>
        <div class="cap-bar-wrap">
          <div class="cap-bar-text"><span>已选 ${c.enrolledCount}/${c.capacity}</span><span>${c.full ? '已满员' : `余 ${c.remainingSeats}`}</span></div>
          <div class="cap-track"><div class="cap-fill ${fillCls}" style="width:${pct}%"></div></div>
        </div>
        <div class="course-actions">${courseActions(c,replacementId)}</div>
      </article>`;
  }

  async function handleStudentCatalogClick(e) {
    const scope = e.target.closest('[data-qst]');
    if (scope) {
      await changeFilter({scope:scope.dataset.qst, q:$('#stu-q').value.trim()});
      return;
    }
    const vm = e.target.closest('[data-view-mode]');
    if (vm) {
      state.stuViewMode = vm.dataset.viewMode;
      renderStudentCatalog();
      return;
    }
    const tg = e.target.closest('[data-toggle-group]');
    if (tg) {
      const k = tg.dataset.toggleGroup;
      if (state.expandedGroups.has(k)) state.expandedGroups.delete(k);
      else state.expandedGroups.add(k);
      tg.setAttribute('aria-expanded',String(state.expandedGroups.has(k)));
      tg.closest('.course-group-box').classList.toggle('expanded', state.expandedGroups.has(k));
      return;
    }

    const btn = e.target.closest('[data-act]');
    if (!btn) return;
    const act = btn.dataset.act;
    const id = btn.dataset.id;
    try {
      if (act === 'enroll') {
        if (await enrollCourse(state.stuCatalog.items.find(item=>item.id===id))) await loadStudentCatalog();
      } else if (act === 'drop-direct') {
        if (null === await askAction(`确定退选「${btn.dataset.name}」吗？`)) return;
        await withSubmitOverlay('正在提交退选请求……', () =>
          api(`/enrollments/${encodeURIComponent(btn.dataset.eid)}`, { method: 'DELETE', ifMatch: state.etag })
        );
        toast(`已退选「${btn.dataset.name}」`, 'success');
        await loadStudentCatalog();
      } else if (act === 'replace') {
        if (null === await askAction(`确认将原选课换为 ${id}？换课失败将保留原课。`,'确认换课')) return;
        await withSubmitOverlay('正在提交换课请求……', () =>
          api(`/enrollments/${encodeURIComponent(state.stuFilter.replacement)}`, { method: 'PUT', body: { courseId: id }, ifMatch: state.etag })
        );
        toast('换课成功，课表已更新', 'success');
        exitReplacement();
      } else if (act === 'join-wait') {
        const entry = await withSubmitOverlay('正在加入候补队列……', () =>
          api('/waitlist', { method: 'POST', body: { courseId: id } })
        );
        toast(`已加入候补队列（第 ${entry.position} 位），释放名额将自动递补并通知您`, 'success');
        await loadStudentCatalog();
      } else if (act === 'leave-wait') {
        await api(`/waitlist/${encodeURIComponent(id)}`, { method: 'DELETE' });
        toast('已退出候补队列', 'info');
        await loadStudentCatalog();
      } else if (act === 'switch-class') {
        const c = state.stuCatalog.items.find(item=>item.id===id);
        const old = enrolledPeer(c)?.course;
        if (!old || null === await askAction(`将《${c.name}》从 ${old.id} ${old.teacher} 换到 ${c.id} ${c.teacher}？\n新时间　${fmtSlot(c)}\n换班失败将保留原班。`,'确认正式换班')) return;
        await withSubmitOverlay('正在换班…', () => api(`/enrollments/${encodeURIComponent(btn.dataset.eid)}`,
          {method:'PUT',body:{courseId:id},ifMatch:state.etag}));
        toast(`已从 ${old.id} 换到 ${id}`,'success');
        await loadStudentCatalog();
      } else if (act === 'toggle-plan') {
        if (await saveDraft(id,btn.dataset.inplan !== 'true')) await loadStudentCatalog();
      } else if (act === 'toggle-watch') {
        await saveWatch(id,btn.dataset.watch !== 'true');
        await loadStudentCatalog();
      } else if (act === 'alternatives') {
        await openAlternativesModal(id);
      } else if (act === 'detail') {
        await openCourseDetailModal(id);
      }
    } catch (err) {
      if (err.code === 'course_full') {
        toast('该教学班刚刚被选满，正在为您推荐平行班或替代课程…', 'warning');
        await openAlternativesModal(id);
      } else if (err.name !== 'AbortError') {
        toast(err.message, 'error');
        if ([409,412].includes(err.status)) await loadCurrentTab();
      }
    }
  }

  async function openAlternativesModal(courseId) {
    const data = await api(`/courses/${encodeURIComponent(courseId)}/alternatives`);
    const watching = state.stuCatalog.items.some(c=>c.id===courseId && c.watchSeat);
    const renderAltList = (arr, emptyText) => arr.length ? arr.map((c) => `
      <div class="notif-item" style="display:flex;justify-content:space-between;align-items:center;gap:12px;">
        <div>
          <strong>${esc(c.id)} ${esc(c.name)}</strong>
          <span class="tag tag-neutral" style="margin-left:6px;">${c.credits} 学分</span>
          <div class="muted" style="font-size:12.5px;margin-top:3px;">👩‍🏫 ${esc(c.teacher)} · 🕒 ${fmtSlot(c)} · 📍 ${esc(c.location)} · 余量 ${c.remainingSeats}/${c.capacity}</div>
        </div>
        ${c.available
          ? `<button type="button" class="btn btn-primary btn-sm" data-alt-enroll="${esc(c.id)}">一键改选</button>`
          : `<span class="tag tag-warning">${esc(c.reason || '暂不可选')}</span>`}
      </div>`).join('') : `<div class="muted" style="font-size:13px;padding:6px 0;">${emptyText}</div>`;

    openModal(`满员替代推荐 · ${data.course.name}`, `
      <p class="muted" style="margin-top:0;">「${esc(data.course.name)}（${esc(data.course.teacher)}）」当前已满员，为您自动筛选了平行教学班与不冲突的同类别可选课程：</p>
      <h4 style="margin:14px 0 8px;">1. 同课程其他授课教师（平行班）</h4>
      ${renderAltList(data.sameCourseOthers || [], '该课程暂无其他平行教学班。')}
      <h4 style="margin:18px 0 8px;">2. 与当前课表不冲突的同类别课程</h4>
      ${renderAltList(data.similarAvailable || [], '暂无其他不冲突的同类别可选课程。')}
    `, {
      wide: true,
      footerHtml: watching ? '' : '<button type="button" class="btn btn-accent btn-sm" id="alt-watch-btn">开启原班余量提醒</button>',
      onOpen: (body, footer) => {
        body.addEventListener('click', async (e) => {
          const b = e.target.closest('[data-alt-enroll]');
          if (!b) return;
          try {
            const c = [...data.sameCourseOthers,...data.similarAvailable].find(item=>item.id===b.dataset.altEnroll);
            if (!await enrollCourse(c)) return;
            closeModal();
            await loadStudentCatalog();
          } catch (err) { toast(err.message, 'error'); }
        });
        $('#alt-watch-btn', footer)?.addEventListener('click', async () => {
          try {
            await saveWatch(courseId,true);
            closeModal();
            await loadStudentCatalog();
          } catch (err) { toast(err.message,'error'); }
        });
      }
    });
  }

  async function openCourseDetailModal(courseId) {
    const c = await api(`/courses/${encodeURIComponent(courseId)}`);
    const anns = c.announcements || [];
    openModal(`${c.id} · ${c.name}`, `
      <div class="course-badges" style="margin-bottom:12px;">
        <span class="tag tag-primary">${esc(c.category)}</span>
        <span class="tag tag-neutral">${c.credits} 学分</span>
        <span class="tag tag-neutral">余量 ${c.remainingSeats}/${c.capacity}</span>
        ${c.courseGroup ? `<span class="tag tag-accent">课程组：${esc(c.courseGroup)}</span>` : ''}
      </div>
      <div class="course-meta" style="margin-bottom:14px;">
        <div><strong>授课教师：</strong>${esc(c.teacher)}</div>
        <div><strong>上课时间：</strong>${fmtSlot(c)}</div>
        <div><strong>上课地点：</strong>${esc(c.location)}</div>
        <div><strong>最低开班线：</strong>${c.minStudents ?? 5} 人</div>
      </div>
      <div class="card" style="padding:14px;margin-bottom:14px;background:var(--surface-soft);">
        <div style="margin-bottom:8px;"><strong>课程简介：</strong>${esc(c.description || '暂无')}</div>
        <div style="margin-bottom:8px;"><strong>考核比例：</strong>${esc(c.gradingPolicy || '平时成绩 40% + 期末考核 60%')}</div>
        <div style="margin-bottom:8px;"><strong>指定教材：</strong>${esc(c.textbook || '开课后由任课教师公布')}</div>
        <div><strong>答疑与课程群：</strong>${esc(c.contactInfo || '开课后由任课教师通知')}</div>
      </div>
      <h4 style="margin:12px 0 8px;">课程公告（${anns.length}）</h4>
      ${anns.length ? anns.map((a) => `
        <div class="notif-item">
          <div class="notif-item-head"><strong>${esc(a.title)}</strong><span class="muted" style="font-size:12px;">${fmtTime(a.createdAt)}</span></div>
          <p class="notif-item-body">${esc(a.content)}</p>
        </div>`).join('') : '<div class="muted" style="font-size:13px;">教师暂未发布课程公告。</div>'}
    `);
  }

  async function loadStudentSchedule() {
    const data = await api('/enrollments');
    state.stuEnrollments = data;
    trackSelectionWindow(data.summary);
    renderTabs();
    renderStudentCreditStrip();
    renderSelectedDrawer();
    renderStudentSchedule();
  }

  function renderStudentSchedule() {
    const { items, draftCourses = [], summary, term } = state.stuEnrollments;
    const main = $('#main-content');
    const enrolledCourses = items.map((e) => e.course);
    const model = window.Timetable.build(enrolledCourses, state.showDraftOverlay ? draftCourses : []);
    main.innerHTML = `
      <section class="card week-sheet">
        <div class="card-head">
          <h2>个人周课表<span class="schedule-term">${esc(term.name)}</span></h2>
          <div class="schedule-actions">
            <label class="checkbox-label">
              <input type="checkbox" id="toggle-draft-overlay" ${state.showDraftOverlay ? 'checked' : ''}>
              <span>显示预选（${draftCourses.length}）</span>
            </label>
            <button type="button" class="btn btn-outline btn-sm" id="btn-print-timetable">下载课表 PDF</button>
          </div>
        </div>
        ${renderTimetableGrid(model)}
        ${!model.entries.length ? `<p class="week-empty">${draftCourses.length ? '勾选「显示预选」可查看预排课程。' : '还没有排课，去选课大厅挑选教学班。'}</p>` : ''}
      </section>

      <div class="card">
        <div class="card-head">
          <h2>正式选课（${items.length} 门 · ${summary.credits} 学分）</h2>
          ${items.length ? `<button type="button" class="btn btn-danger-soft btn-sm" ${selectionWindowAttributes(summary)} id="btn-drop-all">清空全部选课</button>` : ''}
        </div>
        ${items.length ? `
          <div class="table-wrap">
            <table>
              <thead><tr><th>课程编码</th><th>课程名称</th><th>课程类别</th><th>授课教师</th><th>学分</th><th>上课时间与地点</th><th>操作</th></tr></thead>
              <tbody>
                ${items.map((e) => `
                  <tr>
                    <td><span class="tag tag-neutral">${esc(e.course.id)}</span></td>
                    <td><strong>${esc(e.course.name)}</strong></td>
                    <td>${esc(e.course.category)}</td>
                    <td>${esc(e.course.teacher)}</td>
                    <td>${e.course.credits}</td>
                    <td>${fmtSlot(e.course)} · ${esc(e.course.location)}</td>
                    <td>
                      <button type="button" class="btn btn-xs btn-outline" ${selectionWindowAttributes(summary)} data-sched-act="replace" data-eid="${esc(e.id)}">换课</button>
                      <button type="button" class="btn btn-xs btn-danger-soft" ${selectionWindowAttributes(summary)} data-sched-act="drop" data-eid="${esc(e.id)}" data-name="${esc(e.course.name)}">退选</button>
                    </td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>` : '<div class="empty-state">尚未正式选课，预选不占名额。 <button class="link-btn" type="button" data-sched-act="catalog">前往选课大厅</button></div>'}
      </div>
    `;

    $('#toggle-draft-overlay').addEventListener('change', (e) => { state.showDraftOverlay = e.target.checked; renderStudentSchedule(); });
    $('#btn-print-timetable').onclick = () => exportSchedule('个人课表',term.name,model);
    const dropAll = $('#btn-drop-all');
    if (dropAll) {
      dropAll.addEventListener('click', async () => {
        if (null === await askAction('确定清空本学期全部已选课程吗？')) return;
        try {
          await withSubmitOverlay('正在清空已选课程……', () => api('/enrollments', { method: 'DELETE', ifMatch: state.etag }));
          toast('已清空全部选课', 'info');
          await loadStudentSchedule();
        } catch (err) { toast(err.message, 'error'); }
      });
    }
    main.onclick = async (e) => {
      const btn = e.target.closest('[data-sched-act]');
      if (!btn) return;
      if (btn.dataset.schedAct === 'catalog') {
        navigate('stu-catalog');
      } else if (btn.dataset.schedAct === 'compare') {
        const course = draftCourses.find(c=>c.id===btn.dataset.id);
        if (course) await navigate('stu-catalog',{...defaultFilter(),q:course.courseGroup || course.id});
      } else if (btn.dataset.schedAct === 'remove-draft') {
        try {
          await saveDraft(btn.dataset.id, false);
          await loadStudentSchedule();
        } catch (err) { toast(err.message, 'error'); }
      } else if (btn.dataset.schedAct === 'replace') {
        await navigate('stu-catalog',{...defaultFilter(),replacement:btn.dataset.eid,state:'available'});
      } else if (btn.dataset.schedAct === 'drop') {
        if (null === await askAction(`确定要退选「${btn.dataset.name}」吗？`)) return;
        try {
          await withSubmitOverlay('正在提交退选请求……', () =>
            api(`/enrollments/${encodeURIComponent(btn.dataset.eid)}`, { method: 'DELETE', ifMatch: state.etag })
          );
          toast(`已退选「${btn.dataset.name}」`, 'success');
          await loadStudentSchedule();
          await refreshNotifications();
        } catch (err) { toast(err.message, 'error'); }
      }
    };
  }

  function renderTimetableGrid(model) {
    const {days,rows,conflicts} = model;
    const cell = b => `<div class="slot-block slot-${b.kind}" data-class-id="${esc(b.id)}"
         ${b.conflictWith ? `title="与${esc(b.conflictWith)}冲突"` : ''}>
      ${b.draft ? `<button type="button" class="remove-draft" data-sched-act="remove-draft" data-id="${esc(b.id)}"
          aria-label="移出预选 ${esc(b.name)} ${esc(b.id)}" title="移出预选">×</button>` : ''}
      ${b.draft ? `<button class="class-link" type="button" data-sched-act="compare" data-id="${esc(b.id)}" title="查看该课程的教学班">${esc(b.heading)}</button>`
        : `<strong>${esc(b.heading)}</strong>`}<span>${esc(b.detail)}</span>
    </div>`;
    const warning = conflicts.length ? `<div class="schedule-conflicts" role="status">
      <strong>${conflicts.length} 组时间冲突</strong>
      <span>正式选课时同一时间只能选一门。点预选课名可查看教学班，点 × 可移出预选。</span>
      <ul>${conflicts.map(({a,b,when})=>`<li><b>${when}</b> ${esc(a.name)}（${esc(a.id)}）与${esc(b.name)}（${esc(b.id)}）</li>`).join('')}</ul>
    </div>` : '';
    return `${warning}<div class="timetable-wrap" role="region" aria-label="本周课表，按星期和节次排列" tabindex="0">
      <table class="timetable" style="--day-count:${days.length}">
        <thead><tr><th scope="col" class="period-col">节次 / 时间</th>${days.map(day=>`<th scope="col">${day}</th>`).join('')}</tr></thead>
        <tbody>${rows.map(r=>`<tr>
          <th scope="row" class="period-col">${r.label}<span>${r.time}</span></th>
          ${r.cells.map(blocks=>`<td>${blocks.map(cell).join('')}</td>`).join('')}
        </tr>`).join('')}</tbody>
      </table>
    </div>`;
  }

  async function loadStudentPlan() {
    const [data, catalog, enrolls] = await Promise.all([api('/study-plan'), api('/courses?state=all'), api('/enrollments')]);
    state.stuPlan = data;
    state.stuCatalog = catalog;
    state.stuEnrollments = enrolls;
    trackSelectionWindow(catalog.summary);
    renderTabs();
    renderSelectedDrawer();
    renderStudentCreditStrip();
    const courses = catalog.items;
    const academic = {COMPLETED:'已通过',ENROLLED:'在读',PENDING:'未修',FAILED:'未通过'};
    const modules = data.modules.map(m => {
      const entries = data.planItems.filter(p => p.module === m.name);
      const rows = entries.map(p => {
        const offerings = courses.filter(c => c.courseGroup === p.courseGroup);
        const remark = !offerings.length ? '本学期未开设' : offerings.some(c => c.selected) ? '已选教学班'
          : !catalog.summary.selectionOpen ? '可查看教学班' : offerings.some(c => c.available) ? '可选'
          : offerings.every(c => c.full) ? '教学班已满' : offerings[0].reason;
        const statusClass = {COMPLETED:'tag-success',ENROLLED:'tag-primary',PENDING:'tag-neutral',FAILED:'tag-danger'}[p.status];
        return `<tr><td><strong>${esc(p.courseName)}</strong><small>${esc(p.courseGroup)}</small></td>
          <td data-label="性质">${esc(p.courseType)}</td><td data-label="建议学期">${esc(p.recommendedTerm)}</td><td data-label="学分">${p.credits}</td>
          <td><span class="tag ${statusClass}">${academic[p.status]}</span></td>
          <td>${offerings.length && p.status !== 'COMPLETED'
            ? `<button class="link-btn" data-find-course="${esc(p.courseGroup)}" title="查看本学期开设的教学班">${esc(remark)} · ${offerings.length} 班</button>`
            : esc(remark)}</td></tr>`;
      }).join('');
      return `<details class="plan-module"><summary><strong>${esc(m.name)}</strong>
          <span>应修 ${m.required} · 已获 ${m.earned} · 在读 ${m.enrolled} · 尚缺 ${m.gap} 学分</span><progress max="${m.required || 1}" value="${m.earned}" aria-label="模块学分完成度"></progress></summary>
        <p>必修 ${m.compulsory} 学分，选修至少 ${m.electiveMin} 学分。</p>
        <div class="table-wrap"><table><thead><tr><th>课程 / 代码</th><th>性质</th><th>建议学期</th><th>学分</th><th>修读状态</th><th>本学期开课</th></tr></thead>
        <tbody>${rows}</tbody></table></div></details>`;
    }).join('');
    const totals = [[ '方案要求', data.planTotalCredits ],['已获学分',data.completedCredits],
      ['在读学分',data.enrolledCredits],['尚缺学分',data.planTotalCredits-data.completedCredits]];
    const planGroups = new Set(data.planItems.map(p => p.courseGroup));
    const studyCounts = Object.entries(academic).map(([status, label]) =>
      label + ' ' + data.planItems.filter(p => p.status === status).length + ' 门');
    $('#main-content').innerHTML = `<section class="card plan-document">
      <header class="plan-head"><h1>${esc(data.major || '专业待登记')}本科培养方案</h1>
        <p>${data.grade} 级 · 四年制 · 教学示例</p></header>
      ${modules ? `<dl class="plan-totals">${totals.map(([k,v])=>`<div><dt>${k}</dt><dd>${v}</dd></div>`).join('')}</dl>
      <div class="plan-counts"><strong>方案内共 ${data.planItems.length} 门</strong>
        ${studyCounts.map(item => `<span>${item}</span>`).join('')}</div>
      <p class="plan-note">学分按模块认定。在读课程单列，超出模块要求的选修学分不能抵扣必修课。方案外成绩见历年修读记录。</p>
      ${modules}` : '<p class="empty-state">该专业和年级尚未发布培养方案。</p>'}
      </section><section class="card"><div class="card-head"><h2>历年修读记录</h2></div>
      ${data.completedCourses.length ? `<div class="table-wrap"><table><thead><tr><th>课程</th><th>修读学期</th><th>课程学分</th><th>成绩</th><th>归属</th></tr></thead>
        <tbody>${data.completedCourses.map(r=>`<tr><td>${esc(r.courseName)}</td><td>${esc(r.termName)}</td><td>${r.credits}</td><td>${r.score}</td><td>${planGroups.has(r.courseGroup)?'方案内':'方案外'}</td></tr>`).join('')}</tbody></table></div>`
        : '<p class="empty-state">尚无学期成绩记录。</p>'}</section>`;
    $('#main-content').onclick = e => {
      const btn = e.target.closest('[data-find-course]');
      if (!btn) return;
      navigate('stu-catalog',{...defaultFilter(),q:btn.dataset.findCourse});
    };
  }




  async function loadStudentWishlist() {
    const [enrolls, favCatalog] = await Promise.all([api('/enrollments'), api('/courses?state=favorite')]);
    state.stuEnrollments = enrolls;
    trackSelectionWindow(enrolls.summary);
    renderTabs();
    renderStudentCreditStrip();
    renderSelectedDrawer();
    const waitlists = enrolls.waitlists || [];
    const favs = favCatalog.items || [];

    $('#main-content').innerHTML = `
      <div class="card" style="margin-bottom:20px;">
        <div class="card-head"><h2>我的候补队列（${waitlists.length}）</h2></div>
        ${waitlists.length ? `
          <div class="table-wrap">
            <table>
              <thead><tr><th>课程</th><th>当前排位</th><th>加入时间</th><th>说明</th><th>操作</th></tr></thead>
              <tbody>
                ${waitlists.map((w) => `
                  <tr>
                    <td><strong>${esc(w.courseId)} ${esc(w.course.name)}</strong></td>
                    <td><span class="tag tag-warning">第 ${w.position} 位</span></td>
                    <td>${fmtTime(w.createdAt)}</td>
                    <td class="muted">有空位时按顺序复核批次、时间冲突和学分，递补成功后发送通知。</td>
                    <td><button type="button" class="btn btn-xs btn-danger-soft" data-wl-leave="${esc(w.courseId)}">退出候补</button></td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>` : '<div class="empty-state">当前没有排队候补的课程。</div>'}
      </div>

      <div class="card">
        <div class="card-head"><h2>收藏与预选（${favs.length}）</h2></div>
        ${favs.length ? `
          <div class="table-wrap">
            <table>
              <thead><tr><th>课程信息</th><th>时间与余量</th><th>预选课表</th><th>退课余量提醒</th><th>操作</th></tr></thead>
              <tbody>
                ${favs.map((c) => `
                  <tr>
                    <td><strong>${esc(c.id)} ${esc(c.name)}</strong><div class="muted" style="font-size:12px;">${esc(c.teacher)} · ${c.credits} 学分</div></td>
                    <td>${fmtSlot(c)}<div class="muted" style="font-size:12px;">余量 ${c.remainingSeats}/${c.capacity}</div></td>
                    <td>${planButton(c,true)}${conflictHint(c)}</td>
                    <td>${watchButton(c,true)}</td>
                    <td>
                      ${!c.selected && c.available ? `<button type="button" class="btn btn-xs btn-primary" data-wl-enroll="${esc(c.id)}">立即选课</button>` : ''}
                      <button type="button" class="btn btn-xs btn-ghost" data-wl-unfav="${esc(c.id)}">移除</button>
                    </td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>` : '<div class="empty-state">暂无收藏。加入预选或开启余量提醒后，课程会显示在这里。</div>'}
      </div>
    `;

    $('#main-content').onclick = async (e) => {
      const t = e.target.closest('button');
      if (!t) return;
      try {
        if (t.dataset.wlLeave) { await api(`/waitlist/${encodeURIComponent(t.dataset.wlLeave)}`, { method: 'DELETE' }); toast('已退出候补', 'info'); await loadStudentWishlist(); }
        else if (t.dataset.wlPlan) {
          const id = t.dataset.wlPlan;
          if (await saveDraft(id,t.dataset.inplan !== 'true',favs.find(c=>c.id===id))) await loadStudentWishlist();
        } else if (t.dataset.wlWatch) {
          await saveWatch(t.dataset.wlWatch,t.dataset.watch !== 'true');
          await loadStudentWishlist();
        }
        else if (t.dataset.wlEnroll) {
          if (await enrollCourse(favs.find(c=>c.id===t.dataset.wlEnroll))) await loadStudentWishlist();
        } else if (t.dataset.wlUnfav) {
          const c = favs.find(item=>item.id===t.dataset.wlUnfav);
          if ((c.inPlan || c.watchSeat) && null === await askAction(`移除《${c.name}》${c.id} 的收藏也会${[c.inPlan && '移出预选',c.watchSeat && '关闭余量提醒'].filter(Boolean).join('、')}。`,'移除收藏')) return;
          await api(`/favorites/${encodeURIComponent(c.id)}`,{method:'DELETE'});
          toast('已移除收藏','info');
          await loadStudentWishlist();
        }
      } catch (err) {
        if (err.name === 'AbortError') return;
        toast(err.message,'error');
        if ([409,412].includes(err.status)) await loadCurrentTab();
      }
    };
  }

  // =========================================================================
  // 教师端
  // =========================================================================
  async function loadTeacherCourses() {
    const data = await api('/teacher/courses');
    state.teacherData = data;
    if (data.term) $('#topbar-term').textContent = data.term.name;
    const { items, stats, capacityRequests = [] } = data;
    const pendingReq = capacityRequests.filter((r) => r.status === 'PENDING').length;

    $('#main-content').innerHTML = `
      <div class="kpi-grid">
        <div class="kpi-card"><div class="kpi-label">本学期授课门数</div><div class="kpi-value">${stats.courseCount}</div></div>
        <div class="kpi-card"><div class="kpi-label">累计选课学生</div><div class="kpi-value">${stats.totalEnrolled} / ${stats.totalCapacity}</div><div class="kpi-sub">平均满座率 ${stats.fillRate}%</div></div>
        <div class="kpi-card"><div class="kpi-label">授课总学分</div><div class="kpi-value">${stats.totalCredits}</div></div>
        <div class="kpi-card"><div class="kpi-label">待审批申请</div><div class="kpi-value">${pendingReq}</div></div>
      </div>

      <div class="course-grid">
        ${items.map((c) => {
          const pct = c.capacity > 0 ? Math.min(100, Math.round((c.enrolledCount * 100) / c.capacity)) : 0;
          const fillCls = c.full ? 'full' : pct >= 80 ? 'near' : 'ok';
          return `
            <article class="course-card">
              <div class="course-card-top">
                <div>
                  <div class="course-badges">
                    <span class="tag tag-neutral">${esc(c.id)}</span>
                    <span class="tag tag-primary">${esc(c.category)}</span>
                    ${c.underMinimum ? `<span class="tag tag-danger">低于最低开班线（${c.minStudents}人）</span>` : ''}
                    ${c.waitlistCount > 0 ? `<span class="tag tag-warning">候补 ${c.waitlistCount} 人</span>` : ''}
                  </div>
                  <h3 class="course-title">${esc(c.name)}</h3>
                </div>
                <span class="tag tag-neutral">${c.credits} 学分</span>
              </div>
              <div class="course-meta"><div>🕒 ${fmtSlot(c)}</div><div>📍 ${esc(c.location)}</div></div>
              <div class="muted" style="font-size:12.5px;">
                <div><strong>考核：</strong>${esc(c.gradingPolicy || '未填写')}</div>
                <div><strong>答疑群：</strong>${esc(c.contactInfo || '未填写')}</div>
              </div>
              <div class="cap-bar-wrap">
                <div class="cap-bar-text"><span>已选 ${c.enrolledCount} / ${c.capacity}</span><span>${pct}%</span></div>
                <div class="cap-track"><div class="cap-fill ${fillCls}" style="width:${pct}%"></div></div>
              </div>
              <div class="course-actions">
                <button type="button" class="btn btn-primary btn-sm" data-tea-act="roster" data-id="${esc(c.id)}">名单与画像</button>
                <button type="button" class="btn btn-outline btn-sm" data-tea-act="info" data-id="${esc(c.id)}">教学说明</button>
                <button type="button" class="btn btn-outline btn-sm" data-tea-act="announce" data-id="${esc(c.id)}">发布公告</button>
                <button type="button" class="btn btn-warn-soft btn-sm" data-tea-act="capacity" data-id="${esc(c.id)}">扩容或换教室</button>
              </div>
            </article>`;
        }).join('')}
      </div>
    `;

    $('#main-content').onclick = async (e) => {
      const btn = e.target.closest('[data-tea-act]');
      if (!btn) return;
      const cid = btn.dataset.id;
      const course = items.find((x) => x.id === cid);
      if (btn.dataset.teaAct === 'roster') await openTeacherRosterModal(cid);
      else if (btn.dataset.teaAct === 'info') openTeachingInfoModal(course);
      else if (btn.dataset.teaAct === 'announce') openAnnouncementModal(course);
      else if (btn.dataset.teaAct === 'capacity') openCapacityRequestModal(course);
    };
  }

  async function openTeacherRosterModal(courseId) {
    const data = await api(`/teacher/courses/${encodeURIComponent(courseId)}/students`);
    const students = data.students || [];
    const total = students.length || 1;
    const renderBars = (mapObj) => {
      const entries = Object.entries(mapObj || {});
      if (!entries.length) return '<div class="muted" style="font-size:13px;">暂无选课学生</div>';
      return `<div class="stat-bar-list">${entries.map(([k, v]) => {
        const pct = Math.round((v * 100) / total);
        return `<div class="stat-bar-row"><div class="stat-bar-head"><span>${esc(k)}</span><span>${v} 人（${pct}%）</span></div><div class="cap-track"><div class="cap-fill ok" style="width:${pct}%"></div></div></div>`;
      }).join('')}</div>`;
    };

    openModal(`选课名单与学生构成画像 · ${data.course.name}`, `
      <div class="two-col">
        <div class="card" style="padding:14px;"><h4 style="margin:0 0 10px;">专业分布</h4>${renderBars(data.majorBreakdown)}</div>
        <div class="card" style="padding:14px;"><h4 style="margin:0 0 10px;">年级分布</h4>${renderBars(data.gradeBreakdown)}</div>
      </div>
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;flex-wrap:wrap;gap:8px;">
        <strong>已选学生名单（共 ${students.length} 人）</strong>
        <div style="display:flex;gap:8px;">
          <button type="button" class="btn btn-outline btn-sm" id="btn-export-csv">导出 CSV 名单</button>
          <button type="button" class="btn btn-accent btn-sm" id="btn-print-signin">下载点名册 PDF</button>
        </div>
      </div>
      ${students.length ? `
        <div class="table-wrap">
          <table>
            <thead><tr><th>学号</th><th>姓名</th><th>年级</th><th>专业 / 院系</th><th>选课时间</th></tr></thead>
            <tbody>
              ${students.map((s) => `<tr><td>${esc(s.studentId)}</td><td><strong>${esc(s.name)}</strong></td><td>${s.grade ? s.grade + '级' : '-'}</td><td>${esc(s.major || s.department || '-')}</td><td>${fmtTime(s.enrolledAt)}</td></tr>`).join('')}
            </tbody>
          </table>
        </div>` : '<div class="empty-state">目前暂无学生选修本课程。</div>'}
    `, {
      wide: true,
      onOpen: (body) => {
        $('#btn-export-csv', body).addEventListener('click', () => {
          const header = ['学号', '姓名', '年级', '专业', '院系', '选课时间'];
          const rows = students.map((s) => [s.studentId, s.name, s.grade || '', s.major || '', s.department || '', fmtTime(s.enrolledAt)]);
          const csv = '\uFEFF' + [header, ...rows].map((r) => r.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(',')).join('\n');
          const a = document.createElement('a');
          a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }));
          a.download = `${data.course.id}-${data.course.name}-选课名单.csv`;
          a.click();
          setTimeout(() => URL.revokeObjectURL(a.href), 30000);
        });
        $('#btn-print-signin', body).addEventListener('click', async event => {
          const button = event.currentTarget;
          button.disabled = true;
          try { await window.AttendancePdf.download(data.course, students); }
          catch (error) { toast(error.message || '点名册下载失败，请重试', 'error'); }
          finally { button.disabled = false; }
        });
      }
    });
  }

  function openTeachingInfoModal(course) {
    openModal(`编辑教学说明 · ${course.name}`, `
      <form id="tea-info-form" class="form-stack">
        <div class="field"><label>考核比例与评价方式</label><input name="gradingPolicy" value="${esc(course.gradingPolicy || '')}"></div>
        <div class="field"><label>指定教材与参考书目</label><input name="textbook" value="${esc(course.textbook || '')}"></div>
        <div class="field"><label>答疑时间与课程通知群</label><input name="contactInfo" value="${esc(course.contactInfo || '')}"></div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="save-tea-info">保存说明</button>',
      onOpen: (body, footer) => {
        $('#save-tea-info', footer).addEventListener('click', async () => {
          const fd = new FormData($('#tea-info-form', body));
          try {
            await api(`/teacher/courses/${encodeURIComponent(course.id)}/teaching-info`, {
              method: 'PUT',
              body: { gradingPolicy: fd.get('gradingPolicy').trim(), textbook: fd.get('textbook').trim(), contactInfo: fd.get('contactInfo').trim() }
            });
            closeModal();
            toast('教学说明已更新', 'success');
            await loadTeacherCourses();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  function openAnnouncementModal(course) {
    openModal(`发布课程公告 · ${course.name}`, `
      <form id="ann-form" class="form-stack">
        <p class="muted" style="margin:0;font-size:13px;">发布后将自动向本课程全体已选学生推送站内通知。</p>
        <div class="field"><label>公告标题</label><input name="title" required maxlength="120"></div>
        <div class="field"><label>公告正文</label><textarea name="content" rows="4" required maxlength="500"></textarea></div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="send-ann">发布并通知学生</button>',
      onOpen: (body, footer) => {
        $('#send-ann', footer).addEventListener('click', async () => {
          const form = $('#ann-form', body);
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          try {
            await api(`/teacher/courses/${encodeURIComponent(course.id)}/announcements`, { method: 'POST', body: { title: fd.get('title').trim(), content: fd.get('content').trim() } });
            closeModal();
            toast('课程公告已发布', 'success');
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  function openCapacityRequestModal(course) {
    openModal(`申请课程扩容 / 更换教室 · ${course.name}`, `
      <form id="cap-req-form" class="form-stack">
        <p class="muted" style="margin:0;font-size:13px;">当前容量 ${course.capacity} 人，已选 ${course.enrolledCount} 人，候补 ${course.waitlistCount} 人。</p>
        <div class="form-grid">
          <div class="field"><label>申请调整后容量</label><input type="number" name="requestedCapacity" required min="${course.capacity}" max="500" value="${Math.min(500, course.capacity + 15)}"></div>
          <div class="field"><label>申请更换教室（可选）</label><input name="requestedLocation" value="${esc(course.location)}"></div>
          <div class="field full"><label>申请理由</label><textarea name="reason" rows="3" required maxlength="400"></textarea></div>
        </div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="submit-cap-req">提交教务审批</button>',
      onOpen: (body, footer) => {
        $('#submit-cap-req', footer).addEventListener('click', async () => {
          const form = $('#cap-req-form', body);
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          try {
            await api('/teacher/capacity-requests', {
              method: 'POST',
              body: { courseId: course.id, requestedCapacity: Number(fd.get('requestedCapacity')), requestedLocation: fd.get('requestedLocation').trim(), reason: fd.get('reason').trim() }
            });
            closeModal();
            toast(Number(fd.get('requestedCapacity')) === course.capacity ? '换教室申请已提交' : '扩容申请已提交', 'success');
            await loadTeacherCourses();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  async function exportSchedule(title,term,model) {
    try { await window.AttendancePdf.timetable(title,term,model); }
    catch (error) { toast(error.message || '课表下载失败，请重试', 'error'); }
  }

  async function loadTeacherTimetable() {
    state.teacherData = await api('/teacher/courses');
    const model = window.Timetable.build(state.teacherData.items || []);
    const term = state.teacherData.term.name;
    $('#main-content').innerHTML = `
      <section class="card week-sheet">
        <div class="card-head">
          <h2>授课周课表<span class="schedule-term">${esc(term)}</span></h2>
          <button type="button" class="btn btn-outline btn-sm" id="teacher-print">下载课表 PDF</button>
        </div>
        ${renderTimetableGrid(model)}
      </section>`;
    $('#teacher-print').onclick = () => exportSchedule('授课课表',term,model);
  }

  async function loadTeacherRequests() {
    const data = await api('/teacher/courses');
    state.teacherData = data;
    const reqs = data.capacityRequests || [];
    const tag = (s) => s === 'APPROVED' ? '<span class="tag tag-success">已通过</span>' : s === 'REJECTED' ? '<span class="tag tag-danger">已驳回</span>' : '<span class="tag tag-warning">待审批</span>';
    $('#main-content').innerHTML = `
      <div class="card">
        <div class="card-head"><h2>我的扩容 / 换教室申请记录（${reqs.length}）</h2></div>
        ${reqs.length ? `
          <div class="table-wrap">
            <table>
              <thead><tr><th>课程</th><th>容量调整</th><th>教室调整</th><th>申请理由</th><th>状态</th><th>教务回复</th></tr></thead>
              <tbody>
                ${reqs.map((r) => `<tr><td><strong>${esc(r.courseId)} ${esc(r.courseName)}</strong></td><td>${r.currentCapacity} → <strong>${r.requestedCapacity}</strong></td><td>${esc(r.requestedLocation || '不变')}</td><td>${esc(r.reason)}</td><td>${tag(r.status)}</td><td class="muted">${esc(r.adminNote || '-')}</td></tr>`).join('')}
              </tbody>
            </table>
          </div>` : '<div class="empty-state">尚未提交过扩容或换教室申请。</div>'}
      </div>`;
  }

  // =========================================================================
  // 管理员端
  // =========================================================================
  async function loadAdminOverview() {
    const data = await api('/admin/stats');
    state.adminStats = data;
    if (data.term) $('#topbar-term').textContent = data.term.name;
    renderTabs();
    const { overview, hotCourses = [], coldCourses = [], courseRates = [], recentLogs = [] } = data;

    $('#main-content').innerHTML = `
      <div class="kpi-grid">
        <div class="kpi-card"><div class="kpi-label">总选课人次</div><div class="kpi-value">${overview.enrollmentCount}</div><div class="kpi-sub">总体满座率 ${overview.fillRate}%</div></div>
        <div class="kpi-card"><div class="kpi-label">本学期开设教学班</div><div class="kpi-value">${overview.courseCount}</div><div class="kpi-sub">总座位数 ${overview.totalCapacity}</div></div>
        <div class="kpi-card"><div class="kpi-label">在册学生 / 教师</div><div class="kpi-value">${overview.studentCount} / ${overview.teacherCount}</div></div>
        <div class="kpi-card"><div class="kpi-label">候补排队人次</div><div class="kpi-value">${overview.waitlistCount}</div></div>
        <div class="kpi-card"><div class="kpi-label">待审批申请</div><div class="kpi-value" style="color:${overview.pendingRequests > 0 ? 'var(--warning)' : 'inherit'};">${overview.pendingRequests}</div></div>
      </div>

      <div class="two-col admin-breakdown">
        <div class="card">
          <div class="card-head"><h3>🔥 爆满与高候补课程预警（${hotCourses.length}）</h3><span class="tag tag-danger">建议扩容或增开平行班</span></div>
          ${hotCourses.length ? hotCourses.map((c) => `
            <div class="notif-item" style="display:flex;justify-content:space-between;align-items:center;">
              <div><strong>${esc(c.id)} ${esc(c.name)}</strong><div class="muted" style="font-size:12px;">${esc(c.teacher)} · 已选 ${c.enrolled}/${c.capacity} · 候补 ${c.waitlistCount} 人</div></div>
              <span class="tag tag-danger">${c.rate}%</span>
            </div>`).join('') : '<div class="empty-state" style="padding:18px;">暂无爆满课程。</div>'}
        </div>
        <div class="card">
          <div class="card-head"><h3>❄️ 低人数开班预警（${coldCourses.length}）</h3><span class="tag tag-warning">低于最低开班线</span></div>
          ${coldCourses.length ? coldCourses.map((c) => `
            <div class="notif-item" style="display:flex;justify-content:space-between;align-items:center;">
              <div><strong>${esc(c.id)} ${esc(c.name)}</strong><div class="muted" style="font-size:12px;">${esc(c.teacher)} · 当前 ${c.enrolled} 人（最低开班线 ${c.minStudents} 人）</div></div>
              <span class="tag tag-warning">需关注</span>
            </div>`).join('') : '<div class="empty-state" style="padding:18px;">所有课程均达到开班人数线。</div>'}
        </div>
      </div>

      <div class="two-col admin-breakdown">
        <div class="card">
          <div class="card-head"><h3>各课程选课饱和度</h3></div>
          <div class="stat-bar-list">
            ${courseRates.map((r) => `
              <div class="stat-bar-row">
                <div class="stat-bar-head"><span>${esc(r.id)} ${esc(r.name)}</span><span>${r.enrolled}/${r.capacity}（${r.rate}%）</span></div>
                <div class="cap-track"><div class="cap-fill ${r.rate >= 100 ? 'full' : r.rate >= 80 ? 'near' : 'ok'}" style="width:${Math.min(100, r.rate)}%"></div></div>
              </div>`).join('')}
          </div>
        </div>
        <div class="card">
          <div class="card-head"><h3>最近业务动态</h3></div>
          ${recentLogs.length ? recentLogs.map((l) => `
            <div class="notif-item">
              <div class="notif-item-head"><strong>${esc(l.action)}</strong><span class="tag ${l.statusCode < 400 ? 'tag-success' : 'tag-danger'}">${l.statusCode}</span></div>
              <p class="notif-item-body">${esc(l.operatorName || l.operatorId)} · ${esc(l.detail === l.action ? l.requestUri : l.detail)} · ${fmtLogTime(l.createdAt)}</p>
            </div>`).join('') : '<div class="empty-state">暂无动态记录。</div>'}
        </div>
      </div>
    `;
  }

  async function loadAdminCourses() {
    const data = await api(`/admin/courses?q=${encodeURIComponent(state.adminCourseQ)}`);
    state.adminCourses = data;
    const { items = [], teachers = [] } = data;

    $('#main-content').innerHTML = `
      <div class="toolbar">
        <input type="search" class="search-input" id="adm-course-q" value="${esc(state.adminCourseQ)}" placeholder="按课程编号、名称、教师或教室搜索…">
        <button type="button" class="btn btn-outline" id="adm-course-search">查询</button>
        <button type="button" class="btn btn-accent" id="adm-course-import">批量导入课程 (CSV)</button>
        <button type="button" class="btn btn-primary" id="adm-course-add">+ 新增课程</button>
      </div>
      <div class="table-wrap">
        <table>
          <thead><tr><th>编号</th><th>课程名称 / 组别</th><th>授课教师</th><th>学分</th><th>时间与教室</th><th>选课/容量（最低线）</th><th>操作</th></tr></thead>
          <tbody>
            ${items.map((c) => `
              <tr>
                <td><span class="tag tag-neutral">${esc(c.id)}</span></td>
                <td><strong>${esc(c.name)}</strong>${c.courseGroup ? `<div class="muted" style="font-size:11.5px;">课程组：${esc(c.courseGroup)}</div>` : ''}</td>
                <td>${esc(c.teacher)}</td>
                <td>${c.credits}</td>
                <td>${fmtSlot(c)} · ${esc(c.location)}</td>
                <td>${c.enrolledCount}/${c.capacity} <span class="muted">（线 ${c.minStudents}）</span></td>
                <td>
                  <button type="button" class="btn btn-xs btn-accent" data-ac-act="roster" data-id="${esc(c.id)}">名单与调剂</button>
                  <button type="button" class="btn btn-xs btn-outline" data-ac-act="edit" data-id="${esc(c.id)}">编辑</button>
                  <button type="button" class="btn btn-xs btn-danger-soft" data-ac-act="del" data-id="${esc(c.id)}" data-name="${esc(c.name)}">删除</button>
                </td>
              </tr>`).join('')}
          </tbody>
        </table>
      </div>
    `;

    $('#adm-course-search').addEventListener('click', () => { state.adminCourseQ = $('#adm-course-q').value.trim(); loadAdminCourses(); });
    $('#adm-course-q').addEventListener('keydown', (e) => { if (e.key === 'Enter') { state.adminCourseQ = $('#adm-course-q').value.trim(); loadAdminCourses(); } });
    $('#adm-course-add').addEventListener('click', () => openAdminCourseModal(null, teachers));
    $('#adm-course-import').addEventListener('click', () => openCsvImportModal('courses'));
    $('#main-content').onclick = async (e) => {
      const btn = e.target.closest('[data-ac-act]');
      if (!btn) return;
      const cid = btn.dataset.id;
      if (btn.dataset.acAct === 'edit') openAdminCourseModal(items.find((x) => x.id === cid), teachers);
      else if (btn.dataset.acAct === 'roster') await openAdminRosterModal(cid);
      else if (btn.dataset.acAct === 'del') {
        if (null === await askAction(`确定删除课程「${btn.dataset.name}」吗？`)) return;
        try { await api(`/admin/courses/${encodeURIComponent(cid)}`, { method: 'DELETE' }); toast('课程已删除', 'info'); await loadAdminCourses(); }
        catch (err) { toast(err.message, 'error'); }
      }
    };
  }

  function openAdminCourseModal(course, teachers) {
    const isEdit = !!course;
    openModal(isEdit ? `编辑课程 · ${course.id}` : '新增课程（自动检测教师/教室排课冲突）', `
      <form id="adm-c-form" class="form-grid">
        <div class="field"><label>课程编号</label><input name="id" value="${esc(course ? course.id : '')}" ${isEdit ? 'readonly' : 'required'} placeholder="如 C101"></div>
        <div class="field"><label>课程名称</label><input name="name" required value="${esc(course ? course.name : '')}"></div>
        <div class="field"><label>课程组编码（平行班共用）</label><input name="courseGroup" value="${esc(course ? course.courseGroup : '')}" placeholder="如 CS-WEB"></div>
        <div class="field"><label>授课教师</label>
          <select name="teacherId" required>${teachers.map((t) => `<option value="${esc(t.id)}" ${course && course.teacherId === t.id ? 'selected' : ''}>${esc(t.name)}（${esc(t.id)}）</option>`).join('')}</select>
        </div>
        <div class="field"><label>课程类别</label><input name="category" required value="${esc(course ? course.category : '专业选修')}"></div>
        <div class="field"><label>学分</label><input type="number" name="credits" required min="1" max="12" value="${course ? course.credits : 3}"></div>
        <div class="field"><label>课程容量</label><input type="number" name="capacity" required min="1" max="500" value="${course ? course.capacity : 40}"></div>
        <div class="field"><label>最低开班人数</label><input type="number" name="minStudents" required min="0" max="500" value="${course ? course.minStudents : 5}"></div>
        <div class="field"><label>上课星期</label><select name="day">${[1, 2, 3, 4, 5, 6, 7].map((d) => `<option value="${d}" ${course && course.day === d ? 'selected' : ''}>${DAYS[d]}</option>`).join('')}</select></div>
        <div class="field"><label>上课教室</label><input name="location" required value="${esc(course ? course.location : '')}"></div>
        <div class="field"><label>开始节次</label><input type="number" name="startPeriod" required min="1" max="12" value="${course ? course.startPeriod : 1}"></div>
        <div class="field"><label>结束节次</label><input type="number" name="endPeriod" required min="1" max="12" value="${course ? course.endPeriod : 2}"></div>
        <div class="field full"><label>课程简介</label><textarea name="description" rows="2">${esc(course ? course.description : '')}</textarea></div>
      </form>
    `, {
      wide: true,
      footerHtml: '<button type="button" class="btn btn-primary" id="adm-c-save">保存课程</button>',
      onOpen: (body, footer) => {
        $('#adm-c-save', footer).addEventListener('click', async () => {
          const form = $('#adm-c-form', body);
          form.elements.minStudents.max = form.elements.capacity.value;
          form.elements.endPeriod.min = form.elements.startPeriod.value;
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          const payload = {
            name: fd.get('name').trim(), courseGroup: fd.get('courseGroup').trim(), teacherId: fd.get('teacherId'),
            category: fd.get('category').trim(), credits: Number(fd.get('credits')), capacity: Number(fd.get('capacity')),
            minStudents: Number(fd.get('minStudents')), day: Number(fd.get('day')), startPeriod: Number(fd.get('startPeriod')),
            endPeriod: Number(fd.get('endPeriod')), location: fd.get('location').trim(), description: fd.get('description').trim()
          };
          try {
            if (isEdit) await api(`/admin/courses/${encodeURIComponent(course.id)}`, { method: 'PUT', body: payload });
            else { payload.id = fd.get('id').trim(); await api('/admin/courses', { method: 'POST', body: payload }); }
            closeModal();
            toast(isEdit ? '课程更新成功' : '课程创建成功', 'success');
            await loadAdminCourses();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  async function openAdminRosterModal(courseId) {
    const data = await api(`/admin/courses/${encodeURIComponent(courseId)}/students`);
    const students = data.students || [];
    openModal(`课程名单与教务手工调剂 · ${data.course.name}`, `
      <div class="banner banner-info" style="margin-bottom:14px;">
        <div><strong>教务手工补选：</strong>适用于重修、转专业等特殊调剂。</div>
        <div style="display:flex;gap:8px;align-items:center;">
          <input type="text" id="force-student-id" placeholder="学生学号（如 S007）" style="padding:6px 10px;border-radius:6px;border:1px solid var(--border-strong);background:var(--surface);color:var(--text);">
          <button type="button" class="btn btn-primary btn-sm" id="btn-force-enroll">手工补选</button>
        </div>
      </div>
      ${students.length ? `
        <div class="table-wrap">
          <table>
            <thead><tr><th>学号</th><th>姓名</th><th>专业 / 年级</th><th>选课时间</th><th>操作</th></tr></thead>
            <tbody>
              ${students.map((s) => `<tr><td>${esc(s.studentId)}</td><td><strong>${esc(s.name)}</strong></td><td>${esc(s.major || s.department)} ${s.grade ? s.grade + '级' : ''}</td><td>${fmtTime(s.enrolledAt)}</td><td><button type="button" class="btn btn-xs btn-danger-soft" data-force-drop="${esc(s.enrollmentId)}">手工退课</button></td></tr>`).join('')}
            </tbody>
          </table>
        </div>` : '<div class="empty-state">当前暂无选课学生。</div>'}
    `, {
      wide: true,
      onOpen: (body) => {
        $('#btn-force-enroll', body).addEventListener('click', async () => {
          const sid = $('#force-student-id', body).value.trim();
          if (!sid) { toast('请输入学生学号', 'warning'); return; }
          try {
            await api('/admin/enrollments', { method: 'POST', body: { studentId: sid, courseId } });
            toast(`已为学生 ${sid} 手工补选成功`, 'success');
            await openAdminRosterModal(courseId);
            await loadAdminCourses();
          } catch (err) { toast(err.message, 'error'); }
        });
        body.addEventListener('click', async (e) => {
          const btn = e.target.closest('[data-force-drop]');
          if (!btn || null === await askAction('确定执行教务手工退课吗？')) return;
          try {
            await api(`/admin/enrollments/${encodeURIComponent(btn.dataset.forceDrop)}`, { method: 'DELETE' });
            toast('已完成手工退课', 'info');
            await openAdminRosterModal(courseId);
            await loadAdminCourses();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  async function loadAdminUsers() {
    const f = state.adminUserFilter;
    const qs = new URLSearchParams();
    if (f.role) qs.set('role', f.role);
    if (f.status) qs.set('status', f.status);
    if (f.q) qs.set('q', f.q);
    const data = await api(`/admin/users?${qs.toString()}`);
    const items = data.items || [];

    $('#main-content').innerHTML = `
      <div class="toolbar">
        <input type="search" class="search-input" id="adm-u-q" value="${esc(f.q)}" placeholder="按学工号、用户名、姓名或专业搜索…">
        <select id="adm-u-role"><option value="">全部角色</option><option value="STUDENT" ${f.role === 'STUDENT' ? 'selected' : ''}>学生</option><option value="TEACHER" ${f.role === 'TEACHER' ? 'selected' : ''}>教师</option><option value="ADMIN" ${f.role === 'ADMIN' ? 'selected' : ''}>管理员</option></select>
        <select id="adm-u-status"><option value="">全部状态</option><option value="ACTIVE" ${f.status === 'ACTIVE' ? 'selected' : ''}>正常</option><option value="DISABLED" ${f.status === 'DISABLED' ? 'selected' : ''}>已禁用</option></select>
        <button type="button" class="btn btn-outline" id="adm-u-search">查询</button>
        <button type="button" class="btn btn-accent" id="adm-u-import">批量导入账号 (CSV)</button>
        <button type="button" class="btn btn-primary" id="adm-u-add">+ 新增账号</button>
      </div>
      <div class="table-wrap">
        <table>
          <thead><tr><th>学工号</th><th>用户名</th><th>姓名</th><th>角色</th><th>院系 / 专业 / 年级</th><th>状态</th><th>操作</th></tr></thead>
          <tbody>
            ${items.map((u) => `
              <tr>
                <td><span class="tag tag-neutral">${esc(u.id)}</span></td>
                <td>${esc(u.username)}</td>
                <td><strong>${esc(u.name)}</strong></td>
                <td><span class="tag tag-primary">${esc(ROLE_LABEL[u.role] || u.role)}</span></td>
                <td>${esc(u.department || '-')}${u.major ? ' · ' + esc(u.major) : ''}${u.role === 'STUDENT' && u.grade ? `（${u.grade}级）` : ''}</td>
                <td><span class="tag ${u.status === 'ACTIVE' ? 'tag-success' : 'tag-danger'}">${u.status === 'ACTIVE' ? '正常' : '已禁用'}</span></td>
                <td>
                  <button type="button" class="btn btn-xs btn-outline" data-au-edit="${esc(u.id)}">编辑</button>
                  <button type="button" class="btn btn-xs ${u.status === 'ACTIVE' ? 'btn-danger-soft' : 'btn-accent'}" data-au-toggle="${esc(u.id)}" ${u.id === state.session.user.id ? 'disabled title="当前账号正在使用"' : ''} data-next="${u.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'}">${u.status === 'ACTIVE' ? '禁用' : '启用'}</button>
                </td>
              </tr>`).join('')}
          </tbody>
        </table>
      </div>
    `;

    const applyU = () => { state.adminUserFilter.q = $('#adm-u-q').value.trim(); state.adminUserFilter.role = $('#adm-u-role').value; state.adminUserFilter.status = $('#adm-u-status').value; loadAdminUsers(); };
    $('#adm-u-search').addEventListener('click', applyU);
    $('#adm-u-role').addEventListener('change', applyU);
    $('#adm-u-status').addEventListener('change', applyU);
    $('#adm-u-add').addEventListener('click', () => openAdminUserModal(null));
    $('#adm-u-import').addEventListener('click', () => openCsvImportModal('users'));
    $('#main-content').onclick = async (e) => {
      const eb = e.target.closest('[data-au-edit]');
      if (eb) { openAdminUserModal(items.find((x) => x.id === eb.dataset.auEdit),data.activeAdminCount); return; }
      const tb = e.target.closest('[data-au-toggle]');
      if (tb) {
        try { await api(`/admin/users/${encodeURIComponent(tb.dataset.auToggle)}/status`, { method: 'PATCH', body: { status: tb.dataset.next } }); toast('状态已更新', 'success'); await loadAdminUsers(); }
        catch (err) { toast(err.message, 'error'); }
      }
    };
  }

  function openAdminUserModal(u, activeAdmins) {
    const isEdit = !!u;
    openModal(isEdit ? `编辑账号 · ${u.id}` : '新增用户账号', `
      <form id="adm-u-form" class="form-grid">
        <div class="field"><label>学号 / 工号</label><input name="id" value="${esc(u ? u.id : '')}" ${isEdit ? 'readonly' : 'required'}></div>
        <div class="field"><label>登录用户名</label><input name="username" value="${esc(u ? u.username : '')}" ${isEdit ? 'readonly' : 'required'}></div>
        <div class="field"><label>真实姓名</label><input name="name" required value="${esc(u ? u.name : '')}"></div>
        <div class="field"><label>角色</label><select name="role" ${u?.role === 'ADMIN' && activeAdmins === 1 ? 'disabled' : ''}><option value="STUDENT" ${!u || u.role === 'STUDENT' ? 'selected' : ''}>学生</option><option value="TEACHER" ${u && u.role === 'TEACHER' ? 'selected' : ''}>教师</option>${isEdit ? `<option value="ADMIN" ${u.role === 'ADMIN' ? 'selected' : ''}>管理员</option>` : ''}</select></div>
        <div class="field"><label>所属院系</label><input name="department" value="${esc(u ? u.department : '计算机学院')}"></div>
        <div class="field"><label>入学年级</label><input type="number" name="grade" required min="1900" max="${Math.max(entryYear(),u?.grade || 0)}" value="${u?.grade || entryYear()}"></div>
        <div class="field"><label>专业</label><input name="major" value="${esc(u ? u.major : '计算机科学与技术')}"></div>
        <div class="field"><label>${isEdit ? '重置密码（可选）' : '初始密码'}</label><input type="password" name="password" minlength="${passwordMin}" maxlength="64" ${isEdit ? '' : 'required'}></div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="adm-u-save">保存</button>',
      onOpen: (body, footer) => {
        const form = $('#adm-u-form', body);
        const updateGradeField = () => {
          const student = form.elements.role.value === 'STUDENT';
          form.elements.grade.disabled = !student;
          form.elements.grade.closest('.field').classList.toggle('hidden', !student);
        };
        form.elements.role.addEventListener('change', updateGradeField);
        updateGradeField();
        $('#adm-u-save', footer).addEventListener('click', async () => {
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          const grade = Number(fd.get('grade') || 0);
          try {
            if (isEdit) {
              await api(`/admin/users/${encodeURIComponent(u.id)}`, {
                method: 'PUT',
                body: { name: fd.get('name').trim(), role: fd.get('role') || u.role, status: u.status, department: fd.get('department').trim(), grade, major: fd.get('major').trim(), resetPassword: fd.get('password') }
              });
            } else {
              await api('/admin/users', {
                method: 'POST',
                body: { id: fd.get('id').trim(), username: fd.get('username').trim(), name: fd.get('name').trim(), role: fd.get('role'), department: fd.get('department').trim(), grade, major: fd.get('major').trim(), password: fd.get('password') }
              });
            }
            closeModal();
            toast(isEdit ? '账号已更新' : '账号创建成功', 'success');
            await loadAdminUsers();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  function parseCsv(input) {
    const records = [];
    let row = [], value = '', quoted = false;
    const src = input.replace(/^\uFEFF/, '');
    for (let i=0; i<src.length; i++) {
      const c = src[i];
      if (c === '"') {
        if (quoted && src[i+1] === '"') { value += '"'; i++; }
        else quoted = !quoted;
      } else if (!quoted && c === ',') { row.push(value.trim()); value = ''; }
      else if (!quoted && (c === '\n' || c === '\r')) {
        if (c === '\r' && src[i+1] === '\n') i++;
        row.push(value.trim());
        if (row.some(Boolean)) records.push(row);
        row = []; value = '';
      } else value += c;
    }
    if (quoted) throw new Error('CSV 引号未闭合');
    row.push(value.trim());
    if (row.some(Boolean)) records.push(row);
    return records;
  }

  function openCsvImportModal(type) {
    const isUsers = type === 'users';
    const sample = isUsers
      ? 'id,username,name,role,department,grade,major,password\nS020,student20,吴新宇,STUDENT,计算机学院,2024,计算机科学与技术,'
      : 'id,name,courseGroup,teacherId,credits,capacity,minStudents,category,day,startPeriod,endPeriod,location,description\nX020,分布式系统专题,X-DIST,T002,3,40,8,专业选修,6,7,8,教三 306,分布式一致性与容错架构';

    openModal(isUsers ? 'CSV 批量导入账号' : 'CSV 批量导入课程', `
      <div class="form-stack">
        <div class="field"><label>选择本地 .csv 文件（可选）</label><input type="file" id="csv-file-input" accept=".csv,text/csv"></div>
        ${isUsers ? `<p>请在最后一列为每人填写独立密码（${passwordMin}–64 位）。缺少密码的行会跳过。</p>` : ''}
        <div class="field"><label>CSV 文本内容</label><textarea id="csv-text" rows="7" style="font-family:monospace;font-size:12.5px;">${esc(sample)}</textarea></div>
      </div>
    `, {
      wide: true,
      footerHtml: '<button type="button" class="btn btn-primary" id="csv-run-btn">开始导入</button>',
      onOpen: (body, footer) => {
        $('#csv-file-input', body).addEventListener('change', (e) => {
          const file = e.target.files[0];
          if (!file) return;
          const reader = new FileReader();
          reader.onload = () => { $('#csv-text', body).value = reader.result; };
          reader.readAsText(file, 'UTF-8');
        });
        $('#csv-run-btn', footer).addEventListener('click', async () => {
          let rows;
          try {
            const [headers,...records] = parseCsv($('#csv-text', body).value);
            if (!headers || !records.length) throw new Error('请至少包含表头和一行数据');
            if (new Set(headers).size !== headers.length || headers.some(h => !h)) throw new Error('CSV 表头重复或为空');
            rows = records.map((fields,i) => {
              if (fields.length !== headers.length) throw new Error('第 ' + (i+2) + ' 行列数与表头不符');
              return Object.fromEntries(headers.map((h,j)=>[h,fields[j]]));
            });
          } catch (err) { toast(err.message, 'error'); return; }
          try {
            const res = await api(isUsers ? '/admin/user-imports' : '/admin/course-imports', { method: 'POST', body: { rows } });
            closeModal();
            toast(`导入完成：成功 ${res.created} 条，跳过 ${res.skipped} 条`, 'success');
            if (isUsers) await loadAdminUsers(); else await loadAdminCourses();
            if (res.errors?.length) openModal('导入结果', '<p>成功 ' + res.created + ' 条，跳过 ' + res.skipped +
              ' 条。</p><ul>' + res.errors.map(msg => '<li>' + esc(msg) + '</li>').join('') + '</ul>');
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  async function loadAdminRequests() {
    const data = await api(`/admin/capacity-requests?status=${encodeURIComponent(state.adminReqStatus)}`);
    const items = data.items || [];
    const tag = (s) => s === 'APPROVED' ? '<span class="tag tag-success">已通过</span>' : s === 'REJECTED' ? '<span class="tag tag-danger">已驳回</span>' : '<span class="tag tag-warning">待审批</span>';

    $('#main-content').innerHTML = `
      <div class="toolbar">
        <select id="adm-req-status">
          <option value="" ${!state.adminReqStatus ? 'selected' : ''}>全部状态</option>
          <option value="PENDING" ${state.adminReqStatus === 'PENDING' ? 'selected' : ''}>待审批</option>
          <option value="APPROVED" ${state.adminReqStatus === 'APPROVED' ? 'selected' : ''}>已通过</option>
          <option value="REJECTED" ${state.adminReqStatus === 'REJECTED' ? 'selected' : ''}>已驳回</option>
        </select>
      </div>
      ${items.length ? `
        <div class="table-wrap">
          <table>
            <thead><tr><th>课程 / 申请人</th><th>容量调整</th><th>新教室</th><th>理由</th><th>状态</th><th>操作</th></tr></thead>
            <tbody>
              ${items.map((r) => `
                <tr>
                  <td><strong>${esc(r.courseId)} ${esc(r.courseName)}</strong><div class="muted" style="font-size:12px;">${esc(r.teacherName)} · ${fmtTime(r.createdAt)}</div></td>
                  <td>${r.currentCapacity} → <strong>${r.requestedCapacity}</strong></td>
                  <td>${esc(r.requestedLocation || '不变')}</td>
                  <td>${esc(r.reason)}</td>
                  <td>${tag(r.status)}${r.adminNote ? `<div class="muted" style="font-size:11.5px;">${esc(r.adminNote)}</div>` : ''}</td>
                  <td>${r.status === 'PENDING' ? `<button type="button" class="btn btn-xs btn-primary" data-req-act="APPROVED" data-id="${esc(r.id)}">${r.currentCapacity === r.requestedCapacity ? '批准换教室' : '通过并扩容'}</button> <button type="button" class="btn btn-xs btn-danger-soft" data-req-act="REJECTED" data-id="${esc(r.id)}">驳回</button>` : '<span class="muted">已处理</span>'}</td>
                </tr>`).join('')}
            </tbody>
          </table>
        </div>` : '<div class="card"><div class="empty-state">暂无符合条件的扩容或换教室申请。</div></div>'}
    `;

    $('#adm-req-status').addEventListener('change', (e) => { state.adminReqStatus = e.target.value; loadAdminRequests(); });
    $('#main-content').onclick = async (e) => {
      const btn = e.target.closest('[data-req-act]');
      if (!btn) return;
      const decision = btn.dataset.reqAct;
      const row = items.find(r => r.id === btn.dataset.id);
      const approval = decision === 'APPROVED';
      const roomOnly = row.currentCapacity === row.requestedCapacity;
      const approvalLabel = roomOnly ? '确认更换教室' : '确认通过并扩容';
      const note = await askAction(row.courseName + '（' + row.courseId + '） · ' + row.currentCapacity + ' → ' + row.requestedCapacity + ' 人' +
          (row.requestedLocation ? ' · ' + row.requestedLocation : ''), approval ? approvalLabel : '确认驳回', approval ? 'optional' : 'required');
      if (note === null) return;
      try {
        await api(`/admin/capacity-requests/${encodeURIComponent(btn.dataset.id)}`, { method: 'PATCH', body: { decision, adminNote: note } });
        const result = roomOnly ? '教室已更新为 ' + row.requestedLocation : '扩容已通过，课程容量已更新';
        toast(approval ? result : '已驳回申请', 'success');
        await loadAdminRequests();
        state.adminStats = await api('/admin/stats');
        renderTabs();
      } catch (err) { toast(err.message, 'error'); }
    };
  }

  async function loadAdminBatches() {
    const [term, batchRes] = await Promise.all([api('/admin/term'), api('/admin/batches')]);
    const batches = batchRes.items || [];
    $('#main-content').innerHTML = `
      <div class="card" style="margin-bottom:20px;">
        <div class="card-head"><h2>全局学期与学分上限设置</h2></div>
        <form id="adm-term-form" class="form-grid">
          <div class="field"><label>学期名称</label><input name="name" required value="${esc(term.name)}"></div>
          <div class="field"><label>教学周数</label><input type="number" name="weeks" required min="1" max="30" value="${term.weeks}"></div>
        <div class="field"><label>单学期学分上限</label><input type="number" name="creditLimit" required min="1" max="60" value="${term.creditLimit}"></div>
          <div class="field"><label>全局选课开始时间（北京时间）</label><input type="datetime-local" name="selectionStart" required value="${toDatetimeLocal(term.selectionStart)}"></div>
          <div class="field"><label>全局选课结束时间（北京时间）</label><input type="datetime-local" name="selectionEnd" required value="${toDatetimeLocal(term.selectionEnd)}"></div>
          <div class="field" style="justify-content:flex-end;"><button type="submit" class="btn btn-primary">保存学期配置</button></div>
        </form>
      </div>
      <div class="card">
        <div class="card-head"><h2>分年级 / 分批次选课时间窗（${batches.length}）</h2><button type="button" class="btn btn-primary btn-sm" id="adm-batch-add">+ 新增批次</button></div>
        ${batches.length ? `
          <div class="table-wrap">
            <table>
              <thead><tr><th>批次名称</th><th>适用年级</th><th>适用专业</th><th>开放时间</th><th>截止时间</th><th>操作</th></tr></thead>
              <tbody>
                ${batches.map((b) => `<tr><td><strong>${esc(b.name)}</strong></td><td>${b.targetGrade ? `${b.targetGrade} 级` : '全校各年级'}</td><td>${esc(b.targetMajor || '全部专业')}</td><td>${fmtTime(b.startTime)}</td><td>${fmtTime(b.endTime)}</td><td><button type="button" class="btn btn-xs btn-outline" data-b-edit="${esc(b.id)}">编辑</button> <button type="button" class="btn btn-xs btn-danger-soft" data-b-del="${esc(b.id)}">删除</button></td></tr>`).join('')}
              </tbody>
            </table>
          </div>` : '<div class="empty-state">暂无分批次配置。</div>'}
      </div>
    `;

    $('#adm-term-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const fd = new FormData(e.target);
      try {
        await api('/admin/term', { method: 'PUT', body: { name: fd.get('name').trim(), weeks: Number(fd.get('weeks')), creditLimit: Number(fd.get('creditLimit')), selectionStart: campusMillis(fd.get('selectionStart')), selectionEnd: campusMillis(fd.get('selectionEnd')) } });
        toast('全局学期设置已保存', 'success');
        await loadAdminBatches();
      } catch (err) { toast(err.message, 'error'); }
    });
    $('#adm-batch-add').addEventListener('click', () => openBatchModal(null, term));
    $('#main-content').onclick = async (e) => {
      const eb = e.target.closest('[data-b-edit]');
      if (eb) { openBatchModal(batches.find((x) => x.id === eb.dataset.bEdit), term); return; }
      const db = e.target.closest('[data-b-del]');
      if (db && null !== await askAction('确定删除该选课批次吗？')) {
        try { await api(`/admin/batches/${encodeURIComponent(db.dataset.bDel)}`, { method: 'DELETE' }); toast('已删除', 'info'); await loadAdminBatches(); }
        catch (err) { toast(err.message, 'error'); }
      }
    };
  }

  function openBatchModal(b, term) {
    const isEdit = !!b;
    const now = campusNow();
    const newest = entryYear(term);
    const choices = [newest, newest - 1, newest - 2, newest - 3, 0];
    openModal(isEdit ? '编辑选课批次' : '新增选课批次', `
      <form id="batch-form" class="form-grid">
        <div class="field full"><label>批次名称</label><input name="name" required value="${esc(b ? b.name : '')}"></div>
        <div class="field"><label>目标年级</label><select name="targetGrade" required>
          ${b && !choices.includes(b.targetGrade) ? '<option selected disabled value="">原年级已不在校，请重新选择</option>' : ''}
          ${choices.map(year => `<option value="${year}" ${year === (b?.targetGrade ?? newest) ? 'selected' : ''}>${year ? year + ' 级' : '全校各年级'}</option>`).join('')}
        </select></div>
        <div class="field"><label>目标专业（可选）</label><input name="targetMajor" value="${esc(b ? b.targetMajor : '')}"></div>
        <div class="field"><label>开放时间（北京时间）</label><input type="datetime-local" name="startTime" required value="${toDatetimeLocal(b ? b.startTime : now)}"></div>
        <div class="field"><label>截止时间（北京时间）</label><input type="datetime-local" name="endTime" required value="${toDatetimeLocal(b ? b.endTime : now + 7 * 86400000)}"></div>
      </form>
    `, {
      footerHtml: '<button type="button" class="btn btn-primary" id="batch-save">保存</button>',
      onOpen: (body, footer) => {
        $('#batch-save', footer).addEventListener('click', async () => {
          const form = $('#batch-form', body);
          if (!form.reportValidity()) return;
          const fd = new FormData(form);
          const payload = { name: fd.get('name').trim(), targetGrade: Number(fd.get('targetGrade') || 0), targetMajor: fd.get('targetMajor').trim(), startTime: campusMillis(fd.get('startTime')), endTime: campusMillis(fd.get('endTime')) };
          try {
            if (isEdit) await api(`/admin/batches/${encodeURIComponent(b.id)}`, { method: 'PUT', body: payload });
            else await api('/admin/batches', { method: 'POST', body: payload });
            closeModal();
            toast('选课批次已保存', 'success');
            await loadAdminBatches();
          } catch (err) { toast(err.message, 'error'); }
        });
      }
    });
  }

  async function loadAdminLogs() {
    const f = state.adminLogFilter;
    const qs = new URLSearchParams({ limit: '100' });
    if (f.operator) qs.set('operator', f.operator);
    if (f.action) qs.set('action', f.action);
    if (f.result) qs.set('result', f.result);
    const data = await api(`/admin/logs?${qs.toString()}`);
    const items = data.items || [];
    $('#main-content').innerHTML = `
      <form class="toolbar" id="log-filters">
        <input type="search" class="search-input" id="log-op" value="${esc(f.operator)}" aria-label="按操作人筛选" placeholder="姓名、学工号或未登录访客">
        <input type="text" id="log-act" value="${esc(f.action)}" aria-label="按操作或课程筛选" placeholder="操作、课程编号或地址">
        <select id="log-res" aria-label="操作结果"><option value="">全部结果</option><option value="SUCCESS" ${f.result === 'SUCCESS' ? 'selected' : ''}>成功</option><option value="FAILED" ${f.result === 'FAILED' ? 'selected' : ''}>失败</option><option value="DENIED" ${f.result === 'DENIED' ? 'selected' : ''}>访问被拦截</option></select>
        <button type="submit" class="btn btn-primary" id="log-search">查询日志</button>
      </form>
      <div class="table-wrap">
        <table class="operation-log">
          <thead><tr><th>北京时间</th><th>操作人</th><th>操作类型</th><th>请求</th><th>IP / 耗时</th><th>结果与详情</th></tr></thead>
          <tbody>
            ${items.map((l) => `<tr>
              <td>${fmtLogTime(l.createdAt).replace(' ', ' <br>')}</td>
              <td><strong>${esc(l.operatorName || l.operatorId)}</strong>${l.operatorRole === 'GUEST' ? '' : ` <br><span class="muted">${esc(l.operatorId)}</span>`}</td>
              <td>${esc(l.action)}</td>
              <td><code>${esc(l.httpMethod)} ${esc(l.requestUri)}</code></td>
              <td>${esc(l.clientIp)} <br><span class="muted">${l.durationMs}ms</span></td>
              <td><span class="tag ${l.statusCode < 400 ? 'tag-success' : 'tag-danger'}">${l.statusCode}</span> ${l.detail === l.action ? '' : esc(l.detail)}</td>
            </tr>`).join('')}
            ${items.length ? '' : '<tr><td colspan="6" class="empty-state">暂无符合条件的操作记录。</td></tr>'}
          </tbody>
        </table>
      </div>
    `;
    $('#log-filters').addEventListener('submit', (event) => {
      event.preventDefault();
      state.adminLogFilter = {
        operator: $('#log-op').value.trim(), action: $('#log-act').value.trim(), result: $('#log-res').value
      };
      loadCurrentTab();
    });
  }

  document.addEventListener('DOMContentLoaded', bootstrap);
})();
