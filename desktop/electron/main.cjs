const { app, BrowserWindow, Menu, Tray, ipcMain, nativeImage, safeStorage, shell } = require('electron');
const http = require('node:http');
const https = require('node:https');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { execFile, spawn } = require('node:child_process');

const STATIC_PORT = 4183;
const MASTER_SHEET_URL = 'https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID/edit';

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.txt': 'text/plain; charset=utf-8',
};

let mainWindow = null;
let tray = null;
let staticServer = null;
let activeServerPort = STATIC_PORT;
let isQuitting = false;
let isInstallingUpdate = false;
const pendingOAuthFlows = new Map();
const pendingStravaOAuthFlows = new Map();

const OTA_REPO_DOWNLOAD_PREFIX = '/pasitpattha-hue/HealthHub/releases/download/';

function isAllowedOtaDownloadUrl(rawUrl, isRedirect = false) {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) return false;
  let parsed;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    return false;
  }
  if (parsed.protocol !== 'https:') return false;
  const host = parsed.hostname.toLowerCase();
  if (!isRedirect) {
    const pathname = parsed.pathname;
    if (host !== 'github.com') return false;
    if (!pathname.startsWith(OTA_REPO_DOWNLOAD_PREFIX)) return false;
    if (pathname.includes('..')) return false;
    return pathname.toLowerCase().endsWith('.zip');
  }
  return (
    host === 'github.com' ||
    host === 'objects.githubusercontent.com' ||
    host === 'release-assets.githubusercontent.com' ||
    host.endsWith('.githubusercontent.com') ||
    host.endsWith('.github.com')
  );
}

function sendOtaProgress(payload) {
  if (mainWindow && !mainWindow.isDestroyed() && mainWindow.webContents) {
    try {
      mainWindow.webContents.send('healthhub:ota-progress', payload);
    } catch {
      // Ignore send errors during shutdown
    }
  }
}

function downloadFileWithProgress(url, destPath, onProgress, redirectCount = 0) {
  return new Promise((resolve, reject) => {
    if (redirectCount > 6) {
      reject(new Error('Redirect มากเกินไประหว่างดาวน์โหลดอัปเดต'));
      return;
    }
    const isRedirect = redirectCount > 0;
    if (!isAllowedOtaDownloadUrl(url, isRedirect)) {
      reject(new Error('URL ดาวน์โหลดอัปเดตไม่ปลอดภัยหรือไม่อยู่ในแหล่งที่อนุญาต'));
      return;
    }
    const req = https.get(
      url,
      { headers: { 'User-Agent': 'HealthHub-Crystal-Desktop-Updater' } },
      (res) => {
        const status = res.statusCode || 0;
        if ([301, 302, 303, 307, 308].includes(status) && res.headers.location) {
          res.resume();
          let nextUrl;
          try {
            nextUrl = new URL(res.headers.location, url).toString();
          } catch {
            reject(new Error('Redirect URL ของอัปเดตไม่ถูกต้อง'));
            return;
          }
          downloadFileWithProgress(nextUrl, destPath, onProgress, redirectCount + 1)
            .then(resolve)
            .catch(reject);
          return;
        }
        if (status !== 200) {
          res.resume();
          reject(new Error(`ดาวน์โหลดอัปเดตไม่สำเร็จ (HTTP ${status})`));
          return;
        }
        const totalBytes = Number(res.headers['content-length'] || 0) || 0;
        let receivedBytes = 0;
        let lastEmit = 0;
        const out = fs.createWriteStream(destPath);
        const fail = (err) => {
          out.destroy();
          try {
            if (fs.existsSync(destPath)) fs.unlinkSync(destPath);
          } catch {
            // ignore cleanup error
          }
          reject(err);
        };
        res.on('data', (chunk) => {
          receivedBytes += chunk.length;
          const now = Date.now();
          if (now - lastEmit >= 120 || (totalBytes > 0 && receivedBytes >= totalBytes)) {
            lastEmit = now;
            const percent =
              totalBytes > 0 ? Math.min(99, Math.round((receivedBytes / totalBytes) * 100)) : 0;
            onProgress?.({ receivedBytes, totalBytes, percent });
          }
        });
        res.on('error', fail);
        out.on('error', fail);
        out.on('finish', () => {
          out.close(() => {
            onProgress?.({ receivedBytes, totalBytes: totalBytes || receivedBytes, percent: 100 });
            resolve({ destPath, sizeBytes: receivedBytes });
          });
        });
        res.pipe(out);
      }
    );
    req.setTimeout(60000, () => {
      req.destroy(new Error('หมดเวลาเชื่อมต่อระหว่างดาวน์โหลดอัปเดต'));
    });
    req.on('error', (err) => {
      try {
        if (fs.existsSync(destPath)) fs.unlinkSync(destPath);
      } catch {
        // ignore
      }
      reject(err);
    });
  });
}

