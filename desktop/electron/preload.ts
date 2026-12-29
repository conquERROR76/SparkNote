import { contextBridge, ipcRenderer } from 'electron';

export interface SparkDesktopAPI {
  isElectron: true;
  loadVault: () => Promise<{ ok: boolean; data?: string | null; error?: string }>;
  saveVault: (json: string) => Promise<{ ok: boolean; error?: string }>;
  exportSpark: (payload: { json: string; passphrase: string; defaultName?: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  importSpark: (payload: { passphrase: string }) => Promise<{ ok: boolean; data?: string; filePath?: string; canceled?: boolean; error?: string }>;
  saveTextFile: (payload: { content: string; defaultName: string; ext: string; filterName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  savePngFile: (payload: { dataUrl: string; defaultName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  exportPdf: (payload: { html: string; defaultName: string }) => Promise<{ ok: boolean; filePath?: string; canceled?: boolean; error?: string }>;
  openExternal: (url: string) => Promise<{ ok: boolean }>;
  notify: (payload: { title: string; body: string }) => Promise<{ ok: boolean }>;
  getAppInfo: () => Promise<{ version: string; platform: string; userData: string }>;
}

const api: SparkDesktopAPI = {
  isElectron: true,
  loadVault: () => ipcRenderer.invoke('vault:load'),
  saveVault: (json) => ipcRenderer.invoke('vault:save', json),
  exportSpark: (payload) => ipcRenderer.invoke('spark:export', payload),
  importSpark: (payload) => ipcRenderer.invoke('spark:import', payload),
  saveTextFile: (payload) => ipcRenderer.invoke('file:saveText', payload),
  savePngFile: (payload) => ipcRenderer.invoke('file:savePng', payload),
  exportPdf: (payload) => ipcRenderer.invoke('file:exportPdf', payload),
  openExternal: (url) => ipcRenderer.invoke('shell:openExternal', url),
  notify: (payload) => ipcRenderer.invoke('notify:show', payload),
  getAppInfo: () => ipcRenderer.invoke('app:info')
};

contextBridge.exposeInMainWorld('sparkDesktop', api);
