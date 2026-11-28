'use strict';
(() => {
  const STORAGE_KEY = 'etafaqna.agreements.v1';
  const $ = (selector) => document.querySelector(selector);
  const form = $('#agreementForm');
  const titleInput = $('#title');
  const toast = $('#toast');
  let agreements = loadAgreements();
  let currentFilter = 'all';
  let toastTimer;

  function loadAgreements() {
    try {
      const value = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]');
      return Array.isArray(value) ? value.filter(item => item && typeof item.id === 'string') : [];
    } catch { return []; }
  }
  function persist() {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(agreements)); }
    catch { showToast('مساحة التخزين ممتلئة؛ صدّر بياناتك أو احذف بعض الاتفاقات.'); }
  }
  function escapeText(value) {
    return String(value ?? '').replace(/[&<>"']/g, char => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[char]));
  }
  function formatDate(dateString) {
    if (!dateString) return '';
    const date = new Date(`${dateString}T00:00:00`);
    if (Number.isNaN(date.getTime())) return '';
    return new Intl.DateTimeFormat('ar-EG', { day: 'numeric', month: 'short', year: 'numeric' }).format(date);
  }
  function dayDelta(dateString) {
    if (!dateString) return null;
    const due = new Date(`${dateString}T00:00:00`);
    const today = new Date(); today.setHours(0,0,0,0);
    return Math.round((due - today) / 86400000);
  }
  function render() {
    const query = $('#searchInput').value.trim().toLocaleLowerCase('ar');
    const filtered = agreements.filter(item => {
      const matchesFilter = currentFilter === 'all' || (currentFilter === 'completed' ? item.completed : !item.completed);
      const searchable = `${item.title} ${item.person || ''} ${item.details || ''} ${item.category || ''}`.toLocaleLowerCase('ar');
      return matchesFilter && searchable.includes(query);
    }).sort((a,b) => Number(a.completed) - Number(b.completed) || (a.dueDate || '9999').localeCompare(b.dueDate || '9999') || b.updatedAt.localeCompare(a.updatedAt));

    $('#totalCount').textContent = agreements.length;
    $('#completedCount').textContent = agreements.filter(item => item.completed).length;
    $('#upcomingCount').textContent = agreements.filter(item => !item.completed && item.dueDate && dayDelta(item.dueDate) >= 0 && dayDelta(item.dueDate) <= 7).length;
    $('#listCount').textContent = `${filtered.length} ${filtered.length === 1 ? 'اتفاق' : 'اتفاقات'}`;
    const list = $('#agreementsList');
    list.replaceChildren();
    filtered.forEach(item => list.append(createCard(item)));
    $('#emptyState').classList.toggle('hidden', agreements.length !== 0);
    $('#noResults').classList.toggle('hidden', agreements.length === 0 || filtered.length !== 0);
  }
  function createCard(item) {
    const card = document.createElement('article');
    card.className = 'agreement-card'; card.dataset.category = item.category || 'عام';
    const delta = dayDelta(item.dueDate);
    let dateLabel = item.dueDate ? formatDate(item.dueDate) : '';
    let dateClass = '';
    if (!item.completed && delta !== null && delta < 0) { dateLabel += ' · متأخر'; dateClass = 'overdue'; }
    else if (!item.completed && delta !== null && delta <= 3) { dateLabel += delta === 0 ? ' · اليوم' : ` · بعد ${delta} يوم`; dateClass = 'due-soon'; }
    const categoryIcons = { 'مال':'＄', 'خدمة':'✳', 'استعارة':'↗', 'موعد':'◷', 'أخرى':'◇', 'عام':'▤' };
    const safeTitle = escapeText(item.title);
    card.innerHTML = `
      <div class="agreement-top"><div class="agreement-title-wrap"><span class="agreement-mark" aria-hidden="true">${categoryIcons[item.category] || '▤'}</span><div style="min-width:0"><h3 class="agreement-title" title="${safeTitle}">${safeTitle}</h3><div class="agreement-person">${item.person ? `مع ${escapeText(item.person)}` : escapeText(item.category || 'اتفاق عام')}</div></div></div><span class="badge ${item.completed ? 'done' : ''}">${item.completed ? 'مكتمل' : 'قيد المتابعة'}</span></div>
      ${item.details ? `<p class="agreement-details">${escapeText(item.details)}</p>` : ''}
      <div class="agreement-meta"><div class="meta-items">${dateLabel ? `<span class="meta-item ${dateClass}"><span>◷</span>${escapeText(dateLabel)}</span>` : ''}${item.amount ? `<span class="meta-item"><span>◈</span>${escapeText(formatAmount(item.amount))} جنيه</span>` : ''}</div><div class="card-actions"><button class="small-action" data-action="share" type="button" title="مشاركة">مشاركة</button><button class="small-action" data-action="edit" type="button">تعديل</button><button class="small-action" data-action="toggle" type="button">${item.completed ? 'إعادة فتح' : 'إكمال'}</button><button class="small-action delete" data-action="delete" type="button" aria-label="حذف الاتفاق">حذف</button></div></div>`;
    card.addEventListener('click', event => {
      const button = event.target.closest('button[data-action]'); if (!button) return;
      const action = button.dataset.action;
      if (action === 'share') shareAgreement(item);
      if (action === 'edit') startEdit(item);
      if (action === 'toggle') { item.completed = !item.completed; item.updatedAt = new Date().toISOString(); persist(); render(); showToast(item.completed ? 'اتسجل الاتفاق كمكتمل ✓' : 'رجّعنا الاتفاق للمتابعة'); }
      if (action === 'delete') deleteAgreement(item);
    });
    return card;
  }
  function formatAmount(value) {
    return new Intl.NumberFormat('ar-EG', { maximumFractionDigits: 2 }).format(Number(value));
  }
  function showToast(message) {
    toast.textContent = message; toast.classList.add('show'); clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toast.classList.remove('show'), 2600);
  }
  function resetForm() {
    form.reset(); $('#agreementId').value = ''; $('#formTitle').textContent = 'اتفاق جديد'; $('#submitButton').innerHTML = 'حفظ الاتفاق <span>↙</span>';
    $('#cancelEdit').classList.add('hidden'); $('#formError').textContent = '';
  }
  function startEdit(item) {
    $('#agreementId').value = item.id; $('#title').value = item.title; $('#person').value = item.person || '';
    $('#category').value = item.category || 'عام'; $('#details').value = item.details || ''; $('#dueDate').value = item.dueDate || ''; $('#amount').value = item.amount || '';
    $('#formTitle').textContent = 'تعديل الاتفاق'; $('#submitButton').innerHTML = 'حفظ التعديلات <span>↙</span>';
    $('#cancelEdit').classList.remove('hidden'); $('#new-agreement').scrollIntoView({ behavior: 'smooth', block: 'start' }); titleInput.focus({ preventScroll: true });
  }
  function deleteAgreement(item) {
    if (!window.confirm(`متأكد إنك عايز تحذف «${item.title}»؟`)) return;
    agreements = agreements.filter(entry => entry.id !== item.id); persist(); render(); showToast('تم حذف الاتفاق');
  }
  function agreementText(item) {
    return [`اتفاق: ${item.title}`, item.person ? `مع: ${item.person}` : '', item.category ? `النوع: ${item.category}` : '', item.details ? `التفاصيل: ${item.details}` : '', item.dueDate ? `الموعد: ${formatDate(item.dueDate)}` : '', item.amount ? `المبلغ: ${formatAmount(item.amount)} جنيه` : '', `الحالة: ${item.completed ? 'مكتمل' : 'قيد المتابعة'}`, '', 'تم إعداد هذا الملخص باستخدام «اتفقنا» — للتنظيم والتذكير فقط، وليس مستندًا قانونيًا.'].filter(Boolean).join('\n');
  }
  function shareAgreement(item) {
    const url = `https://wa.me/?text=${encodeURIComponent(agreementText(item))}`;
    window.open(url, '_blank', 'noopener,noreferrer');
  }

  form.addEventListener('submit', event => {
    event.preventDefault(); $('#formError').textContent = '';
    const title = titleInput.value.trim();
    if (!title) { $('#formError').textContent = 'اكتب عنوان الاتفاق الأول.'; titleInput.focus(); return; }
    const amountValue = $('#amount').value;
    if (amountValue && Number(amountValue) < 0) { $('#formError').textContent = 'المبلغ لازم يكون صفر أو أكتر.'; return; }
    const existingId = $('#agreementId').value;
    const oldItem = existingId ? agreements.find(item => item.id === existingId) : null;
    const item = { id: existingId || (globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random().toString(16).slice(2)}`), title, person: $('#person').value.trim(), category: $('#category').value, details: $('#details').value.trim(), dueDate: $('#dueDate').value, amount: amountValue ? Number(amountValue) : '', completed: oldItem?.completed || false, createdAt: oldItem?.createdAt || new Date().toISOString(), updatedAt: new Date().toISOString() };
    if (oldItem) agreements = agreements.map(entry => entry.id === existingId ? item : entry); else agreements.push(item);
    persist(); render(); resetForm(); showToast(oldItem ? 'تم تحديث الاتفاق ✓' : 'اتحفظ الاتفاق ✓');
  });
  $('#cancelEdit').addEventListener('click', resetForm);
  $('#searchInput').addEventListener('input', render);
  document.querySelectorAll('.filter-button').forEach(button => button.addEventListener('click', () => {
    currentFilter = button.dataset.filter;
    document.querySelectorAll('.filter-button').forEach(entry => entry.classList.toggle('active', entry === button)); render();
  }));
  $('#reminderPermission').addEventListener('click', async () => {
    if (!('Notification' in window)) { showToast('المتصفح ده مش بيدعم التنبيهات.'); return; }
    try {
      const permission = await Notification.requestPermission();
      if (permission === 'granted') { showToast('التنبيهات اتفعلت على الجهاز ده.'); checkDueReminders(); }
      else showToast('التنبيهات مش مفعّلة. تقدر تفعّلها من إعدادات المتصفح.');
    } catch { showToast('ماقدرناش نفعّل التنبيهات في المتصفح ده.'); }
  });
  function checkDueReminders() {
    if (!('Notification' in window) || Notification.permission !== 'granted') return;
    const todayKey = new Date().toISOString().slice(0,10);
    const notified = JSON.parse(localStorage.getItem(`${STORAGE_KEY}.notified`) || '{}');
    agreements.filter(item => !item.completed && item.dueDate && dayDelta(item.dueDate) !== null && dayDelta(item.dueDate) <= 1).forEach(item => {
      const key = `${todayKey}:${item.id}`;
      if (notified[key]) return;
      const when = dayDelta(item.dueDate) < 0 ? 'موعده فات' : dayDelta(item.dueDate) === 0 ? 'ميعاده النهارده' : 'ميعاده بكرة';
      new Notification(`تذكير: ${item.title}`, { body: `${when}${item.person ? ` · مع ${item.person}` : ''}`, tag: key });
      notified[key] = true;
    });
    localStorage.setItem(`${STORAGE_KEY}.notified`, JSON.stringify(notified));
  }
  render(); checkDueReminders();
})();
