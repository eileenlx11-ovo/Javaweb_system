import { esc, toast } from './ui.js';

export function renderTimetableGrid(model) {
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

export async function exportSchedule(title,term,model) {
  try {
    const { downloadTimetable } = await import('./pdf-export.js');
    await downloadTimetable(title, term, model);
  } catch (error) { toast(error.message || '课表下载失败，请重试', 'error'); }
}
