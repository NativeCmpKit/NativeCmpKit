package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

/** Shared by the built-in page, trusted-page injection and the HTML file testers can host in HTTPS. */
internal val cameraDiagnosticScript = """
(function () {
  if (window.__nckCamera) { return 'diagnostics already installed'; }
  const panel = document.createElement('section');
  panel.id = 'nck-camera-panel';
  panel.style.cssText = 'padding:12px;background:#f3f6ff;color:#172440;font:16px sans-serif';
  panel.innerHTML = '<h2>NativeCmpKit camera diagnostics</h2>' +
    '<p>File-input rear: <input id="nck-rear" type="file" accept="image/*" capture="environment"></p>' +
    '<p>File-input front: <input id="nck-front" type="file" accept="image/*" capture="user"></p>' +
    '<p><button id="nck-video-rear">getUserMedia rear</button> <button id="nck-video-front">getUserMedia front</button> <button id="nck-stop">Stop video</button></p>' +
    '<video id="nck-video" playsinline autoplay muted style="width:100%;max-height:220px;background:#111"></video>' +
    '<pre id="nck-log" style="white-space:pre-wrap;font-size:12px"></pre>';
  document.body.prepend(panel);
  let stream = null;
  let sequence = 0;
  let requestGeneration = 0;
  const events = [];
  function log(kind, detail) {
    events.push({ sequence: ++sequence, timestamp: new Date().toISOString(), kind: kind, detail: String(detail).slice(0, 240) });
    if (events.length > 60) events.shift();
    document.getElementById('nck-log').textContent = JSON.stringify(events.slice(-8), null, 2);
  }
  function stop() {
    requestGeneration++;
    if (stream) stream.getTracks().forEach(function (track) { track.stop(); });
    stream = null;
    document.getElementById('nck-video').srcObject = null;
    log('video-stopped', 'All owned media tracks stopped');
  }
  async function start(facing) {
    stop();
    if (!window.isSecureContext || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      log('feature-unavailable', 'getUserMedia needs a trusted HTTPS secure context. The built-in HTML page is not HTTPS evidence.');
      return;
    }
    const generation = requestGeneration;
    try {
      log('video-request', facing);
      const acquired = await navigator.mediaDevices.getUserMedia({ video: { facingMode: facing }, audio: false });
      if (generation !== requestGeneration) {
        acquired.getTracks().forEach(function (track) { track.stop(); });
        log('late-video-result', 'Disposed/replaced request; tracks stopped');
        return;
      }
      stream = acquired;
      const video = document.getElementById('nck-video');
      video.srcObject = stream;
      await video.play();
      log('video-playing', facing + '; tracks=' + stream.getVideoTracks().length + '; dimensions=' + video.videoWidth + 'x' + video.videoHeight);
      stream.getVideoTracks().forEach(function (track) { track.onended = function () { log('track-ended', facing); }; });
    } catch (error) {
      if (generation !== requestGeneration) return;
      log('video-error', error.name + ': ' + error.message);
      stop();
    }
  }
  ['rear', 'front'].forEach(function (side) {
    const input = document.getElementById('nck-' + side);
    input.addEventListener('change', function () {
      const file = input.files && input.files[0];
      log('file-input', side + ': ' + (file ? 'type=' + file.type + ' bytes=' + file.size : 'no file'));
      input.value = ''; // permit a repeated capture; never read or export image data/file names
    });
    input.addEventListener('cancel', function () { log('file-cancel', side); });
  });
  document.getElementById('nck-video-rear').onclick = function () { start('environment'); };
  document.getElementById('nck-video-front').onclick = function () { start('user'); };
  document.getElementById('nck-stop').onclick = stop;
  window.addEventListener('pagehide', stop);
  window.__nckCamera = {
    stop: stop,
    snapshot: function () { return { secureContext: window.isSecureContext, getUserMediaAvailable: !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia), sequence: sequence, events: events.slice(-8) }; }
  };
  log('features', 'secureContext=' + window.isSecureContext + '; getUserMedia=' + !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia));
  return 'diagnostics installed; use the in-page controls for a genuine user gesture';
})()
""".trimIndent()

internal val cameraDiagnosticHtml = """
<!doctype html>
<html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta charset="utf-8"><title>NativeCmpKit physical camera diagnostics</title></head>
<body><script>$cameraDiagnosticScript</script></body></html>
""".trimIndent()

internal fun isTrustedHttpsUrl(value: String): Boolean {
    val trimmed = value.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true) || trimmed.any { it.isWhitespace() }) return false
    val authority = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.isNotBlank() && !authority.contains('@') && authority != ":" && !authority.startsWith(':')
}
