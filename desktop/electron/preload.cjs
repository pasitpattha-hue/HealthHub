const { contextBridge } = require('electron');

contextBridge.exposeInMainWorld('HealthHubDesktop', {
  isElectron: true,
  platform: process.platform,
});
