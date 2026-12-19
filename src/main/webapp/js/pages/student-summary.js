import { loadCurrentTab, navigate } from '../navigation.js';
import { conflictHint } from './student-drafts.js';
import { defaultFilter, state } from '../shared/state.js';
import { campusNow, fmtCountdown } from '../shared/time.js';
import { slot as fmtSlot } from '../shared/timetable.js';
import { $, esc } from '../shared/ui.js';

export function openDrawer() {
  renderSelectedDrawer();
  $('#app-view').inert = true;
  $('#drawer-backdrop').classList.remove('hidden');
  $('#selected-drawer').classList.add('open');
  $('#selected-drawer').inert = false;
  $('#drawer-handle').setAttribute('aria-expanded','true');
  $('#drawer-close').focus({preventScroll:true});
}

export function selectionWindowAttributes(summary) {
  return summary.selectionOpen ? '' : 'disabled title="' + esc(summary.closedReason || '本批次未开放') + '"';
}

export function renderSelectedDrawer() {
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
      <div class="notif-item" style="background:var(--row-draft);border-color:var(--row-draft-border);">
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
export function renderStudentCreditStrip() {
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
export function trackSelectionWindow(summary) {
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
