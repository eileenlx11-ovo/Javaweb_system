(() => {
  'use strict';

  let fontFile;

  function loadFont() {
    if (!fontFile) {
      fontFile = fetch('./vendor/attendance.ttf').then(async (response) => {
        if (!response.ok) throw new Error('无法读取中文字体，请刷新页面后重试。');
        const bytes = new Uint8Array(await response.arrayBuffer());
        const parts = [];
        for (let start = 0; start < bytes.length; start += 8192) {
          parts.push(String.fromCharCode(...bytes.subarray(start, start + 8192)));
        }
        return parts.join('');
      }).catch((error) => {
        fontFile = undefined;
        throw error;
      });
    }
    return fontFile;
  }

  function text(value) {
    return String(value ?? '').replace(/\s+/g, ' ').trim();
  }

  // 中文姓名和连续的学号都可能没有空格，按嵌入字体的字宽折行。
  function wrap(pdf, value, width) {
    const lines = [];
    let line = '';
    let used = 0;
    // 把班号、楼号和较短的括号作为整体换行，超长连续文本再按字拆分。
    const tokens = text(value).match(/（[^（）]{1,20}）|[A-Za-z0-9._-]+|./gu) || [];
    for (const token of tokens) {
      const parts = pdf.getTextWidth(token) > width ? [...token] : [token];
      for (const part of parts) {
        const advance = pdf.getTextWidth(part);
        if (line && used + advance > width) {
          lines.push(line.trimEnd());
          line = '';
          used = 0;
        }
        if (!line && !part.trim()) continue;
        line += part;
        used += advance;
      }
    }
    lines.push(line);
    return lines;
  }

  const days = ['', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六', '星期日'];
  const margin = 12;
  const lineHeight = 4.4;
  const padding = 1.6;

  function createRoster(pdf, course, students) {
    const pageWidth = pdf.internal.pageSize.getWidth();
    const pageHeight = pdf.internal.pageSize.getHeight();
    const tableWidth = pageWidth - margin * 2;
    const tableBottom = pageHeight - 16;
    const identityWidths = [12, 28, 29, 18, 48];
    const scoreWidth = 18;
    const checkWidth = (tableWidth - identityWidths.reduce((a, b) => a + b, 0) - scoreWidth) / 8;
    const widths = [...identityWidths, ...Array(8).fill(checkWidth), scoreWidth];
    const headings = ['序号', '学号', '姓名', '年级', '专业 / 院系',
      ...Array.from({ length: 8 }, (_, index) => '第' + (index + 1) + '次'), '平时成绩'];
    let y;

    function drawRow(cells, height, header = false) {
      let x = margin;
      cells.forEach((lines, index) => {
        const width = widths[index];
        pdf.rect(x, y, width, height, header ? 'FD' : 'S');
        const left = !header && [1, 2, 4].includes(index);
        const textX = left ? x + padding : x + width / 2;
        const firstY = y + (height - (lines.length - 1) * lineHeight) / 2;
        lines.forEach((line, lineIndex) => {
          if (line) pdf.text(line, textX, firstY + lineIndex * lineHeight, {
            align: left ? 'left' : 'center', baseline: 'middle',
          });
        });
        x += width;
      });
      y += height;
    }

    function drawHeader() {
      y = margin + 4;
      pdf.setTextColor(25, 45, 57);
      pdf.setFontSize(16);
      pdf.text('本科课堂点名表', margin, y);
      pdf.setFontSize(10);
      pdf.text('共 ' + students.length + ' 人', pageWidth - margin, y, { align: 'right' });
      y += 7;
      const metadata = [
        '教学班 ' + text(course.id) + '    ' + text(course.name) + '    授课教师 ' + text(course.teacher),
        [days[course.day], '第 ' + course.startPeriod + '–' + course.endPeriod + ' 节', text(course.location)].join('  '),
      ];
      for (const field of metadata) {
        for (const line of wrap(pdf, field, tableWidth - 1)) {
          pdf.text(line, margin, y);
          y += 5;
        }
      }
      y += 1.5;
      pdf.setDrawColor(140, 151, 156);
      pdf.setLineWidth(0.18);
      pdf.setFillColor(235, 241, 242);
      pdf.setFontSize(9);
      drawRow(headings.map((heading) => [heading]), 8, true);
    }

    drawHeader();
    if (!students.length) {
      pdf.rect(margin, y, tableWidth, 13);
      pdf.text('暂无已选学生', pageWidth / 2, y + 6.5, { align: 'center', baseline: 'middle' });
    }
    students.forEach((student, index) => {
      const values = [index + 1, student.studentId, student.name, student.grade ? student.grade + '级' : '-',
        student.major || student.department || '-', ...Array(8).fill(''), ''];
      const cells = values.map((value, col) => wrap(pdf, value, widths[col] - padding * 2));
      const height = Math.max(8, ...cells.map((lines) => lines.length * lineHeight + padding * 2));
      if (y + height > tableBottom) {
        pdf.addPage();
        drawHeader();
      }
      drawRow(cells, height);
    });

    const count = pdf.getNumberOfPages();
    for (let number = 1; number <= count; number++) {
      pdf.setPage(number);
      pdf.setTextColor(55, 66, 70);
      pdf.setFontSize(9);
      pdf.text('第 ' + number + ' / ' + count + ' 页', pageWidth / 2, pageHeight - 7, { align: 'center' });
    }
  }

  async function newDocument() {
    if (!window.jspdf?.jsPDF) throw new Error('PDF 导出组件未加载，请刷新页面后重试。');
    const pdf = new window.jspdf.jsPDF({
      orientation: 'landscape', unit: 'mm', format: 'a4', compress: true, putOnlyUsedFonts: true,
    });
    pdf.addFileToVFS('attendance.ttf', await loadFont());
    pdf.addFont('attendance.ttf', 'Attendance', 'normal');
    pdf.setFont('Attendance', 'normal');
    pdf.setLanguage('zh-CN');
    return pdf;
  }

  function save(pdf,filename) {

    const url = URL.createObjectURL(pdf.output('blob'));
    const link = document.createElement('a');
    try {
      link.href = url;
      link.download = filename.replace(/[\\/:*?"<>|]/g, '-');
      document.body.appendChild(link);
      link.click();
    } finally {
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 30000);
    }
  }

  async function download(course, students) {
    const pdf = await newDocument();
    pdf.setProperties({ title: text(course.name) + '课堂点名表', subject: text(course.id) });
    createRoster(pdf,course,students);
    save(pdf,text(course.id) + '-' + text(course.name) + '-点名册.pdf');
  }

  // 与屏幕共用周课表模型。保留可检索的中文文字，打印时不会放大模糊。
  async function timetable(title, term, model) {
    const pdf = await newDocument();
    const {days:columns, rows, conflicts, entries} = model;
    const W = pdf.internal.pageSize.getWidth(), H = pdf.internal.pageSize.getHeight();
    const left = 10, gap = 1.35, first = 27, inset = 1.2, top = 30, bottom = H-11;
    const columnWidth = (W-2*left-first-gap*columns.length)/columns.length;
    const columnX = i => left+first+gap+i*(columnWidth+gap);
    const colors = {
      enrolled:['#dce7f3','#1c2e45','#223854'],
      draft:['#faf3e0','#86520c','#b68226'],
      conflict:['#fbedef','#a52d40','#b43e4b']
    };
    pdf.setProperties({title, subject:term});
    const textAt = (str,x,y,pt,ink,align='left') => {
      pdf.setFontSize(pt);
      pdf.setTextColor(ink);
      pdf.text(str,x,y,{align,baseline:'middle'});
    };
    const box = (x,y,w,h,fill,edge) => {
      pdf.setFillColor(fill);
      if (edge) pdf.setDrawColor(edge);
      pdf.roundedRect(x,y,w,h,1.6,1.6,edge?'FD':'F');
    };

    function drawHeader() {
      pdf.setLineWidth(.22);
      textAt(title.replace('课表','周课表'),left,12.5,16,'#1c2e45');
      textAt(term,left+38,13,10,'#485970');
      const drafts = entries.filter(c=>c.draft).length;
      const label = [drafts ? '含 '+drafts+' 门预选' : '',conflicts.length ? conflicts.length+' 组时间冲突' : ''].filter(Boolean).join('  ·  ');
      if (label) textAt(label,W-left,13,9.5,conflicts.length?'#a52d40':'#86520c','right');
      textAt('节次 / 时间',left+first/2,24,9.2,'#223854','center');
      columns.forEach((day,i)=>{
        box(columnX(i),19.5,columnWidth,9,'#edf1f6');
        textAt(day,columnX(i)+columnWidth/2,24,10,'#223854','center');
      });
    }

    function measure(block, scale) {
      const textWidth = columnWidth-2*inset-4.4;
      pdf.setFontSize(9.2*scale);
      const heading = wrap(pdf,block.heading,textWidth);
      pdf.setFontSize(8*scale);
      const detail = wrap(pdf,block.detail,textWidth);
      const height = 3.6 + (heading.length*4 + detail.length*3.55)*scale;
      return {...block,heading,detail,height};
    }
    function drawBlock(block,x,y,scale) {
      const [fill,ink,stroke] = colors[block.kind];
      const w = columnWidth-2*inset;
      pdf.setLineWidth(.34);
      if (block.kind==='draft') pdf.setLineDashPattern([1.1,.7],0);
      box(x,y,w,block.height,fill,block.kind==='enrolled' ? null : stroke);
      pdf.setLineDashPattern([],0);
      if (block.kind==='enrolled') {
        pdf.setFillColor(stroke);
        pdf.roundedRect(x,y,.9,block.height,.4,.4,'F');
      }
      let baseline = y+1.8+2*scale;
      for (const line of block.heading) {
        textAt(line,x+2.2,baseline,9.2*scale,ink);
        baseline+=4*scale;
      }
      for (const line of block.detail) {
        if (line) textAt(line,x+2.2,baseline-.15*scale,8*scale,ink);
        baseline+=3.55*scale;
      }
    }

    const cellHeight = blocks => blocks.reduce((sum,b)=>sum+b.height+inset,inset);
    const rowHeight = cells => Math.max(15,...cells.map(cellHeight));
    function layout(scale) {
      const result = rows.map(r=>({...r,cells:r.cells.map(items=>items.map(b=>measure(b,scale)))}));
      const height = result.reduce((n,r)=>n+rowHeight(r.cells)+gap,-gap);
      return {result,height,scale};
    }
    let grid = layout(1);
    for (const scale of [.93,.86]) {
      if (grid.height <= bottom-top) break;
      grid = layout(scale);
    }
    // 普通课表在一页内均分剩余高度。过密的课表按节次分页，同一节次过多的班也不截断。
    const extra = Math.min(14,Math.max(0,(bottom-top-grid.height)/rows.length));
    let y = top;
    drawHeader();
    for (const row of grid.result) {
      const pending = row.cells.map(cell=>cell.slice());
      do {
        const space = bottom-y;
        if (space<15 || (rowHeight(pending)+extra > space+.01 && y>top)) {
          pdf.addPage();
          drawHeader();
          y = top;
        }
        const piece = pending.map(queue=>{
          const blocks = [];
          let used = inset;
          while (queue.length && used+queue[0].height+inset<=bottom-y+.01) {
            const b = queue.shift();
            blocks.push(b);
            used+=b.height+inset;
          }
          if (!blocks.length && queue.length) throw new Error('单门课程的文字过长，请缩短课程名或教室说明。');
          return blocks;
        });
        const height = rowHeight(piece)+extra;
        textAt(row.label,left+first/2,y+height/2-2.3,9.2,'#36465a','center');
        textAt(row.time,left+first/2,y+height/2+2.3,8.4,'#536276','center');
        piece.forEach((blocks,i)=>{
          const x=columnX(i);
          pdf.setLineWidth(.19);
          box(x,y,columnWidth,height,'#faf9f6','#d7d3ca');
          let cursor = y+inset;
          for (const block of blocks) {
            drawBlock(block,x+inset,cursor,grid.scale);
            cursor+=block.height+inset;
          }
        });
        y+=height+gap;
      } while (pending.some(queue=>queue.length));
    }
    if (pdf.getNumberOfPages()>1) {
      for (let i=1;i<=pdf.getNumberOfPages();i++) {
        pdf.setPage(i);
        textAt(i+' / '+pdf.getNumberOfPages(),W/2,H-6.4,8,'#536276','center');
      }
    }
    save(pdf,title+'.pdf');
  }

  window.AttendancePdf = Object.freeze({ download, timetable });
})();
