(function () {
  if (window.__markazAndroidBridgeInstalled) return;
  window.__markazAndroidBridgeInstalled = true;

  var bridge = window.AndroidBridge;
  if (!bridge) return;

  // 0. Disable Service Worker caching inside Android APK (assets are already local)
  try {
    if (navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
      navigator.serviceWorker.getRegistrations().then(function (regs) {
        regs.forEach(function (r) { r.unregister(); });
      });
    }
    if (window.caches && caches.keys) {
      caches.keys().then(function (keys) {
        keys.forEach(function (k) { caches.delete(k); });
      });
    }
  } catch (e) {}


  // 1. Native Notification polyfill for WebView
  function AndroidNotification(title, options) {
    options = options || {};
    var body = options.body || '';
    var tag = options.tag || '';
    var channel = 'general';
    var combined = (title + ' ' + body).toLowerCase();
    if (combined.indexOf('رسالة') !== -1 || combined.indexOf('محادث') !== -1) {
      channel = 'messages';
    } else if (combined.indexOf('واجب') !== -1 || combined.indexOf('مسابق') !== -1 || combined.indexOf('فرسان') !== -1) {
      channel = 'assignments';
    } else if (combined.indexOf('يومي') !== -1 || combined.indexOf('تسميع') !== -1 || combined.indexOf('حضور') !== -1 || combined.indexOf('حفظ') !== -1) {
      channel = 'daily_records';
    }
    try {
      bridge.showNotification(String(title || 'مركز الكتاب'), String(body), channel, String(tag));
    } catch (e) {}
  }

  Object.defineProperty(AndroidNotification, 'permission', {
    get: function () {
      try {
        return bridge.hasNotificationPermission() ? 'granted' : 'default';
      } catch (e) {
        return 'default';
      }
    }
  });

  AndroidNotification.requestPermission = function (cb) {
    return new Promise(function (resolve) {
      try {
        bridge.requestNotificationPermission();
        var perm = bridge.hasNotificationPermission() ? 'granted' : 'default';
        if (typeof cb === 'function') cb(perm);
        resolve(perm);
      } catch (e) {
        if (typeof cb === 'function') cb('denied');
        resolve('denied');
      }
    });
  };

  window.Notification = AndroidNotification;

  // 2. App Badge & Share bridges
  if (navigator) {
    navigator.setAppBadge = function (count) {
      try { bridge.updateBadgeCount(Number(count || 0)); } catch (e) {}
      return Promise.resolve();
    };
    navigator.clearAppBadge = function () {
      try { bridge.updateBadgeCount(0); } catch (e) {}
      return Promise.resolve();
    };

    var origShare = navigator.share ? navigator.share.bind(navigator) : null;
    navigator.share = function (data) {
      data = data || {};
      try {
        bridge.shareText(String(data.title || ''), String(data.text || ''), String(data.url || ''));
        return Promise.resolve();
      } catch (e) {
        if (origShare) return origShare(data);
        return Promise.reject(e);
      }
    };
  }

  // 3. Intercept blob: and data: <a download> clicks
  document.addEventListener('click', function (ev) {
    var el = ev.target && ev.target.closest ? ev.target.closest('a[download]') : null;
    if (!el) return;
    var href = el.getAttribute('href') || el.href || '';
    var fileName = el.getAttribute('download') || ('markaz_export_' + Date.now());
    if (href.indexOf('blob:') === 0) {
      ev.preventDefault();
      fetch(href)
        .then(function (r) { return r.blob(); })
        .then(function (blob) {
          var reader = new FileReader();
          reader.onloadend = function () {
            try {
              bridge.saveAndShareBase64(String(reader.result || ''), fileName, blob.type || 'application/octet-stream', false);
            } catch (e) {}
          };
          reader.readAsDataURL(blob);
        })
        .catch(function () {});
    } else if (href.indexOf('data:') === 0) {
      ev.preventDefault();
      var mime = (href.match(/^data:([^;]+);/) || [])[1] || 'application/octet-stream';
      try {
        bridge.saveAndShareBase64(href, fileName, mime, false);
      } catch (e) {}
    }
  }, true);

  // 4. Hook toast() for daily saves, assignments, and messages
  var lastNotifText = '';
  var lastNotifTime = 0;
  function maybeNotifyFromToast(msg) {
    if (!msg) return;
    var text = String(msg).replace(/<[^>]*>/g, '').trim();
    if (!text) return;
    var now = Date.now();
    if (text === lastNotifText && now - lastNotifTime < 4000) return;

    var channel = null;
    var title = 'مركز الكتاب للتحفيظ';
    if (text.indexOf('تم الحفظ') !== -1 || text.indexOf('التسجيل اليومي') !== -1 || text.indexOf('إنهاء اليوم') !== -1 || text.indexOf('الحضور') !== -1 || text.indexOf('التسميع') !== -1) {
      channel = 'daily_records';
      title = 'التسجيل اليومي';
    } else if (text.indexOf('واجب') !== -1 || text.indexOf('مسابقة') !== -1) {
      channel = 'assignments';
      title = 'الواجبات والمسابقات';
    } else if (text.indexOf('رسالة') !== -1) {
      channel = 'messages';
      title = 'رسالة جديدة';
    }

    if (channel) {
      lastNotifText = text;
      lastNotifTime = now;
      try { bridge.showNotification(title, text, channel, channel); } catch (e) {}
    }
  }

  // 5. Arabic Alef/Hamza normalization for BOTH username & password (أ إ آ ٱ <-> ا)
  function alefVariants(val) {
    var list = [];
    if (!val) return list;
    var s = String(val);
    function add(v) {
      if (v && list.indexOf(v) === -1) list.push(v);
    }
    add(s);
    var plain = s.replace(/[أإآٱ]/g, 'ا');
    add(plain);
    add(plain.replace(/(^|\s)ا/g, '$1أ'));
    add(plain.replace(/(^|\s)ا/g, '$1إ'));
    add(plain.replace(/ا/g, 'أ'));
    return list;
  }

  function installHooks() {
    if (typeof window.toast === 'function' && !window.toast.__markazHooked) {
      var origToast = window.toast;
      window.toast = function (msg) {
        maybeNotifyFromToast(msg);
        return origToast.apply(this, arguments);
      };
      window.toast.__markazHooked = true;
    }
    if (typeof window.toast2 === 'function' && !window.toast2.__markazHooked) {
      var origToast2 = window.toast2;
      window.toast2 = function (msg) {
        maybeNotifyFromToast(msg);
        return origToast2.apply(this, arguments);
      };
      window.toast2.__markazHooked = true;
    }
    if (typeof window._rpc === 'function' && !window._rpc.__markazAlefHooked) {
      var origRpc = window._rpc;
      window._rpc = async function (name, args) {
        var res = await origRpc.apply(this, arguments);
        if (name === 'app_login' && (!res || !res.ok) && args && args.p_username && args.p_password) {
          var uVars = alefVariants(args.p_username);
          var pVars = alefVariants(args.p_password);
          for (var i = 0; i < uVars.length; i++) {
            for (var j = 0; j < pVars.length; j++) {
              if (i === 0 && j === 0) continue;
              try {
                var retryArgs = Object.assign({}, args, {
                  p_username: uVars[i],
                  p_password: pVars[j]
                });
                var retryRes = await origRpc.call(this, name, retryArgs);
                if (retryRes && retryRes.ok) {
                  return retryRes;
                }
              } catch (e) {}
            }
          }
        }
        return res;
      };
      window._rpc.__markazAlefHooked = true;
    }
  }

  // 6. Build live summary for the persistent notification
  var lastSummaryKey = '';
  function updateLiveStatusSummary() {
    try {
      if (typeof _currentUser === 'undefined' || !_currentUser) return;
      var uName = _currentUser.name || _currentUser.username || 'مركز الكتاب';
      var uRole = _currentUser.role || '';
      var parts = [];

      var compEl = document.querySelector('.cu-rank, .sp-comp-card, #spCompSummary, [data-comp-summary]');
      if (compEl && compEl.textContent) {
        var txt = compEl.textContent.replace(/\s+/g, ' ').trim();
        if (txt) parts.push('' + txt.slice(0, 60));
      }

      var recEl = document.querySelector('#spLastRec, .sp-last-rec, .last-recitation');
      if (recEl && recEl.textContent) {
        var rtxt = recEl.textContent.replace(/\s+/g, ' ').trim();
        if (rtxt) parts.push('' + rtxt.slice(0, 60));
      }

      var cN = (typeof NT !== 'undefined' && NT) ? Number(NT.chatUnread || 0) : 0;
      var aN = (typeof NT !== 'undefined' && NT) ? Number(NT.asgPending || 0) : 0;

      if (cN > 0) parts.push('رسائل: ' + cN);
      if (aN > 0) parts.push('واجبات: ' + aN);

      if (parts.length === 0) {
        parts.push(uRole === 'student' ? 'متابعة الحفظ والمسابقات نشطة' : '📋 متابعة الحلقة والرسائل نشطة');
      }

      var title = uName + ' • مركز الكتاب';
      var body = parts.join('  |  ');
      var key = title + '::' + body;
      if (key !== lastSummaryKey) {
        lastSummaryKey = key;
        bridge.updateStatusSummary(title, body);
      }
    } catch (e) {}
  }

  // 7. Sync auth session & poll NT every 5s when foregrounded
  var lastSyncedToken = '';
  var prevAsgCount = null;

  function syncSessionToAndroid() {
    try {
      var token = (typeof _authToken !== 'undefined' && _authToken) ? String(_authToken) : '';
      var userRole = (typeof _currentUser !== 'undefined' && _currentUser && _currentUser.role) ? String(_currentUser.role) : '';
      var sUrl = (typeof SUPABASE_URL !== 'undefined') ? String(SUPABASE_URL) : '';
      var sKey = (typeof SUPABASE_KEY !== 'undefined') ? String(SUPABASE_KEY) : '';

      if (token && sUrl && sKey) {
        if (token !== lastSyncedToken) {
          lastSyncedToken = token;
          bridge.syncAuthSession(sUrl, sKey, token, userRole);
        }
        if (typeof window.notifyTick === 'function') {
          window.notifyTick(false);
        }
        if (typeof NT !== 'undefined' && NT) {
          var cN = Number(NT.chatUnread || 0);
          var aN = Number(NT.asgPending || 0);
          if (prevAsgCount !== null && aN > prevAsgCount) {
            var firstTitle = (NT.asgItems && NT.asgItems[0] && NT.asgItems[0].title) ? NT.asgItems[0].title : '';
            var asgBody = firstTitle ? ('هناك واجب جديد: ' + firstTitle) : ('هناك واجب جديد بانتظار التنفيذ (' + aN + ')');
            bridge.showNotification('واجب جديد', asgBody, 'assignments', 'asg_new');
          }
          prevAsgCount = aN;
          bridge.updateNotifiedCounts(cN, aN);
        }
        updateLiveStatusSummary();
      } else if (lastSyncedToken && !token) {
        lastSyncedToken = '';
        prevAsgCount = null;
        lastSummaryKey = '';
        bridge.clearAuthSession();
      }
    } catch (e) {}
  }

  // 8. Open native Android settings via long-press on header/logo or two-finger tap
  var pressTimer = null;
  document.addEventListener('touchstart', function (ev) {
    var target = ev.target;
    if (!target || !target.closest) return;
    var inHeader = target.closest('header, .hdr, .sp-hdr, #hdrLogo, .app-logo, [data-act="settings"], .gear-btn');
    if (inHeader || ev.touches && ev.touches.length === 2) {
      pressTimer = setTimeout(function () {
        try { bridge.openNativeSettings(); } catch (e) {}
      }, 650);
    }
  }, { passive: true });
  document.addEventListener('touchend', function () {
    if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
  }, { passive: true });
  document.addEventListener('touchmove', function () {
    if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
  }, { passive: true });

  installHooks();
  syncSessionToAndroid();
  setInterval(function () {
    installHooks();
    syncSessionToAndroid();
  }, 5000);
})();
