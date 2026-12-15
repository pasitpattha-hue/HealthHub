const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('HealthHubDesktop', {
  isElectron: true,
  platform: process.platform,
  signInWithGoogle: (params) => ipcRenderer.invoke('healthhub:google-oauth', params),
  readPrivateAuth: () => ipcRenderer.invoke('healthhub:read-private-auth'),
  writePrivateAuth: (patch) => ipcRenderer.invoke('healthhub:write-private-auth', patch),
  authorizeStrava: (params) => ipcRenderer.invoke('healthhub:strava-oauth', params),
});
