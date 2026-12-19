import { api } from '../shared/api.js';
import { state } from '../shared/state.js';
import { fmtTime } from '../shared/time.js';
import { $, openModal, textNode, toast } from '../shared/ui.js';

const NOTIF_TYPE_LABEL = {
  SEAT_OPEN: '余量提醒',
  WAITLIST_PROMOTED: '候补递补成功',
  COURSE_NOTICE: '课程公告',
  REQUEST_RESULT: '审批结果'
};

export async function refreshNotifications() {
  if (!state.session) return;
  try {
    const data = await api('/notifications');
    state.notifications = data;
    const badge = $('#notif-badge');
    if (data.unreadCount > 0) {
      badge.textContent = data.unreadCount > 99 ? '99+' : String(data.unreadCount);
      badge.classList.remove('hidden');
    } else {
      badge.classList.add('hidden');
    }
  } catch { /* ignore */ }
}

export function openNotificationsModal() {
  const items = state.notifications.items || [];
  const title = n => n.type==='COURSE_NOTICE' ? n.title.replace(/^课程公告[：:]\s*/,'') : n.title;
  const content = document.createDocumentFragment();
  if (!items.length) content.append(textNode('div', 'empty-state', '暂无站内消息通知。'));
  for (const n of items) {
    const item = document.createElement('div');
    item.className = n.isRead ? 'notif-item' : 'notif-item unread';
    const head = document.createElement('div');
    head.className = 'notif-item-head';
    const label = document.createElement('div');
    const color = n.type === 'SEAT_OPEN' ? 'accent' : n.type === 'WAITLIST_PROMOTED' ? 'success' : 'primary';
    label.append(textNode('span', 'tag tag-' + color, NOTIF_TYPE_LABEL[n.type] || '通知'),
                 textNode('strong', 'notif-title', title(n)));
    head.append(label, textNode('span', 'muted notif-time', fmtTime(n.createdAt)));
    item.append(head, textNode('p', 'notif-item-body', n.content));
    if (!n.isRead) {
      const actions = document.createElement('div');
      actions.className = 'notif-actions';
      const mark = textNode('button', 'btn btn-xs btn-outline', '标为已读');
      mark.type = 'button';
      mark.dataset.markRead = n.id;
      actions.append(mark);
      item.append(actions);
    }
    content.append(item);
  }

  openModal('消息通知中心', content, {
    footerHtml: items.some((n) => !n.isRead)
      ? '<button type="button" class="btn btn-primary btn-sm" id="btn-read-all">全部标为已读</button>'
      : '',
    onOpen: (body, footer) => {
      body.addEventListener('click', async (e) => {
        const btn = e.target.closest('[data-mark-read]');
        if (!btn) return;
        await api(`/notifications/${encodeURIComponent(btn.dataset.markRead)}`, { method: 'PATCH', body: {isRead:true} });
        await refreshNotifications();
        openNotificationsModal();
      });
      const allBtn = $('#btn-read-all', footer);
      if (allBtn) {
        allBtn.addEventListener('click', async () => {
          await api('/notifications', { method: 'PATCH', body: {isRead:true} });
          await refreshNotifications();
          openNotificationsModal();
          toast('已全部标为已读', 'success');
        });
      }
    }
  });
}