function extractZipWindows(zipPath, destDir) {
  return new Promise((resolve, reject) => {
    execFile(
      'powershell.exe',
      [
        '-NoProfile',
        '-ExecutionPolicy',
        'Bypass',
        '-Command',
        'Expand-Archive -LiteralPath $env:HH_ZIP -DestinationPath $env:HH_DEST -Force',
      ],
      {
        env: { ...process.env, HH_ZIP: zipPath, HH_DEST: destDir },
        windowsHide: true,
        timeout: 180000,
      },
      (err, _stdout, stderr) => {
        if (err) {
          reject(new Error(`แตกไฟล์อัปเดตไม่สำเร็จ: ${(stderr || err.message || '').trim()}`));
          return;
        }
        resolve();
      }
    );
  });
}

function resolveExtractedPayloadDir(extractDir, expectedExeName) {
  const candidates = expectedExeName ? [expectedExeName, 'HealthHub Crystal.exe'] : ['HealthHub Crystal.exe'];
  if (candidates.some((name) => fs.existsSync(path.join(extractDir, name)))) {
    return extractDir;
  }
  const entries = fs.readdirSync(extractDir, { withFileTypes: true }).filter((e) => e.isDirectory());
  if (entries.length === 1) {
    const nested = path.join(extractDir, entries[0].name);
    if (candidates.some((name) => fs.existsSync(path.join(nested, name)))) {
      return nested;
    }
  }
  return null;
}

const SENSITIVE_AUTH_KEYS = new Set([
  'googleAccessToken',
  'stravaClientSecret',
  'stravaRefreshToken',
  'stravaAccessToken',
  'geminiApiKey',
]);
const ENC_PREFIX = 'enc:v1:';

function canUseSafeStorage() {
  try {
    return Boolean(safeStorage && typeof safeStorage.isEncryptionAvailable === 'function' && safeStorage.isEncryptionAvailable());
  } catch {
    return false;
  }
}

function encryptFieldIfNeeded(key, value) {
  if (!SENSITIVE_AUTH_KEYS.has(key) || typeof value !== 'string' || !value) return value;
  if (value.startsWith(ENC_PREFIX)) return value;
  if (!canUseSafeStorage()) return value;
  try {
    return ENC_PREFIX + safeStorage.encryptString(value).toString('base64');
  } catch {
    return value;
  }
}

function decryptFieldIfNeeded(key, value) {
  if (!SENSITIVE_AUTH_KEYS.has(key) || typeof value !== 'string' || !value) return value;
  if (!value.startsWith(ENC_PREFIX)) return value;
  if (!canUseSafeStorage()) return '';
  try {
    const buf = Buffer.from(value.slice(ENC_PREFIX.length), 'base64');
    return safeStorage.decryptString(buf);
  } catch {
    return '';
  }
}

function getPrivateAuthPath() {
  try {
    return path.join(app.getPath('userData'), 'healthhub-private-auth.json');
  } catch {
    return path.join(__dirname, '..', 'healthhub-private-auth.json');
  }
}

function readRawPrivateAuthDisk() {
  try {
    const filePath = getPrivateAuthPath();
    if (!fs.existsSync(filePath)) return {};
    const raw = JSON.parse(fs.readFileSync(filePath, 'utf8'));
    return raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
  } catch {
    return {};
  }
}

function readPrivateAuthFile() {
  const raw = readRawPrivateAuthDisk();
  const decrypted = {};
  for (const [k, v] of Object.entries(raw)) {
    const val = decryptFieldIfNeeded(k, v);
    if (val !== null && val !== undefined && val !== '') {
      decrypted[k] = val;
    }
  }
  return decrypted;
}

