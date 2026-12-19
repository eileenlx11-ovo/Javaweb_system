import { api } from '../shared/api.js';
import { exportRosterCsv } from '../shared/csv.js';
import { state } from '../shared/state.js';
import { fmtTime } from '../shared/time.js';
import { exportSchedule, renderTimetableGrid } from '../shared/timetable-view.js';
import { build as buildTimetable, slot as fmtSlot } from '../shared/timetable.js';
import { $, closeModal, esc, openModal, renderPage, toast } from '../shared/ui.js';

async function loadTeacherCourses() {
  const data = await api('/teacher/courses');
  state.teacherData = data;
  if (data.term) $('#topbar-term').textContent = data.term.name;
  const { items, stats, capacityRequests = [] } = data;
  const pendingReq = capacityRequests.filter((r) => r.status === 'PENDING').length;

  const page = renderPage(`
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
  `);

  page.onclick = async (e) => {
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
        exportRosterCsv(data.course, students);
      });
      $('#btn-print-signin', body).addEventListener('click', async event => {
        const button = event.currentTarget;
        button.disabled = true;
        try {
          const { downloadRoster } = await import('../shared/pdf-export.js');
          await downloadRoster(data.course, students);
        } catch (error) { toast(error.message || '点名册下载失败，请重试', 'error'); }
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

async function loadTeacherTimetable() {
  state.teacherData = await api('/teacher/courses');
  const model = buildTimetable(state.teacherData.items || []);
  const term = state.teacherData.term.name;
  renderPage(`
    <section class="card week-sheet">
      <div class="card-head">
        <h2>授课周课表<span class="schedule-term">${esc(term)}</span></h2>
        <button type="button" class="btn btn-outline btn-sm" id="teacher-print">下载课表 PDF</button>
      </div>
      ${renderTimetableGrid(model)}
    </section>`);
  $('#teacher-print').onclick = () => exportSchedule('授课课表',term,model);
}

async function loadTeacherRequests() {
  const data = await api('/teacher/courses');
  state.teacherData = data;
  const reqs = data.capacityRequests || [];
  const tag = (s) => s === 'APPROVED' ? '<span class="tag tag-success">已通过</span>' : s === 'REJECTED' ? '<span class="tag tag-danger">已驳回</span>' : '<span class="tag tag-warning">待审批</span>';
  renderPage(`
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
    </div>`);
}

export const teacherPages = [
  { id:'tea-courses', label:'我的授课', load:loadTeacherCourses },
  { id:'tea-timetable', label:'授课课表', load:loadTeacherTimetable },
  { id:'tea-requests', label:'申请记录', load:loadTeacherRequests }
];
