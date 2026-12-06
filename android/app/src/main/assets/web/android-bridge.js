(function () {
  if (window.__markazAndroidBridgeInstalled) return;
  window.__markazAndroidBridgeInstalled = true;

  var bridge = window.AndroidBridge;
  if (!bridge) return;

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

  // 2. App Badge bridge
  if (navigator) {
    navigator.setAppBadge = function (count) {
      try { bridge.updateBadgeCount(Number(count || 0)); } catch (e) {}
      return Promise.resolve();
    };
    navigator.clearAppBadge = function () {
      try { bridge.updateBadgeCount(0); } catch (e) {}
      return Promise.resolve();
    };

    // 3. Native Share bridge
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

  // 4. Intercept blob: and data: <a download> clicks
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

  // 5. Hook toast() to emit native Android notifications for daily saves, assignments, and messages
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

  function installToastHook() {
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
  }

  installToastHook();
  setTimeout(installToastHook, 1500);
  setTimeout(installToastHook, 4000);
})();
