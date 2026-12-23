const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('HealthHubDesktop', {
  isElectron: true,
  platform: process.platform,
  signInWithGoogle: (params) => ipcRenderer.invoke('healthhub:google-oauth', params),
  refreshGoogleToken: (params) => ipcRenderer.invoke('healthhub:google-oauth-refresh', params),
  getGoogleAuthStatus: () => ipcRenderer.invoke('healthhub:google-oauth-status'),
  saveGoogleClientSecret: (secret) => ipcRenderer.invoke('healthhub:google-oauth-save-secret', secret),
  clearGoogleTokens: () => ipcRenderer.invoke('healthhub:google-oauth-clear'),
  getOAuthRedirectUri: () => ipcRenderer.invoke('healthhub:google-oauth-redirect-uri'),
  launchPersonalOsApp: (appId) => ipcRenderer.invoke('personalos:launch-app', appId),
  getPersonalOsAppsStatus: () => ipcRenderer.invoke('personalos:apps-status'),
  readPrivateAuth: () => ipcRenderer.invoke('healthhub:read-private-auth'),
  writePrivateAuth: (patch) => ipcRenderer.invoke('healthhub:write-private-auth', patch),
  authorizeStrava: (params) => ipcRenderer.invoke('healthhub:strava-oauth', params),
  getAppMeta: () => ipcRenderer.invoke('healthhub:get-app-meta'),
  installDesktopUpdate: (params) => ipcRenderer.invoke('healthhub:install-desktop-update', params),
  onOtaProgress: (cb) => {
    const handler = (_event, data) => cb(data);
    ipcRenderer.on('healthhub:ota-progress', handler);
    return () => ipcRenderer.removeListener('healthhub:ota-progress', handler);
  },
});
