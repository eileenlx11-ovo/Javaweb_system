import { endNavigation, installNavigation, loadCurrentTab, navigate, renderTabs, startNavigation } from './js/navigation.js';
import { adminPages } from './js/pages/admin.js';
import { openNotificationsModal, refreshNotifications } from './js/pages/notifications.js';
import { loadPublicPortal } from './js/pages/portal.js';
import { openDrawer, renderSelectedDrawer } from './js/pages/student-summary.js';
import { studentPages } from './js/pages/student.js';
import { teacherPages } from './js/pages/teacher.js';
import { api, passwordMin } from './js/shared/api.js';
import { ROLE_LABEL, defaultFilter, state } from './js/shared/state.js';
import { $, askAction, closeDrawer, closeModal, openModal, toast, withSubmitOverlay } from './js/shared/ui.js';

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
  endNavigation();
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

  Object.assign(state, {adminCourseQ:'', adminUserFilter:{role:'',status:'',q:''}, adminReqStatus:'',
    adminLogFilter:{operator:'',action:'',result:''}, stuViewMode:'accordion'});
  startNavigation();
  renderTabs();
  window.scrollTo(0,0);
  refreshNotifications();
  if (state.notifTimer) clearInterval(state.notifTimer);
  state.notifTimer = setInterval(refreshNotifications, 25000);
  loadCurrentTab();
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

  installNavigation({ STUDENT:studentPages, TEACHER:teacherPages, ADMIN:adminPages }, showLogin);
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

document.addEventListener('DOMContentLoaded', bootstrap);
