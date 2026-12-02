var TEMPLATES = [
{ key:'tg', title:'بوت تيليجرام (ردود وأوامر)', desc:'بيرد على /start و/help و/time وأي رسالة. حط التوكن من @BotFather.',
  config:'{\n  "token": "ضع_التوكن_هنا"\n}',
  code:"// بوت تيليجرام بسيط. عدّل الردود زي ما تحب.\ntg.run({\n  commands: {\n    start: function (c) { c.reply('أهلا ' + (c.from.first_name || '') + '! أنا شغال من موبايل صاحبي 🤖\\nاكتب /help'); },\n    help: function (c) { c.reply('الأوامر:\\n/time الوقت دلوقتي\\n/count عدد رسايلك\\n/echo كلام'); },\n    time: function (c) { c.reply(new Date().toLocaleString('ar-EG')); },\n    echo: function (c) { c.reply(c.args.join(' ') || 'اكتب حاجة بعد /echo'); },\n    count: function (c) { var k = 'n_' + c.chat; var n = store.get(k, 0); c.reply('عدد رسايلك: ' + n); }\n  },\n  message: function (c) {\n    var k = 'n_' + c.chat; store.set(k, store.get(k, 0) + 1);\n    c.reply('قلت: ' + c.text);\n  }\n});\n" },
{ key:'monitor', title:'مراقب مواقع (تنبيه لو وقع)', desc:'بيفحص روابط كل فترة ويبعتلك إشعار على الموبايل (وتيليجرام لو حطيت توكن) لو موقع وقع أو رجع.',
  config:'{\n  "urls": ["https://example.com"],\n  "everyMinutes": 5,\n  "token": "",\n  "chatId": ""\n}',
  code:"var down = store.get('down', {});\nloop(function () {\n  config.urls.forEach(function (u) {\n    var ok = false, info = '';\n    try { var r = http.get(u, { timeout: 15000 }); ok = r.status < 500; info = 'HTTP ' + r.status; } catch (e) { info = String(e); }\n    log((ok ? '✔ ' : '✖ ') + u + ' ' + info);\n    if (!ok && !down[u]) { down[u] = Date.now(); store.set('down', down); notify('الموقع واقع', u + ' - ' + info); if (config.token && config.chatId) tg.send(config.chatId, '🔴 واقع: ' + u + '\\n' + info); }\n    if (ok && down[u]) { delete down[u]; store.set('down', down); notify('الموقع رجع', u); if (config.token && config.chatId) tg.send(config.chatId, '🟢 رجع: ' + u); }\n  });\n}, (config.everyMinutes || 5) * 60000);\n" },
{ key:'ping', title:'منبّه (يفتح رابط كل فترة)', desc:'بيعمل طلب لرابط كل X دقيقة (مفيد لإبقاء موقع صاحي أو استدعاء API).',
  config:'{\n  "url": "https://example.com",\n  "everyMinutes": 10\n}',
  code:"loop(function () {\n  var r = http.get(config.url, { timeout: 20000 });\n  log('رد ' + r.status + ' (' + r.text.length + ' حرف)');\n}, (config.everyMinutes || 10) * 60000);\n" },
{ key:'discord', title:'ديسكورد: رسالة مجدولة (Webhook)', desc:'بيبعت رسالة لقناة ديسكورد كل فترة عن طريق Webhook.',
  config:'{\n  "webhook": "https://discord.com/api/webhooks/...",\n  "message": "تذكير: اشرب مية 💧",\n  "everyMinutes": 60\n}',
  code:"loop(function () {\n  discord.send(config.webhook, config.message);\n  log('اتبعتت');\n}, (config.everyMinutes || 60) * 60000);\n" },
{ key:'blank', title:'بوت فاضي (جافاسكريبت)', desc:'ابدأ من الصفر. المتاح: log, sleep, loop, http, store, config, notify, tg, discord.',
  config:'{}', code:"log('البوت بدأ');\nloop(function () {\n  log('شغال ' + new Date().toLocaleTimeString());\n}, 30000);\n" }
];
