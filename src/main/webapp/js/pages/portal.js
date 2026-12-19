import { api } from '../shared/api.js';
import { state } from '../shared/state.js';
import { campusNow, fmtCountdown, fmtTime, toDatetimeLocal } from '../shared/time.js';
import { $, esc } from '../shared/ui.js';

export async function loadPublicPortal() {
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
