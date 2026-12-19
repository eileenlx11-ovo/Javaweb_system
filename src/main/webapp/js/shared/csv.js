import { fmtTime } from './time.js';

export function parseCsv(input) {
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

export function exportRosterCsv(course, students) {
  const header = ['学号', '姓名', '年级', '专业', '院系', '选课时间'];
  const rows = students.map((s) => [s.studentId, s.name, s.grade || '', s.major || '', s.department || '', fmtTime(s.enrolledAt)]);
  const csv = '\uFEFF' + [header, ...rows].map((r) => r.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(',')).join('\n');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8;' }));
  a.download = `${course.id}-${course.name}-选课名单.csv`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 30000);
}
