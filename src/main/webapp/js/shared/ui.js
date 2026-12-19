export const $ = (sel, root = document) => root.querySelector(sel);
export const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
}[c]));

export function textNode(tag, className, text) {
  const element = document.createElement(tag);
  element.className = className;
  element.textContent = text;
  return element;
}

export function toast(msg, type = 'info') {
  const box = $('#toast-container');
  const el = document.createElement('div');
  el.className = `toast ${type}`;
  el.textContent = msg;
  box.replaceChildren(el);
  setTimeout(() => {
    el.style.opacity = '0';
    el.style.transform = 'translateY(-6px)';
    el.style.transition = 'all 0.2s ease';
    setTimeout(() => el.remove(), 220);
  }, 3400);
}

export async function withSubmitOverlay(text, fn) {
  $('#submit-overlay-text').textContent = text || '正在提交中，请耐心等待……';
  $('#submit-overlay').classList.remove('hidden');
  try {
    return await fn();
  } finally {
    $('#submit-overlay').classList.add('hidden');
  }
}

export function askAction(message, label = '确认', noteMode = '') {
  const dialog = $('#action-dialog'), note = $('#action-note');
  $('#action-title').textContent = label;
  $('#action-message').textContent = message;
  $('#review-submit').textContent = label;
  $('#action-note-label').hidden = !noteMode;
  note.required = noteMode === 'required';
  note.placeholder = note.required ? '请填写驳回原因' : '选填';
  note.value = '';
  dialog.returnValue = '';
  return new Promise(resolve => {
    dialog.onclose = () => resolve(dialog.returnValue === 'ok' ? note.value.trim() : null);
    $('#action-cancel').onclick = () => dialog.close();
    $('#action-form').onsubmit = event => {
      event.preventDefault();
      if (note.required && !note.value.trim()) { note.setCustomValidity('请填写驳回原因'); note.reportValidity(); return; }
      dialog.close('ok');
    };
    note.oninput = () => note.setCustomValidity('');
    note.setCustomValidity('');
    dialog.showModal();
    $('#action-cancel').focus();
  });
}

let focusBeforeModal = null;
export function openModal(title, bodyHtml, { footerHtml = '', wide = false, onOpen = null } = {}) {
  if ($('#modal-backdrop').classList.contains('hidden')) focusBeforeModal = document.activeElement;
  $('#modal-title').textContent = title;
  const previousBody = $('#modal-body');
  const modalBody = previousBody.cloneNode(false);
  previousBody.replaceWith(modalBody);
  if (typeof bodyHtml === 'string') modalBody.innerHTML = bodyHtml;
  else modalBody.replaceChildren(bodyHtml);
  const previousFooter = $('#modal-footer');
  const footer = previousFooter.cloneNode(false);
  previousFooter.replaceWith(footer);
  if (footerHtml) {
    footer.innerHTML = footerHtml;
    footer.classList.remove('hidden');
  } else {
    footer.replaceChildren();
    footer.classList.add('hidden');
  }
  $('#modal-box').classList.toggle('wide', wide);
  $('#modal-backdrop').classList.remove('hidden');
  $('#app-view').inert = true;
  $('#drawer-handle').inert = true;
  if (onOpen) onOpen($('#modal-body'), footer);
  $('#modal-close').focus({preventScroll:true});
}

export function closeModal() {
  $('#modal-backdrop').classList.add('hidden');
  $('#modal-body').replaceChildren();
  $('#modal-footer').replaceChildren();
  $('#app-view').inert = false;
  $('#drawer-handle').inert = false;
  if (focusBeforeModal?.isConnected) focusBeforeModal.focus({preventScroll:true});
  focusBeforeModal = null;
}

export function closeDrawer() {
  $('#app-view').inert = false;
  $('#drawer-backdrop').classList.add('hidden');
  if ($('#selected-drawer').classList.contains('open')) $('#drawer-handle').focus({preventScroll:true});
  $('#selected-drawer').classList.remove('open');
  $('#selected-drawer').inert = true;
  $('#drawer-handle').setAttribute('aria-expanded','false');
}

// 给每次渲染创建独立的事件作用域，切换栏目后旧按钮的监听器随节点一起释放。
export function renderPage(html) {
  const page = document.createElement('div');
  page.className = 'page-view';
  page.innerHTML = html;
  $('#main-content').replaceChildren(page);
  return page;
}