function writePrivateAuthFile(patch) {
  const filePath = getPrivateAuthPath();
  const dir = path.dirname(filePath);
  if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });
  const currentDecrypted = readPrivateAuthFile();
  const nextPlain = { ...currentDecrypted };
  if (patch && typeof patch === 'object') {
    for (const [k, v] of Object.entries(patch)) {
      if (v === null || v === undefined || v === '') {
        delete nextPlain[k];
      } else {
        nextPlain[k] = decryptFieldIfNeeded(k, v);
      }
    }
  }
  const diskPayload = {};
  for (const [k, v] of Object.entries(nextPlain)) {
    diskPayload[k] = encryptFieldIfNeeded(k, v);
  }
  const tmpPath = `${filePath}.tmp`;
  fs.writeFileSync(tmpPath, JSON.stringify(diskPayload, null, 2), 'utf8');
  fs.renameSync(tmpPath, filePath);
  return nextPlain;
}

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
}

app.setAppUserModelId('com.healthhub.crystal.desktop');

function getAssetPath(...segments) {
  return path.join(__dirname, '..', ...segments);
}

function getIconPath(ext = 'ico') {
  return getAssetPath('build', `icon.${ext}`);
}

function loadLocalRuntimeConfig() {
  const candidates = [];
  try {
    candidates.push(path.join(app.getPath('userData'), 'healthhub-local.json'));
  } catch {
    // ignore before ready
  }
  candidates.push(
    path.join(path.dirname(process.execPath), 'healthhub-local.json'),
    path.join(__dirname, '..', 'healthhub-local.json')
  );

  for (const filePath of candidates) {
    try {
      if (fs.existsSync(filePath)) {
        const raw = JSON.parse(fs.readFileSync(filePath, 'utf8'));
        if (raw && typeof raw === 'object') {
          return {
            spreadsheetId: typeof raw.spreadsheetId === 'string' ? raw.spreadsheetId.trim() : '',
            gasUrl: typeof raw.gasUrl === 'string' ? raw.gasUrl.trim() : '',
            googleClientId: typeof raw.googleClientId === 'string' ? raw.googleClientId.trim() : '',
            activeYear: typeof raw.activeYear === 'number' ? raw.activeYear : undefined,
          };
        }
      }
    } catch {
      // ignore malformed local config
    }
  }
  return { spreadsheetId: '', gasUrl: '' };
}

function getMasterSheetUrl() {
  const cfg = loadLocalRuntimeConfig();
  if (cfg.spreadsheetId && cfg.spreadsheetId !== 'YOUR_GOOGLE_SPREADSHEET_ID') {
    return `https://docs.google.com/spreadsheets/d/${cfg.spreadsheetId}/edit`;
  }
  return MASTER_SHEET_URL;
}

function renderOAuthCallbackHtml() {
  return `<!DOCTYPE html>
<html lang="th">
<head>
  <meta charset="UTF-8" />
  <title>HealthHub Google Sign-In</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #0b1120; color: #e2e8f0; display: flex; align-items: center; justify-content: center; min-height: 100vh; margin: 0; }
    .card { background: #1e293b; border: 1px solid #334155; border-radius: 16px; padding: 28px 32px; max-width: 440px; text-align: center; box-shadow: 0 20px 50px rgba(0,0,0,.4); }
    h1 { font-size: 18px; margin: 0 0 10px; color: #38bdf8; }
    p { font-size: 14px; line-height: 1.5; color: #cbd5e1; margin: 0; }
  </style>
</head>
<body>
  <div class="card">
    <h1 id="title">กำลังยืนยันตัวตนกับ HealthHub...</h1>
    <p id="msg">โปรดรอสักครู่ ระบบกำลังส่งสิทธิ์กลับไปยังโปรแกรม HealthHub</p>
  </div>
  <script>
    (function () {
      var hashParams = new URLSearchParams(window.location.hash ? window.location.hash.slice(1) : '');
      var queryParams = new URLSearchParams(window.location.search || '');
      var payload = {
        accessToken: hashParams.get('access_token') || '',
        expiresIn: Number(hashParams.get('expires_in') || 3600),
        state: hashParams.get('state') || queryParams.get('state') || '',
        error: hashParams.get('error') || queryParams.get('error') || '',
        errorDescription: hashParams.get('error_description') || queryParams.get('error_description') || ''
      };
      fetch('/oauth2callback-finish', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      }).then(function () {
        var titleEl = document.getElementById('title');
        var msgEl = document.getElementById('msg');
        if (payload.error) {
          titleEl.textContent = 'การเข้าสู่ระบบไม่สำเร็จ';
          msgEl.textContent = payload.errorDescription || payload.error;
        } else {
          titleEl.textContent = 'เข้าสู่ระบบ Gmail สำเร็จแล้ว!';
          msgEl.textContent = 'สามารถปิดแท็บเบราว์เซอร์นี้ แล้วกลับไปใช้งานโปรแกรม HealthHub ได้ทันทีครับ';
        }
      }).catch(function () {
        document.getElementById('title').textContent = 'เกิดข้อผิดพลาดในการเชื่อมต่อ HealthHub';
        document.getElementById('msg').textContent = 'กรุณาปิดหน้านี้แล้วลองเข้าสู่ระบบใหม่อีกครั้งในโปรแกรม HealthHub';
      });
    })();
  </script>
</body>
</html>`;
}

