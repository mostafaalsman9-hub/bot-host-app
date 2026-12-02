var config = JSON.parse(__cfg);
function log() { var a = []; for (var i = 0; i < arguments.length; i++) { var x = arguments[i]; a.push(x !== null && typeof x === 'object' ? JSON.stringify(x) : String(x)); } __h.log(a.join(' ')); }
var console = { log: log, error: log, warn: log, info: log };
function sleep(ms) { __h.sleep(ms); }
function notify(title, text) { __h.notify(String(title), text === undefined ? '' : String(text)); }
var http = (function () {
  function enc(o) { var p = []; for (var k in o) p.push(encodeURIComponent(k) + '=' + encodeURIComponent(o[k])); return p.join('&'); }
  function request(method, url, opts) {
    opts = opts || {}; var headers = {}; var k;
    for (k in (opts.headers || {})) headers[k] = opts.headers[k];
    var body = opts.body;
    if (opts.json !== undefined) { body = JSON.stringify(opts.json); if (!headers['Content-Type']) headers['Content-Type'] = 'application/json'; }
    else if (opts.form) { body = enc(opts.form); if (!headers['Content-Type']) headers['Content-Type'] = 'application/x-www-form-urlencoded'; }
    if (opts.query) url += (String(url).indexOf('?') < 0 ? '?' : '&') + enc(opts.query);
    var hs = []; for (k in headers) hs.push(k + ': ' + headers[k]);
    var r = __h.http(method, String(url), hs.join('\n'), (body === undefined || body === null) ? null : String(body), opts.timeout || 30000);
    var res = { status: Number(r.status), ok: r.status >= 200 && r.status < 300, text: String(r.body), headersText: String(r.headers) };
    res.json = function () { return JSON.parse(res.text); };
    return res;
  }
  return {
    request: request,
    get: function (u, o) { return request('GET', u, o); },
    post: function (u, o) { return request('POST', u, o); },
    put: function (u, o) { return request('PUT', u, o); },
    del: function (u, o) { return request('DELETE', u, o); }
  };
})();
var store = {
  get: function (k, def) { var v = __h.kvGet(String(k)); if (v === null || v === undefined) return def; try { return JSON.parse(String(v)); } catch (e) { return def; } },
  set: function (k, v) { __h.kvSet(String(k), JSON.stringify(v)); },
  del: function (k) { __h.kvSet(String(k), null); }
};
// loop(fn, everyMs): يشغّل الدالة كل فترة للأبد، وأي خطأ بيتسجل من غير ما البوت يقف
function loop(fn, everyMs) {
  while (true) {
    var t0 = Date.now();
    try { fn(); } catch (e) { log('خطأ: ' + e); }
    var left = everyMs - (Date.now() - t0);
    sleep(left > 100 ? left : 100);
  }
}
var tg = {
  call: function (method, params, timeoutMs) {
    if (!config.token) throw new Error('حط التوكن في إعدادات البوت: {"token":"..."}');
    var r = http.post('https://api.telegram.org/bot' + config.token + '/' + method, { json: params || {}, timeout: timeoutMs || 30000 });
    var j; try { j = r.json(); } catch (e) { throw new Error('رد غير مفهوم من تيليجرام (' + r.status + ')'); }
    if (!j.ok) throw new Error('تيليجرام: ' + (j.description || r.status));
    return j.result;
  },
  send: function (chatId, text, extra) { var p = { chat_id: chatId, text: String(text) }; if (extra) for (var k in extra) p[k] = extra[k]; return tg.call('sendMessage', p); },
  // handlers: { commands: {start: fn(ctx)}, message: fn(ctx), callback: fn(ctx) }
  run: function (handlers) {
    var me = tg.call('getMe'); log('متصل كـ @' + me.username);
    var offset = store.get('__tg_offset', 0);
    var fails = 0;
    while (true) {
      var ups;
      try { ups = tg.call('getUpdates', { offset: offset, timeout: 25, allowed_updates: ['message', 'callback_query'] }, 40000); fails = 0; }
      catch (e) { fails++; log('فشل الاتصال: ' + e); sleep(Math.min(30000, 2000 * fails)); continue; }
      for (var i = 0; i < ups.length; i++) {
        var u = ups[i]; offset = u.update_id + 1; store.set('__tg_offset', offset);
        try { tg._dispatch(u, handlers); } catch (e2) { log('خطأ في المعالج: ' + e2); }
      }
    }
  },
  _dispatch: function (u, h) {
    var m = u.message || null, cq = u.callback_query || null;
    var chat = m ? m.chat.id : (cq && cq.message ? cq.message.chat.id : null);
    var ctx = { update: u, message: m, callback: cq, chat: chat, from: (m || cq || {}).from, text: m && m.text ? m.text : '', args: [],
      reply: function (t, extra) { return tg.send(chat, t, extra); } };
    if (cq) { if (h.callback) h.callback(ctx); tg.call('answerCallbackQuery', { callback_query_id: cq.id }); return; }
    if (!m) return;
    if (ctx.text.charAt(0) === '/' && h.commands) {
      var parts = ctx.text.split(/\s+/); var cmd = parts[0].substring(1).split('@')[0].toLowerCase(); ctx.args = parts.slice(1);
      if (h.commands[cmd]) { h.commands[cmd](ctx); return; }
    }
    if (h.message) h.message(ctx);
  }
};
var discord = { send: function (webhookUrl, content) { var r = http.post(webhookUrl, { json: { content: String(content) } }); if (!r.ok) throw new Error('ديسكورد ' + r.status + ': ' + r.text); return r; } };
