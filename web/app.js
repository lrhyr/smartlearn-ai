/* 智学伴 前端脚本 */
(function () {
  const page = document.body.dataset.page;

  function toast(msg) {
    let el = document.querySelector('.toast');
    if (!el) {
      el = document.createElement('div');
      el.className = 'toast';
      document.body.appendChild(el);
    }
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(el._t);
    el._t = setTimeout(() => el.classList.remove('show'), 2200);
  }

  async function api(url, opts) {
    const r = await fetch(url, opts);
    if (!r.ok) throw new Error(await r.text());
    return r.json();
  }

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  }

  /* ---------------- 知识库 ---------------- */
  if (page === 'knowledge') {
    const tbody = document.getElementById('kb-body');
    const search = document.getElementById('kb-search');
    const cat = document.getElementById('kb-cat');
    const mask = document.getElementById('kb-mask');
    const fId = document.getElementById('f-id');
    const fTitle = document.getElementById('f-title');
    const fCat = document.getElementById('f-cat');
    const fContent = document.getElementById('f-content');
    const modalTitle = document.getElementById('kb-modal-title');

    async function load() {
      const q = encodeURIComponent(search.value.trim());
      const c = encodeURIComponent(cat.value);
      const rows = await api(`/api/knowledge?q=${q}&category=${c}`);
      if (!rows.length) {
        tbody.innerHTML = '<tr><td colspan="5"><div class="empty">没有找到相关知识条目</div></td></tr>';
        return;
      }
      tbody.innerHTML = rows.map(k => `
        <tr>
          <td class="mono">#${k.id}</td>
          <td>
            <div class="title">${esc(k.title)}</div>
            <div class="snippet">${esc(k.content)}</div>
          </td>
          <td><span class="tag">${esc(k.category)}</span></td>
          <td class="mono">${esc(k.updated)}</td>
          <td>
            <button class="btn sm" data-edit="${k.id}">编辑</button>
            <button class="btn sm danger" data-del="${k.id}">删除</button>
          </td>
        </tr>`).join('');
      tbody.querySelectorAll('[data-edit]').forEach(b => b.onclick = () => openEdit(b.dataset.edit));
      tbody.querySelectorAll('[data-del]').forEach(b => b.onclick = () => del(b.dataset.del));
    }

    async function openEdit(id) {
      const rows = await api('/api/knowledge?q=');
      const k = rows.find(x => String(x.id) === String(id));
      if (!k) return;
      fId.value = k.id; fTitle.value = k.title; fCat.value = k.category; fContent.value = k.content;
      modalTitle.textContent = '编辑知识条目';
      mask.classList.add('show');
    }

    document.getElementById('kb-new').onclick = () => {
      fId.value = ''; fTitle.value = ''; fCat.value = 'Servlet'; fContent.value = '';
      modalTitle.textContent = '新增知识条目';
      mask.classList.add('show');
    };
    document.getElementById('kb-cancel').onclick = () => mask.classList.remove('show');
    mask.onclick = e => { if (e.target === mask) mask.classList.remove('show'); };

    document.getElementById('kb-save').onclick = async () => {
      if (!fTitle.value.trim() || !fContent.value.trim()) return toast('标题和正文不能为空');
      const body = new URLSearchParams({ id: fId.value, title: fTitle.value, category: fCat.value, content: fContent.value });
      await api('/api/knowledge/save', { method: 'POST', body });
      mask.classList.remove('show');
      toast('保存成功，已重新切片向量化');
      load();
    };

    async function del(id) {
      if (!confirm('确定删除这条知识吗？相关片段会一并删除。')) return;
      await api('/api/knowledge/delete', { method: 'POST', body: new URLSearchParams({ id }) });
      toast('已删除');
      load();
    }

    search.oninput = () => { clearTimeout(search._t); search._t = setTimeout(load, 250); };
    cat.onchange = load;
    load();
  }

  /* ---------------- 智能问答 ---------------- */
  if (page === 'ask') {
    const chat = document.getElementById('chat');
    const input = document.getElementById('q');
    const sendBtn = document.getElementById('send');
    let sid = 0;
    let busy = false;

    function bubble(role, text) {
      const wrap = document.createElement('div');
      wrap.className = 'msg ' + (role === 'me' ? 'me' : 'ai');
      wrap.innerHTML = `<div class="who">${role === 'me' ? '我' : 'AI'}</div>
        <div class="bubble"><span class="txt">${esc(text)}</span></div>`;
      chat.appendChild(wrap);
      chat.scrollTop = chat.scrollHeight;
      return wrap.querySelector('.bubble');
    }

    function ask(q) {
      if (busy || !q.trim()) return;
      busy = true; sendBtn.disabled = true;
      bubble('me', q);
      const b = bubble('ai', '');
      const txt = b.querySelector('.txt');
      b.classList.add('typing');
      let text = '';
      const url = `/api/ask?q=${encodeURIComponent(q)}&sid=${sid}`;
      const es = new EventSource(url);

      es.addEventListener('meta', e => { sid = Number(e.data) || sid; });
      es.addEventListener('cites', e => {
        const names = e.data ? e.data.split('||').filter(Boolean) : [];
        if (names.length) {
          const box = document.createElement('div');
          box.className = 'cites';
          box.innerHTML = names.map(n => `<span class="cite">📎 ${esc(n)}</span>`).join('');
          b.appendChild(box);
        }
      });
      es.onmessage = e => {
        if (e.data === '[DONE]') { es.close(); finish(); return; }
        text += e.data.replace(/\\n/g, '\n');
        txt.textContent = text;
        b.classList.add('typing');
        chat.scrollTop = chat.scrollHeight;
      };
      es.onerror = () => { es.close(); finish(); };

      function finish() {
        b.classList.remove('typing');
        if (!text) txt.textContent = '（没有收到回答，请稍后重试）';
        busy = false; sendBtn.disabled = false;
        chat.scrollTop = chat.scrollHeight;
      }
    }

    sendBtn.onclick = () => { const q = input.value.trim(); input.value = ''; ask(q); };
    input.addEventListener('keydown', e => {
      if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); sendBtn.click(); }
    });
    document.querySelectorAll('.chip').forEach(c => c.onclick = () => { input.value = c.dataset.q; sendBtn.click(); });

    const auto = new URLSearchParams(location.search).get('q');
    if (auto) ask(auto);
  }

  /* ---------------- 会话历史 ---------------- */
  if (page === 'history') {
    const list = document.getElementById('sess-list');
    const panel = document.getElementById('sess-detail');
    let current = 0;

    async function loadSessions() {
      const rows = await api('/api/sessions');
      if (!rows.length) {
        list.innerHTML = '<div class="empty">还没有问答记录</div>';
        panel.innerHTML = '<div class="empty">选择左侧会话查看详情</div>';
        return;
      }
      list.innerHTML = rows.map(s => `
        <div class="sess-item" data-id="${s.id}">
          <div class="t">${esc(s.title)}</div>
          <div class="d">${esc(s.createdAt)} · ${s.count} 条消息</div>
        </div>`).join('');
      list.querySelectorAll('.sess-item').forEach(el => el.onclick = () => openSess(el.dataset.id, el));
    }

    async function openSess(id, el) {
      current = id;
      list.querySelectorAll('.sess-item').forEach(x => x.classList.remove('active'));
      if (el) el.classList.add('active');
      const msgs = await api('/api/messages?sid=' + id);
      panel.innerHTML = `<div class="card-b" style="max-height:calc(100vh-260px);overflow:auto">
        ${msgs.map(m => `
          <div class="msg ${m.role === 'user' ? 'me' : 'ai'}" style="max-width:100%;margin-bottom:16px">
            <div class="who">${m.role === 'user' ? '我' : 'AI'}</div>
            <div class="bubble">${esc(m.content)}</div>
          </div>`).join('')}
      </div>`;
    }

    loadSessions();
  }
})();
