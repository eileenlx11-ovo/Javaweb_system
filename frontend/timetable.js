/* 页面、打印预览和 PDF 都使用 build() 产生的星期、节次、冲突和课程文字。 */
(() => {
  'use strict';

  // 北京时间。更换学校作息表只需修改此处，按单节保存以支持合班课和单节课。
  const periods = [
    ['08:00','08:45'], ['08:50','09:35'], ['09:55','10:40'], ['10:45','11:30'],
    ['14:00','14:45'], ['14:50','15:35'], ['15:55','16:40'], ['16:45','17:30'],
    ['18:30','19:15'], ['19:20','20:05'], ['20:20','21:05'], ['21:10','21:55']
  ];
  const weekdays = ['', '周一', '周二', '周三', '周四', '周五', '周六', '周日'];
  const timeRange = (start,end) => `${periods[start-1][0]}–${periods[end-1][1]}`;
  const periodLabel = (start,end) => `第 ${start === end ? start : start+'–'+end} 节`;
  const slot = c => `${weekdays[c.day]} ${periodLabel(c.startPeriod,c.endPeriod)} ${timeRange(c.startPeriod,c.endPeriod)}`;
  const sameSubject = (a,b) => a.id === b.id || Boolean(a.courseGroup && a.courseGroup === b.courseGroup);
  const overlaps = (a,b) => a.day === b.day && a.startPeriod <= b.endPeriod && b.startPeriod <= a.endPeriod;

  function build(enrolled, drafts = []) {
    const entries = [...enrolled.map(c=>({...c,draft:false})), ...drafts.map(c=>({...c,draft:true}))]
      .sort((a,b)=>a.day-b.day || a.startPeriod-b.startPeriod || Number(a.draft)-Number(b.draft) || a.id.localeCompare(b.id));
    const days = weekdays.slice(1,Math.max(5,...entries.map(c=>c.day))+1);
    const conflicts = [];
    const affected = new Map(entries.map(c=>[c.id,[]]));
    // 只遍历上三角。三门课同时冲突时，三对关系各出现一次。
    entries.forEach((a,i) => {
      for (const b of entries.slice(i+1)) {
        if (b.day !== a.day || b.startPeriod > a.endPeriod) break;
        if (!overlaps(a,b)) continue;
        const start = Math.max(a.startPeriod,b.startPeriod), end = Math.min(a.endPeriod,b.endPeriod);
        conflicts.push({a,b,start,end,when:`${weekdays[a.day]} ${periodLabel(start,end)} ${timeRange(start,end)}`});
        affected.get(a.id).push(b);
        affected.get(b.id).push(a);
      }
    });

    function block(c) {
      const others = affected.get(c.id);
      const kind = others.length ? 'conflict' : c.draft ? 'draft' : 'enrolled';
      const status = others.length ? (c.draft ? '冲突 · 预选' : '冲突 · 已选') : c.draft ? '预选' : '';
      return {
        id:c.id, name:c.name, draft:c.draft, kind,
        heading:`${status ? status + ' · ' : ''}${c.name}（${c.id}）`,
        detail:[c.teacher,c.location].filter(Boolean).join(' · '),
        conflictWith:others.map(o=>o.name+'（'+o.id+'）').join('、')
      };
    }

    const rows = [];
    function addRow(start,end) {
      const cells = days.map((_,i) => entries.filter(c =>
        c.day===i+1 && c.startPeriod<=end && c.endPeriod>=start).map(block));
      rows.push({start,end, label:periodLabel(start,end), time:timeRange(start,end), cells});
    }
    const last = Math.max(10,...entries.map(c=>c.endPeriod));
    for (let start=1; start<=last; start+=2) {
      // 有单节或跨时段课时拆开对应两节，避免把相邻的两门单节课画成撞课。
      if (entries.some(c=>c.endPeriod===start || c.startPeriod===start+1)) {
        addRow(start,start);
        addRow(start+1,start+1);
      } else addRow(start,start+1);
    }
    return {days,rows,conflicts,entries};
  }

  window.Timetable = Object.freeze({build,slot,sameSubject,overlaps,weekdays});
})();