function renderStravaCallbackHtml(success, message) {
  const esc = (s) => String(s || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  return `<!DOCTYPE html>
<html lang="th">
<head>
  <meta charset="UTF-8" />
  <title>HealthHub Strava Connect</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #0b1120; color: #e2e8f0; display: flex; align-items: center; justify-content: center; min-height: 100vh; margin: 0; }
    .card { background: #1e293b; border: 1px solid #334155; border-radius: 16px; padding: 28px 32px; max-width: 440px; text-align: center; box-shadow: 0 20px 50px rgba(0,0,0,.4); }
    h1 { font-size: 18px; margin: 0 0 10px; color: ${success ? '#fb923c' : '#f87171'}; }
    p { font-size: 14px; line-height: 1.5; color: #cbd5e1; margin: 0; }
  </style>
</head>
<body>
  <div class="card">
    <h1>${success ? 'เชื่อมต่อ Strava สำเร็จแล้ว!' : 'เชื่อมต่อ Strava ไม่สำเร็จ'}</h1>
    <p>${esc(message)}</p>
  </div>
</body>
</html>`;
}

function startStaticServer(distDir) {
  return new Promise((resolve, reject) => {
    const resolvedDistDir = path.resolve(distDir);
    const indexHtmlPath = path.join(resolvedDistDir, 'index.html');

    const server = http.createServer((req, res) => {
      let pathname = '/';
      let reqUrl = null;
      try {
        reqUrl = new URL(req.url || '/', 'http://127.0.0.1');
        pathname = decodeURIComponent(reqUrl.pathname || '/');
      } catch {
        res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('Bad Request');
        return;
      }

      if (req.method === 'POST' && pathname === '/oauth2callback-finish') {
        let rawBody = '';
        let aborted = false;
        req.on('data', (chunk) => {
          rawBody += chunk;
          if (rawBody.length > 16384) {
            aborted = true;
            res.writeHead(413, { 'Content-Type': 'application/json; charset=utf-8' });
            res.end(JSON.stringify({ ok: false }));
            req.destroy();
          }
        });
        req.on('end', () => {
          if (aborted) return;
          try {
            const parsed = JSON.parse(rawBody || '{}');
            const state = typeof parsed.state === 'string' ? parsed.state : '';
            const pending = pendingOAuthFlows.get(state);
            if (pending) {
              clearTimeout(pending.timer);
              pendingOAuthFlows.delete(state);
              if (parsed.error) {
                pending.reject(new Error(parsed.errorDescription || parsed.error));
              } else if (typeof parsed.accessToken === 'string' && parsed.accessToken) {
                pending.resolve({
                  accessToken: parsed.accessToken,
                  expiresIn: typeof parsed.expiresIn === 'number' && parsed.expiresIn > 0 ? parsed.expiresIn : 3600,
                });
              } else {
                pending.reject(new Error('Google did not return an access token'));
              }
              showMainWindow();
            }
          } catch {
            // ignore malformed payload
          }
          res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
          res.end(JSON.stringify({ ok: true }));
        });
        return;
      }

      if (req.method !== 'GET' && req.method !== 'HEAD') {
        res.writeHead(405, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('Method Not Allowed');
        return;
      }

      if (pathname === '/oauth2callback') {
        const html = renderOAuthCallbackHtml();
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
        res.end(req.method === 'HEAD' ? undefined : html);
        return;
      }

      if (pathname === '/strava-oauth-callback') {
        const params = reqUrl ? reqUrl.searchParams : new URLSearchParams();
        const state = params.get('state') || '';
        const code = params.get('code') || '';
        const scope = params.get('scope') || '';
        const error = params.get('error') || '';
        const pending = pendingStravaOAuthFlows.get(state);
        if (pending && req.method === 'GET') {
          clearTimeout(pending.timer);
          pendingStravaOAuthFlows.delete(state);
          if (error) {
            pending.reject(new Error(error === 'access_denied' ? 'ผู้ใช้ยกเลิกการอนุญาต Strava' : error));
          } else if (code) {
            pending.resolve({ code, scope });
          } else {
            pending.reject(new Error('Strava did not return an authorization code'));
          }
          showMainWindow();
        }
        const ok = Boolean(!error && code);
        const msg = ok
          ? 'สามารถปิดแท็บเบราว์เซอร์นี้ แล้วกลับไปใช้งานโปรแกรม HealthHub ได้ทันทีครับ'
          : error || 'ไม่พบรหัสยืนยันจาก Strava กรุณาลองใหม่อีกครั้ง';
        const html = renderStravaCallbackHtml(ok, msg);
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
        res.end(req.method === 'HEAD' ? undefined : html);
        return;
      }

      const normalizedRel = path.posix.normalize(pathname).replace(/^\/+/, '');
      const candidatePath = path.resolve(resolvedDistDir, normalizedRel || 'index.html');

      if (!candidatePath.startsWith(resolvedDistDir + path.sep) && candidatePath !== resolvedDistDir) {
        res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('Forbidden');
        return;
      }

      if (pathname === '/healthhub-local-config.json') {
        const cfg = loadLocalRuntimeConfig();
        res.writeHead(200, {
          'Content-Type': 'application/json; charset=utf-8',
          'Cache-Control': 'no-store',
        });
        res.end(req.method === 'HEAD' ? undefined : JSON.stringify(cfg));
        return;
      }

      let fileToServe = candidatePath;
      let existsAsFile = false;
      try {
        const stat = fs.statSync(fileToServe);
        if (stat.isDirectory()) {
          fileToServe = path.join(fileToServe, 'index.html');
          existsAsFile = fs.existsSync(fileToServe) && fs.statSync(fileToServe).isFile();
        } else if (stat.isFile()) {
          existsAsFile = true;
        }
      } catch {
        existsAsFile = false;
      }

      if (!existsAsFile && !path.extname(pathname) && fs.existsSync(indexHtmlPath)) {
        fileToServe = indexHtmlPath;
        existsAsFile = true;
      }

      if (!existsAsFile) {
        res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('Not Found');
        return;
      }

      const ext = path.extname(fileToServe).toLowerCase();
      const contentType = MIME_TYPES[ext] || 'application/octet-stream';
      res.writeHead(200, { 'Content-Type': contentType });

      if (req.method === 'HEAD') {
        res.end();
        return;
      }

      const stream = fs.createReadStream(fileToServe);
      stream.on('error', () => {
        if (!res.headersSent) {
          res.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
        }
        res.end('Internal Server Error');
      });
      stream.pipe(res);
    });

    const onError = (err) => {
      if (err && err.code === 'EADDRINUSE') {
        server.removeListener('error', onError);
        server.once('error', reject);
        server.listen(0, '127.0.0.1');
      } else {
        reject(err);
      }
    };

    server.once('error', onError);
    server.once('listening', () => {
      server.removeListener('error', onError);
      const addr = server.address();
      const port = typeof addr === 'object' && addr ? addr.port : STATIC_PORT;
      resolve({ server, port });
    });

    server.listen(STATIC_PORT, '127.0.0.1');
  });
}

function showMainWindow() {
  if (!mainWindow || mainWindow.isDestroyed()) return;
  if (mainWindow.isMinimized()) {
    mainWindow.restore();
  }
  mainWindow.show();
  mainWindow.focus();
}

function createWindow(appUrl) {
  const icoPath = getIconPath('ico');
  const pngPath = getIconPath('png');
  const iconPath = fs.existsSync(icoPath) ? icoPath : fs.existsSync(pngPath) ? pngPath : undefined;

  Menu.setApplicationMenu(null);

  mainWindow = new BrowserWindow({
    width: 1360,
    height: 880,
    minWidth: 420,
    minHeight: 620,
    title: 'HealthHub Crystal',
    icon: iconPath,
    autoHideMenuBar: true,
    show: false,
    backgroundColor: '#060911',
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });

  mainWindow.once('ready-to-show', () => {
    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.show();
    }
  });

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    try {
      if (url === 'about:blank') {
        return { action: 'allow' };
      }
      const parsed = new URL(url);
      if (parsed.protocol === 'http:' || parsed.protocol === 'https:') {
        shell.openExternal(url).catch(() => undefined);
      }
    } catch {
      // Ignore malformed URLs
    }
    return { action: 'deny' };
  });

  mainWindow.on('closed', () => {
    mainWindow = null;
  });

  mainWindow.loadURL(appUrl);
}

