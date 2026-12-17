// 用本地 jsPDF 和字体生成真实文件，通过浏览器下载边界捕获 PDF 的字节。
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const frontend = path.join(__dirname, '..', 'src', 'main', 'webapp');
const generator = fs.readFileSync(path.join(frontend, 'attendance.js'), 'utf8');
const jspdf = require(path.join(frontend, 'vendor', 'jspdf.umd.min.js'));
let receivedBlob;
let downloadedName;
let fontRequests = 0;

const context = {
  window: { jspdf },
  fetch: async (url) => {
    assert.equal(url, './vendor/attendance.ttf');
    fontRequests++;
    return new Response(fs.readFileSync(path.join(frontend, 'vendor', 'attendance.ttf')));
  },
  URL: {
    createObjectURL(blob) { receivedBlob = blob; return 'blob:attendance'; },
    revokeObjectURL() {},
  },
  document: {
    body: { appendChild() {} },
    createElement(tag) {
      assert.equal(tag, 'a');
      return { click() { downloadedName = this.download; }, remove() {} };
    },
  },
  setTimeout() {},
};
vm.runInNewContext(fs.readFileSync(path.join(frontend,'timetable.js'),'utf8'), context, {filename:'timetable.js'});
vm.runInNewContext(generator, context, { filename: 'attendance.js' });
const course = { id: 'C001', name: '数据库原理', teacher: '李老师', day: 2, startPeriod: 3, endPeriod: 4, location: '第一教学楼' };

async function generate(students) {
  receivedBlob = undefined;
  downloadedName = undefined;
  await context.window.AttendancePdf.download(course, students);
  assert.equal(receivedBlob.type, 'application/pdf');
  assert.ok(downloadedName.startsWith('C001-数据库原理') && downloadedName.endsWith('.pdf'));
  const bytes = Buffer.from(await receivedBlob.arrayBuffer());
  const pdf = bytes.toString('latin1');
  assert.ok(pdf.startsWith('%PDF-'));
  assert.ok(pdf.includes('/ToUnicode'), '缺少可检索字体映射');
  assert.ok(pdf.includes('/FontFile2'), '字体未嵌入');
  return { bytes, pages: [...pdf.matchAll(/\/Type\s*\/Page\b/g)].length };
}

async function checkWeek() {
  const {build,sameSubject,slot} = context.window.Timetable;
  const make = (id,day,startPeriod,endPeriod) => ({...course,id,day,startPeriod,endPeriod});
  assert.ok(sameSubject({...course,courseGroup:'CS'}, {...course,id:'C009',courseGroup:'CS'}));
  assert.equal(sameSubject(course,{...course,id:'C009'}),false);
  const a = make('A',1,1,1), b = make('B',1,2,2), c = make('C',1,1,2), d = make('D',7,11,12);
  const split = build([a,b],[c,d]);
  assert.equal(split.days.length,7);
  assert.equal(split.rows[0].cells[0].length,2);
  assert.equal(split.rows[1].cells[0].length,2);
  assert.equal(split.conflicts.length,2);
  assert.equal(build([a,b]).conflicts.length,0);
  assert.equal(build([],[c,{...c,id:'E'},a]).conflicts.length,3);
  assert.equal(split.rows.at(-1).time,'20:20–21:55');
  assert.equal(slot(c),'周一 第 1–2 节 08:00–09:35');
  assert.equal(build([c]).rows[0].cells[0][0].kind,'enrolled');
  assert.equal(build([],[c]).rows[0].cells[0][0].kind,'draft');
  assert.equal(split.rows[0].cells[0][0].kind,'conflict');
  const days = Array.from({length:34},(_,i)=>({...c,id:'C'+i,name:'中文课名'.repeat(4)}));
  for (const [model,dense] of [[split,false],[build([]),false],[build([d],days),true]]) {
    receivedBlob=undefined;
    await context.window.AttendancePdf.timetable('个人课表','2026–2027 学年第一学期',model);
    assert.equal(downloadedName,'个人课表.pdf');
    const pdf=Buffer.from(await receivedBlob.arrayBuffer()).toString('latin1');
    assert.ok(pdf.includes('/ToUnicode') && pdf.includes('/FontFile2'));
    const pages=[...pdf.matchAll(/\/Type\s*\/Page\b/g)].length;
    assert.ok(dense ? pages>1 : pages===1,'分页错误 '+pages);
  }
}

(async () => {
  await checkWeek();
  const empty = await generate([]);
  assert.equal(empty.pages, 1);
  const students = Array.from({ length: 72 }, (_, i) => ({
    studentId: 'S' + String(i + 1).padStart(3, '0'),
    name: i === 0 ? '张'.repeat(78) + '末尾' : '李明',
    grade: 2024, major: '计算机科学与技术',
  }));
  const full = await generate(students);
  assert.ok(full.pages > 1);
  assert.equal(fontRequests, 1);
  // 可选输出用于将 PDF 原始字节直接交给阅读器做独立验证。
  if (process.argv[2] === '--sample') process.stdout.write(full.bytes);
  else if (process.argv[2] === '--empty') process.stdout.write(empty.bytes);
  else console.log(`PASS weekly grids: single periods, conflict pairs, Sunday, dense PDF, no drafts\nPASS PDF download: empty 1 page; ${students.length} students ${full.pages} pages; embedded searchable font`);
})().catch(err => { console.error(err); process.exitCode = 1; });
