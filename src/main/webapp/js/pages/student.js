import { loadCurrentTab, navigate, renderTabs } from '../navigation.js';
import { refreshNotifications } from './notifications.js';
import { loadStudentCatalog } from './student-catalog.js';
import { conflictHint, draftButton, enrollCourse, saveDraft, saveWatch, watchButton } from './student-drafts.js';
import { renderSelectedDrawer, renderStudentCreditStrip, selectionWindowAttributes, trackSelectionWindow } from './student-summary.js';
import { api } from '../shared/api.js';
import { defaultFilter, state } from '../shared/state.js';
import { fmtTime } from '../shared/time.js';
import { exportSchedule, renderTimetableGrid } from '../shared/timetable-view.js';
import { build as buildTimetable, slot as fmtSlot } from '../shared/timetable.js';
import { $, askAction, esc, renderPage, toast, withSubmitOverlay } from '../shared/ui.js';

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
  const enrolledCourses = items.map((e) => e.course);
  const model = buildTimetable(enrolledCourses, state.showDraftOverlay ? draftCourses : []);
  const page = renderPage(`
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
  `);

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
  page.onclick = async (e) => {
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
  const page = renderPage(`<section class="card plan-document">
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
      : '<p class="empty-state">尚无学期成绩记录。</p>'}</section>`);
  page.onclick = e => {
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

  const page = renderPage(`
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
                  <td>${draftButton(c,true)}${conflictHint(c)}</td>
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
  `);

  page.onclick = async (e) => {
    const t = e.target.closest('button');
    if (!t) return;
    try {
      if (t.dataset.wlLeave) { await api(`/waitlist/${encodeURIComponent(t.dataset.wlLeave)}`, { method: 'DELETE' }); toast('已退出候补', 'info'); await loadStudentWishlist(); }
      else if (t.dataset.wlDraft) {
        const id = t.dataset.wlDraft;
        if (await saveDraft(id,t.dataset.indraft !== 'true',favs.find(c=>c.id===id))) await loadStudentWishlist();
      } else if (t.dataset.wlWatch) {
        await saveWatch(t.dataset.wlWatch,t.dataset.watch !== 'true');
        await loadStudentWishlist();
      }
      else if (t.dataset.wlEnroll) {
        if (await enrollCourse(favs.find(c=>c.id===t.dataset.wlEnroll))) await loadStudentWishlist();
      } else if (t.dataset.wlUnfav) {
        const c = favs.find(item=>item.id===t.dataset.wlUnfav);
        if ((c.inDraft || c.watchSeat) && null === await askAction(`移除《${c.name}》${c.id} 的收藏也会${[c.inDraft && '移出预选',c.watchSeat && '关闭余量提醒'].filter(Boolean).join('、')}。`,'移除收藏')) return;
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

export const studentPages = [
  { id:'stu-catalog', label:'选课大厅', load:loadStudentCatalog },
  { id:'stu-schedule', label:'已选课程与课表', load:loadStudentSchedule },
  { id:'stu-plan', label:'我的培养方案', load:loadStudentPlan },
  { id:'stu-wishlist', label:'收藏与候补', load:loadStudentWishlist }
];