function createTray() {
  const pngPath = getIconPath('png');
  const icoPath = getIconPath('ico');
  const rawIconPath = fs.existsSync(pngPath) ? pngPath : icoPath;
  if (!fs.existsSync(rawIconPath)) return;

  let trayImage = nativeImage.createFromPath(rawIconPath);
  if (!trayImage.isEmpty()) {
    trayImage = trayImage.resize({ width: 16, height: 16 });
  }

  tray = new Tray(trayImage);
  tray.setToolTip('HealthHub Crystal');

  const contextMenu = Menu.buildFromTemplate([
    {
      label: 'เปิด HealthHub Crystal',
      click: () => showMainWindow(),
    },
    {
      label: 'ซ่อนไปที่ Tray',
      click: () => {
        if (mainWindow && !mainWindow.isDestroyed()) {
          mainWindow.hide();
        }
      },
    },
    {
      label: 'เปิด Google Sheets',
      click: () => {
        shell.openExternal(getMasterSheetUrl()).catch(() => undefined);
      },
    },
    { type: 'separator' },
    {
      label: 'ปิดโปรแกรม (Exit)',
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ]);

  tray.setContextMenu(contextMenu);
  tray.on('double-click', () => showMainWindow());
}

if (gotSingleInstanceLock) {
  app.on('second-instance', () => {
    showMainWindow();
  });

  app.whenReady().then(async () => {
    const distDir = getAssetPath('dist');
    const { server: startedStatic, port } = await startStaticServer(distDir);
    staticServer = startedStatic;
    activeServerPort = port;

    ipcMain.handle('healthhub:google-oauth', async (_event, payload) => {
      const clientId = payload && typeof payload.clientId === 'string' ? payload.clientId.trim() : '';
      const scopes = payload && typeof payload.scopes === 'string' ? payload.scopes.trim() : '';
      if (!clientId || !scopes) {
        throw new Error('กรุณาระบุ Google OAuth Client ID ก่อนเข้าสู่ระบบ');
      }
      const state = crypto.randomBytes(16).toString('hex');
      const redirectUri = `http://127.0.0.1:${activeServerPort}/oauth2callback`;
      const authUrl = new URL('https://accounts.google.com/o/oauth2/v2/auth');
      authUrl.searchParams.set('client_id', clientId);
      authUrl.searchParams.set('redirect_uri', redirectUri);
      authUrl.searchParams.set('response_type', 'token');
      authUrl.searchParams.set('scope', scopes);
      authUrl.searchParams.set('include_granted_scopes', 'true');
      authUrl.searchParams.set('prompt', 'select_account');
      authUrl.searchParams.set('state', state);

      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          pendingOAuthFlows.delete(state);
          reject(new Error('หมดเวลาการเข้าสู่ระบบ Gmail (180 วินาที) กรุณาลองใหม่'));
        }, 180000);
        pendingOAuthFlows.set(state, { resolve, reject, timer });
        shell.openExternal(authUrl.toString()).catch((err) => {
          clearTimeout(timer);
          pendingOAuthFlows.delete(state);
          reject(err);
        });
      });
    });

    ipcMain.handle('healthhub:read-private-auth', async () => {
      return readPrivateAuthFile();
    });

    ipcMain.handle('healthhub:write-private-auth', async (_event, patch) => {
      return writePrivateAuthFile(patch);
    });

    ipcMain.handle('healthhub:strava-oauth', async (_event, payload) => {
      const clientId = payload && typeof payload.clientId === 'string' ? payload.clientId.trim() : '';
      if (!clientId) {
        throw new Error('กรุณาระบุ Strava Client ID ก่อนเชื่อมต่อ');
      }
      const state = crypto.randomBytes(16).toString('hex');
      const redirectUri = `http://127.0.0.1:${activeServerPort}/strava-oauth-callback`;
      const authUrl = new URL('https://www.strava.com/oauth/authorize');
      authUrl.searchParams.set('client_id', clientId);
      authUrl.searchParams.set('response_type', 'code');
      authUrl.searchParams.set('redirect_uri', redirectUri);
      authUrl.searchParams.set('approval_prompt', 'auto');
      authUrl.searchParams.set('scope', 'read,activity:read,activity:read_all');
      authUrl.searchParams.set('state', state);

      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          pendingStravaOAuthFlows.delete(state);
          reject(new Error('หมดเวลาการเชื่อมต่อ Strava (180 วินาที) กรุณาลองใหม่'));
        }, 180000);
        pendingStravaOAuthFlows.set(state, { resolve, reject, timer });
        shell.openExternal(authUrl.toString()).catch((err) => {
          clearTimeout(timer);
          pendingStravaOAuthFlows.delete(state);
          reject(err);
        });
      });
    });

    ipcMain.handle('healthhub:get-app-meta', async () => ({
      version: app.getVersion(),
      isPackaged: app.isPackaged,
      platform: process.platform,
    }));

    ipcMain.handle('healthhub:install-desktop-update', async (_event, payload) => {
      if (isInstallingUpdate) {
        throw new Error('กำลังดาวน์โหลดและติดตั้งอัปเดตอยู่แล้ว');
      }
      if (process.platform !== 'win32') {
        throw new Error('การอัปเดตอัตโนมัติรองรับเฉพาะ Windows');
      }
      if (!app.isPackaged) {
        throw new Error(
          'โหมดพัฒนา (Dev) ไม่รองรับการแทนที่ไฟล์อัตโนมัติ กรุณารัน npm run desktop:build หรือเปิดจาก HealthHub Crystal.exe'
        );
      }
      const downloadUrl =
        payload && typeof payload.downloadUrl === 'string' ? payload.downloadUrl.trim() : '';
      const version =
        payload && typeof payload.version === 'string' ? payload.version.trim() : '';
      if (!isAllowedOtaDownloadUrl(downloadUrl, false)) {
        throw new Error('ลิงก์ไฟล์อัปเดตไม่อยู่ใน GitHub Release ของ HealthHub');
      }

      isInstallingUpdate = true;
      const workDir = path.join(app.getPath('temp'), `healthhub-ota-${Date.now()}`);
      const zipPath = path.join(workDir, 'update.zip');
      const extractDir = path.join(workDir, 'extracted');

      try {
        fs.mkdirSync(extractDir, { recursive: true });
        sendOtaProgress({
          stage: 'downloading',
          percent: 0,
          message: `กำลังดาวน์โหลดอัปเดต${version ? ` v${version}` : ''}...`,
          receivedBytes: 0,
          totalBytes: 0,
        });

        await downloadFileWithProgress(downloadUrl, zipPath, ({ receivedBytes, totalBytes, percent }) => {
          const mbDone = (receivedBytes / (1024 * 1024)).toFixed(1);
          const mbTotal = totalBytes > 0 ? (totalBytes / (1024 * 1024)).toFixed(1) : '?';
          sendOtaProgress({
            stage: 'downloading',
            percent,
            receivedBytes,
            totalBytes,
            message: `กำลังดาวน์โหลด... ${mbDone} / ${mbTotal} MB (${percent}%)`,
          });
        });

        const fd = fs.openSync(zipPath, 'r');
        const magic = Buffer.alloc(4);
        fs.readSync(fd, magic, 0, 4, 0);
        fs.closeSync(fd);
        if (magic[0] !== 0x50 || magic[1] !== 0x4b || magic[2] !== 0x03 || magic[3] !== 0x04) {
          throw new Error('ไฟล์ที่ดาวน์โหลดไม่ใช่ไฟล์ ZIP ที่ถูกต้อง');
        }

        sendOtaProgress({
          stage: 'extracting',
          percent: 100,
          message: 'กำลังแตกไฟล์อัปเดต...',
        });
        await extractZipWindows(zipPath, extractDir);

        const exeName = path.basename(process.execPath);
        const payloadDir = resolveExtractedPayloadDir(extractDir, exeName);
        if (!payloadDir) {
          throw new Error('ไฟล์อัปเดตไม่สมบูรณ์ (ไม่พบ HealthHub Crystal.exe)');
        }

        sendOtaProgress({
          stage: 'applying',
          percent: 100,
          message: 'กำลังติดตั้งและรีสตาร์ทโปรแกรม...',
        });

        const ps1Path = path.join(workDir, 'apply-update.ps1');
        const ps1Content = [
          'param(',
          '  [int]$AppPid,',
          '  [string]$SourceDir,',
          '  [string]$TargetDir,',
          '  [string]$ExeName,',
          '  [string]$TempRoot',
          ')',
          "$ErrorActionPreference = 'SilentlyContinue'",
          'Wait-Process -Id $AppPid -Timeout 30 -ErrorAction SilentlyContinue',
          'Start-Sleep -Milliseconds 900',
          "$robocopyArgs = @($SourceDir, $TargetDir, '/E', '/IS', '/IT', '/R:6', '/W:2', '/XF', 'healthhub-local.json', '/NP', '/NFL', '/NDL', '/NJH', '/NJS')",
          '& robocopy @robocopyArgs | Out-Null',
          '$exePath = Join-Path $TargetDir $ExeName',
          'if (Test-Path -LiteralPath $exePath) {',
          '  Start-Process -FilePath $exePath -WorkingDirectory $TargetDir',
          '}',
          'Start-Sleep -Seconds 2',
          'if ($TempRoot -and (Test-Path -LiteralPath $TempRoot)) {',
          '  Remove-Item -LiteralPath $TempRoot -Recurse -Force -ErrorAction SilentlyContinue',
          '}',
        ].join('\r\n');
        fs.writeFileSync(ps1Path, ps1Content, 'utf8');

        const child = spawn(
          'powershell.exe',
          [
            '-NoProfile',
            '-ExecutionPolicy',
            'Bypass',
            '-WindowStyle',
            'Hidden',
            '-File',
            ps1Path,
            '-AppPid',
            String(process.pid),
            '-SourceDir',
            payloadDir,
            '-TargetDir',
            path.dirname(process.execPath),
            '-ExeName',
            exeName,
            '-TempRoot',
            workDir,
          ],
          { detached: true, stdio: 'ignore', windowsHide: true }
        );
        child.unref();

        setTimeout(() => {
          isQuitting = true;
          app.quit();
        }, 400);

        return { started: true, version };
      } catch (err) {
        const message = err instanceof Error ? err.message : 'อัปเดตอัตโนมัติไม่สำเร็จ';
        sendOtaProgress({
          stage: 'error',
          percent: 0,
          message,
        });
        try {
          if (fs.existsSync(workDir)) {
            fs.rmSync(workDir, { recursive: true, force: true });
          }
        } catch {
          // ignore cleanup failure
        }
        isInstallingUpdate = false;
        throw err;
      }
    });

    createTray();
    createWindow(`http://127.0.0.1:${port}`);
  });

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin' || isQuitting) {
      app.quit();
    }
  });

  app.on('before-quit', () => {
    isQuitting = true;
    for (const entry of pendingOAuthFlows.values()) {
      clearTimeout(entry.timer);
    }
    pendingOAuthFlows.clear();
    for (const entry of pendingStravaOAuthFlows.values()) {
      clearTimeout(entry.timer);
    }
    pendingStravaOAuthFlows.clear();
    if (tray) {
      tray.destroy();
      tray = null;
    }
    if (staticServer) {
      try {
        staticServer.close();
      } catch {
        // Ignore close errors
      }
      staticServer = null;
    }
  });
}
