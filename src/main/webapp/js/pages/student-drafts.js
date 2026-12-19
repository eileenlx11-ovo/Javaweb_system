import { api } from '../shared/api.js';
import { state } from '../shared/state.js';
import { overlaps as periodOverlap, sameSubject, slot as fmtSlot } from '../shared/timetable.js';
import { askAction, esc, toast, withSubmitOverlay } from '../shared/ui.js';

export const enrolledPeer = c => state.stuEnrollments.items.find(e => sameSubject(e.course,c));
const draftPeer = c => state.stuEnrollments.draftCourses.find(d => d.id !== c.id && sameSubject(d,c));

function draftConflicts(c) {
  const {items, draftCourses} = state.stuEnrollments;
  return [...items.map(e=>e.course),...draftCourses]
    .filter(other => !sameSubject(c,other) && periodOverlap(c,other));
}

const conflictNames = courses => courses.map(c=>`《${c.name}》${c.id}`).join('、');
export function conflictHint(c) {
  const conflicts = draftConflicts(c);
  if (!conflicts.length) return '';
  return `<div class="conflict-hint">与${esc(conflictNames(conflicts))} 时间冲突${!c.inDraft && !c.selected && !enrolledPeer(c) ? '，仍可预选' : ''}</div>`;
}

export function draftButton(c, wishlist = false) {
  const enrolled = enrolledPeer(c);
  if (enrolled) return wishlist ? `<span class="tag tag-success">已选 ${esc(enrolled.course.id)}</span>` : '';
  const peer = draftPeer(c);
  const action = wishlist ? `data-wl-draft="${esc(c.id)}"` : `data-act="toggle-draft" data-id="${esc(c.id)}"`;
  const label = c.inDraft ? '移出预选' : peer ? '预选换到此班' : '加入预选';
  return `<button type="button" class="btn btn-xs ${c.inDraft ? 'btn-outline btn-active-pill' : 'btn-outline'}"
    ${action} data-indraft="${!!c.inDraft}" aria-label="${label} ${esc(c.name)} ${esc(c.id)}">${label}</button>`;
}

export function watchButton(c, wishlist = false) {
  const action = wishlist ? `data-wl-watch="${esc(c.id)}"` : `data-act="toggle-watch" data-id="${esc(c.id)}"`;
  return `<button type="button" class="btn btn-xs btn-outline ${c.watchSeat ? 'btn-active-pill' : ''}"
    ${action} data-watch="${!!c.watchSeat}">${c.watchSeat ? '关闭提醒' : '余量提醒'}</button>`;
}

export async function saveDraft(courseId, inDraft, course) {
  const c = course || state.stuEnrollments.draftCourses.find(d=>d.id===courseId)
    || state.stuCatalog?.items.find(item=>item.id===courseId);
  if (!c) throw new Error('课程已变化，请刷新后重试。');
  const peer = inDraft && draftPeer(c);
  const conflicts = inDraft ? draftConflicts(c) : [];
  const warning = conflicts.length ? `与${conflictNames(conflicts)} 时间冲突` : '';
  const body = {courseId,inDraft};
  if (peer) {
    const msg = `《${c.name}》只能预选一个教学班。\n原班　${peer.id} ${peer.teacher} · ${fmtSlot(peer)}\n新班　${c.id} ${c.teacher} · ${fmtSlot(c)}\n${warning ? warning+'，仍可预选。\n' : ''}换班后保留原班的收藏和提醒设置。`;
    if (null === await askAction(msg,'确认换班')) return false;
    body.previousCourseId = peer.id;
  }
  await withSubmitOverlay('正在更新预选课表…', () => api('/favorites',{method:'POST',body}));
  if (inDraft) state.showDraftOverlay = true;
  const msg = peer ? `已从 ${peer.id} 换到 ${c.id}` : inDraft ? `已预选 ${c.id}` : `已移出预选 ${c.id}，保留收藏`;
  toast(warning ? msg+'，'+warning : msg, warning ? 'warning' : 'success');
  return true;
}

export async function saveWatch(courseId, watchSeat) {
  await api('/favorites',{method:'POST',body:{courseId,watchSeat}});
  toast(watchSeat ? '已开启余量提醒' : '已关闭余量提醒','success');
}

export async function enrollCourse(c) {
  const peer = draftPeer(c);
  if (peer && null === await askAction(`已预选《${c.name}》${peer.id}。确定正式选 ${c.id}（${c.teacher}）吗？成功后将移出 ${peer.id} 的预选，收藏和提醒仍保留。`,'确认选课')) return false;
  await withSubmitOverlay('正在提交选课…',()=>api('/enrollments',{method:'POST',body:{courseId:c.id},ifMatch:state.etag}));
  toast(`已选 ${c.id}，个人课表已更新`,'success');
  return true;
}
