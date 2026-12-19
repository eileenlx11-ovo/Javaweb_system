import { loadCurrentTab, renderTabs } from '../navigation.js';
import { api, passwordMin } from '../shared/api.js';
import { parseCsv } from '../shared/csv.js';
import { ROLE_LABEL, state } from '../shared/state.js';
import { campusMillis, campusNow, entryYear, fmtLogTime, fmtTime, toDatetimeLocal } from '../shared/time.js';
import { slot as fmtSlot, weekdays as DAYS } from '../shared/timetable.js';
import { $, askAction, closeModal, esc, openModal, renderPage, toast } from '../shared/ui.js';

async function loadAdminOverview() {
  const data = await api('/admin/stats');
  state.adminStats = data;
  if (data.term) $('#topbar-term').textContent = data.term.name;
  renderTabs();
  const { overview, hotCourses = [], coldCourses = [], courseRates = [], recentLogs = [] } = data;

  renderPage(`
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
  `);
}

async function loadAdminCourses() {
  const data = await api(`/admin/courses?q=${encodeURIComponent(state.adminCourseQ)}`);
  state.adminCourses = data;
  const { items = [], teachers = [] } = data;

  const page = renderPage(`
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
  `);

  $('#adm-course-search').addEventListener('click', () => { state.adminCourseQ = $('#adm-course-q').value.trim(); loadAdminCourses(); });
  $('#adm-course-q').addEventListener('keydown', (e) => { if (e.key === 'Enter') { state.adminCourseQ = $('#adm-course-q').value.trim(); loadAdminCourses(); } });
  $('#adm-course-add').addEventListener('click', () => openAdminCourseModal(null, teachers));
  $('#adm-course-import').addEventListener('click', () => openCsvImportModal('courses'));
  page.onclick = async (e) => {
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

  const page = renderPage(`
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
  `);

  const applyU = () => { state.adminUserFilter.q = $('#adm-u-q').value.trim(); state.adminUserFilter.role = $('#adm-u-role').value; state.adminUserFilter.status = $('#adm-u-status').value; loadAdminUsers(); };
  $('#adm-u-search').addEventListener('click', applyU);
  $('#adm-u-role').addEventListener('change', applyU);
  $('#adm-u-status').addEventListener('change', applyU);
  $('#adm-u-add').addEventListener('click', () => openAdminUserModal(null));
  $('#adm-u-import').addEventListener('click', () => openCsvImportModal('users'));
  page.onclick = async (e) => {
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

  const page = renderPage(`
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
  `);

  $('#adm-req-status').addEventListener('change', (e) => { state.adminReqStatus = e.target.value; loadAdminRequests(); });
  page.onclick = async (e) => {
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
  const page = renderPage(`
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
  `);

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
  page.onclick = async (e) => {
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
  renderPage(`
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
  `);
  $('#log-filters').addEventListener('submit', (event) => {
    event.preventDefault();
    state.adminLogFilter = {
      operator: $('#log-op').value.trim(), action: $('#log-act').value.trim(), result: $('#log-res').value
    };
    loadCurrentTab();
  });
}

export const adminPages = [
  { id:'adm-overview', label:'教务概览', load:loadAdminOverview },
  { id:'adm-courses', label:'课程管理', load:loadAdminCourses },
  { id:'adm-users', label:'用户管理', load:loadAdminUsers },
  { id:'adm-requests', label:'扩容审批', load:loadAdminRequests },
  { id:'adm-batches', label:'批次与时间', load:loadAdminBatches },
  { id:'adm-logs', label:'操作日志', load:loadAdminLogs }
];
