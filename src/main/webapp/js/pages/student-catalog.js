import { exitReplacement, loadCurrentTab, navigate, renderTabs } from '../navigation.js';
import { conflictHint, draftButton, enrollCourse, enrolledPeer, saveDraft, saveWatch, watchButton } from './student-drafts.js';
import { renderSelectedDrawer, renderStudentCreditStrip, trackSelectionWindow } from './student-summary.js';
import { api } from '../shared/api.js';
import { defaultFilter, state } from '../shared/state.js';
import { campusNow, fmtCountdown, fmtTime } from '../shared/time.js';
import { sameSubject, slot as fmtSlot } from '../shared/timetable.js';
import { $, askAction, closeModal, esc, openModal, renderPage, toast, withSubmitOverlay } from '../shared/ui.js';

export async function loadStudentCatalog() {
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

  const page = renderPage(`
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
        <span class="legend-item"><span class="legend-swatch swatch-draft"></span>预选 / 候补</span>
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
  `);

  $('#stu-search-btn').addEventListener('click', applyStuFilter);
  $('#stu-q').addEventListener('keydown', (e) => { if (e.key === 'Enter') applyStuFilter(); });
  $('#stu-category').addEventListener('change',applyStuFilter);
  $('#stu-state').addEventListener('change', applyStuFilter);
  $('#stu-hide-completed').addEventListener('change', applyStuFilter);
  $('#stu-reset-btn').onclick = () => changeFilter({...defaultFilter(),replacement:f.replacement,state:f.replacement ? 'available' : 'all'});
  const gotoSched = $('#btn-goto-schedule');
  if (gotoSched) gotoSched.addEventListener('click', () => navigate('stu-schedule'));
  page.onclick = handleStudentCatalogClick;
}

function renderAccordionGroups(groups, replacementId) {
  return `<div class="accordion-list">${groups.map((g) => {
    const reference = g.classes[0];
    const hasSelected = enrolledPeer(reference)?.course;
    const draft = state.stuEnrollments.draftCourses.find(c=>sameSubject(reference,c));
    const waiting = state.stuEnrollments.waitlists?.some(w=>sameSubject(reference,w.course));
    const hasDraftOrWait = draft || waiting;
    const stateCls = hasSelected ? 'state-selected' : hasDraftOrWait ? 'state-draft' : '';
    const expanded = state.expandedGroups.has(g.key);
    const draftStatus = waiting ? (draft ? '预选 · 候补中' : '候补中') : (draft ? '已预选' : '未选');
    const statusText = hasSelected ? '已选 '+hasSelected.id : g.completed ? '已修读'
      : draft ? draftStatus+' '+draft.id : draftStatus;
    const statusTagCls = hasSelected ? 'tag-success' : g.completed ? 'tag-neutral' : hasDraftOrWait ? 'tag-warning' : 'tag-primary';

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
    actions.push(draftButton(c),watchButton(c));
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
  const cardCls = ['course-card', c.selected ? 'is-selected' : '', !c.selected && c.inDraft ? 'is-draft' : '', c.completed ? 'is-completed' : ''].filter(Boolean).join(' ');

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
    } else if (act === 'toggle-draft') {
      if (await saveDraft(id,btn.dataset.indraft !== 'true')) await loadStudentCatalog();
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
