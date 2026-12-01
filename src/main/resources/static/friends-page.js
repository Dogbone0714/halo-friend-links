/* 友站頁面的互動：清單篩選、複製本站資訊、提交表單 */
(function () {
  'use strict';
  var universe = document.querySelector('[data-friend-universe]');
  var api = ((universe && universe.getAttribute('data-api')) ||
    '/apis/api.universe.friendlink.run/v1alpha1').replace(/\/+$/, '');

  // 篩選
  var buttons = document.querySelectorAll('[data-fu-filter]');
  buttons.forEach(function (btn) {
    btn.addEventListener('click', function () {
      var mode = btn.getAttribute('data-fu-filter');
      buttons.forEach(function (b) { b.classList.toggle('is-active', b === btn); });
      document.querySelectorAll('.fu-friend').forEach(function (li) {
        var state = li.getAttribute('data-backlink');
        var show = mode === 'all' ||
          (mode === 'mutual' && state === 'FOUND') ||
          (mode === 'oneway' && state !== 'FOUND');
        li.hidden = !show;
      });
      document.querySelectorAll('.fu-group').forEach(function (g) {
        g.hidden = !g.querySelector('.fu-friend:not([hidden])');
      });
    });
  });

  // 複製本站資訊
  var copyBtn = document.querySelector('[data-fu-copy-site]');
  if (copyBtn) {
    copyBtn.addEventListener('click', function () {
      var lines = [];
      document.querySelectorAll('.fu-siteinfo dt').forEach(function (dt) {
        var dd = dt.nextElementSibling;
        if (dd) lines.push(dt.textContent.trim() + '：' + dd.textContent.trim());
      });
      var text = lines.join('\n');
      var done = function () {
        var old = copyBtn.textContent;
        copyBtn.textContent = '已複製 ✓';
        setTimeout(function () { copyBtn.textContent = old; }, 1600);
      };
      if (navigator.clipboard) {
        navigator.clipboard.writeText(text).then(done, function () { window.prompt('請手動複製', text); });
      } else {
        window.prompt('請手動複製', text);
      }
    });
  }

  // 提交表單
  var form = document.querySelector('[data-fu-submit]');
  if (!form) return;
  var result = form.querySelector('.fu-form-result');
  var submit = form.querySelector('button[type=submit]');
  form.addEventListener('submit', function (e) {
    e.preventDefault();
    var data = {};
    new FormData(form).forEach(function (v, k) { data[k] = String(v).trim(); });
    if (!data.displayName || !data.url) {
      showResult('請填寫網站名稱與網址', true);
      return;
    }
    submit.disabled = true;
    showResult('送出中，正在拜訪你的網站檢查反向連結…', false);
    fetch(api + '/submissions', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(data),
    })
      .then(function (r) {
        return r.json().catch(function () { return {}; }).then(function (body) {
          return { ok: r.ok, status: r.status, body: body };
        });
      })
      .then(function (res) {
        if (!res.ok) {
          showResult(res.body.message || res.body.detail || ('送出失敗（HTTP ' + res.status + '）'), true);
          return;
        }
        var b = res.body;
        if (b.state === 'APPROVED') {
          showResult('🎉 偵測到你已經放上本站連結，已自動收錄！重新整理就能在宇宙中看到你。', false);
        } else if (b.backlink === 'FOUND') {
          showResult('✓ 已收到！也偵測到你的反向連結，站長審核後就會出現在宇宙中。', false);
        } else {
          showResult('✓ 已收到申請！目前還沒偵測到本站連結（' + (b.message || '未找到') +
            '）。放上連結後系統會定期重新檢查。', false);
        }
        form.reset();
      })
      .catch(function (err) { showResult('送出失敗：' + err.message, true); })
      .finally(function () { submit.disabled = false; });
  });

  function showResult(text, isError) {
    result.textContent = text;
    result.classList.toggle('is-error', !!isError);
  }
})();
