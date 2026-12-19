import { defaultFilter, state } from './shared/state.js';
import { $, closeDrawer, closeModal, esc, textNode, toast } from './shared/ui.js';

// URL 只记录当前栏目。浏览器的每条历史记录独立保存视图选项，不存登录凭据或课程数据。
let pages;
let onExpired;
let sessionMarker;
let restoringRevision;

export function installNavigation(roles, expired) {
  pages = roles;
  onExpired = expired;
  history.scrollRestoration = 'manual';
  window.addEventListener('popstate', restorePage);
  $('#page-back').addEventListener('click', () => {
    if (history.state?.previousTab) history.back();
  });
  // 浏览器自身的后退、前进没有离开前回调，及时保存展开项与滚动位置。
  let pending = false;
  function queueSave() {
    if (pending || !state.session || restoringRevision === state.pageRevision) return;
    pending = true;
    const revision = state.pageRevision;
    requestAnimationFrame(() => {
      pending = false;
      if (revision === state.pageRevision) savePage();
    });
  }
  for (const type of ['scrollend', 'toggle', 'click', 'change']) {
    document.addEventListener(type, queueSave, {capture:true, passive:true});
  }
}

function currentTabs() {
  return pages[state.session.user.role];
}

function requestedTab() {
  return currentTabs().find(tab => tab.id === location.hash.slice(1)) || currentTabs()[0];
}

export function startNavigation() {
  sessionMarker = performance.timeOrigin + performance.now();
  state.tab = requestedTab().id;
  history.replaceState({sessionMarker}, '', '#' + state.tab);
}

export function endNavigation() {
  sessionMarker = null;
  state.pageRevision++;
  history.replaceState(null, '', location.pathname + location.search);
}

function savePage() {
  if (!state.session || restoringRevision === state.pageRevision || history.state?.sessionMarker !== sessionMarker) return;
  history.replaceState({sessionMarker, previousTab:history.state.previousTab, view:capturePage()}, '');
}

export function navigate(tab, filter) {
  if (!state.session || (tab === state.tab && !filter) || !currentTabs().some(t => t.id === tab)) return;
  $('#toast-container').replaceChildren();
  savePage();
  const previousTab = state.tab;
  state.tab = tab;
  if (filter) {
    if (previousTab !== tab && filter.q) state.stuViewMode = 'accordion';
    state.stuFilter = {...filter};
    state.expandedGroups.clear();
  }
  history.pushState({sessionMarker,previousTab}, '', '#' + tab);
  renderTabs();
  window.scrollTo(0,0);
  return loadCurrentTab();
}

async function restorePage(event) {
  if (!state.session) return;
  if ($('#action-dialog').open) $('#action-dialog').close();
  closeModal();
  closeDrawer();
  state.tab = requestedTab().id;
  const entry = event.state?.sessionMarker === sessionMarker ? event.state : null;
  if (!entry) history.replaceState({sessionMarker}, '', '#' + state.tab);
  const previous = entry?.view;
  if (previous) {
    Object.assign(state, {stuFilter:previous.filter, expandedGroups:new Set(previous.groups),
      stuViewMode:previous.view, showDraftOverlay:previous.drafts, adminCourseQ:previous.adminCourseQ,
      adminUserFilter:previous.adminUserFilter, adminReqStatus:previous.adminReqStatus,
      adminLogFilter:previous.adminLogFilter});
  }
  restoringRevision = state.pageRevision + 1;
  renderTabs();
  const load = loadCurrentTab();
  const revision = state.pageRevision;
  try {
    await load;
    if (!state.session || revision !== state.pageRevision) return;
    document.querySelectorAll('.plan-module').forEach((el,i) => el.open = !!previous?.modules[i]);
    document.querySelectorAll('#main-content .timetable-wrap,#main-content .table-wrap').forEach((el,i) => {
      el.scrollLeft = previous?.scrolls[i] || 0;
    });
    window.scrollTo(0,previous?.y || 0);
  } finally {
    if (revision === state.pageRevision) restoringRevision = null;
  }
}

export function exitReplacement() {
  state.stuFilter = defaultFilter();
  if (history.state?.previousTab === 'stu-schedule') history.back();
  else navigate('stu-schedule');
}


function capturePage() {
  const modules = [...document.querySelectorAll('.plan-module')];
  return {
    y:window.scrollY, modules:modules.map(m => m.open),
    scrolls:[...document.querySelectorAll('#main-content .timetable-wrap,#main-content .table-wrap')].map(t=>t.scrollLeft),
    filter:{...state.stuFilter}, groups:[...state.expandedGroups], view:state.stuViewMode, drafts:state.showDraftOverlay,
    adminCourseQ:state.adminCourseQ, adminUserFilter:{...state.adminUserFilter}, adminReqStatus:state.adminReqStatus,
    adminLogFilter:{...state.adminLogFilter}
  };
}

export function renderTabs() {
  if (!state.session) return;
  const tabs = currentTabs();
  $('#drawer-handle').classList.toggle('hidden',state.session.user.role !== 'STUDENT' || state.tab === 'stu-schedule' || !state.stuEnrollments);
  const prev = tabs.find(t=> t.id === history.state?.previousTab);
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

export async function loadCurrentTab() {
  state.pageRevision++;
  const main = $('#main-content');
  if (state.tab !== 'stu-catalog' && state.stuFilter.replacement) state.stuFilter=defaultFilter();
  main.replaceChildren(textNode('div', 'empty-state', '正在加载数据…'));
  try {
    const tab = currentTabs().find(t => t.id === state.tab);
    await tab.load();
  } catch (err) {
    if (err.name === 'AbortError') return;
    if (err.status === 401) { toast('登录状态已失效，请重新登录', 'warning'); onExpired(); return; }
    const card = document.createElement('div');
    card.className = 'card';
    card.append(textNode('div', 'empty-state', err.message));
    main.replaceChildren(card);
  }
}
