const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('HealthHubDesktop', {
  isElectron: true,
  platform: process.platform,
  signInWithGoogle: (params) => ipcRenderer.invoke('healthhub:google-oauth', params),
});
