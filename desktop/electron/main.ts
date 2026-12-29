import { app, BrowserWindow, dialog, ipcMain, Notification, shell, Menu } from 'electron';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';

let mainWindow: BrowserWindow | null = null;

const VAULT_FILE = 'sparknote-vault.enc';
const KEY_FILE = 'sparknote-vault.key';
const SPARK_MAGIC = Buffer.from('SPARK1', 'utf8'); // 6 bytes

function getVaultPaths() {
  const dir = app.getPath('userData');
  fs.mkdirSync(dir, { recursive: true });
  return {
    dir,
    vaultPath: path.join(dir, VAULT_FILE),
    keyPath: path.join(dir, KEY_FILE)
  };
}

function getOrCreateLocalKey(): Buffer {
  const { keyPath } = getVaultPaths();
  if (fs.existsSync(keyPath)) {
    const raw = fs.readFileSync(keyPath);
    if (raw.length === 32) return raw;
  }
  const key = crypto.randomBytes(32);
  fs.writeFileSync(keyPath, key, { mode: 0o600 });
  return key;
}

function encryptWithKey(plaintext: string, key: Buffer): Buffer {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
  const enc = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return Buffer.concat([iv, tag, enc]);
}

function decryptWithKey(buf: Buffer, key: Buffer): string {
  if (buf.length < 28) throw new Error('Corrupted vault data');
  const iv = buf.subarray(0, 12);
  const tag = buf.subarray(12, 28);
  const enc = buf.subarray(28);
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(enc), decipher.final()]).toString('utf8');
}

function encryptSparkBackup(plaintext: string, passphrase: string): Buffer {
  const salt = crypto.randomBytes(16);
  const key = crypto.scryptSync(passphrase, salt, 32);
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
  const enc = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return Buffer.concat([SPARK_MAGIC, salt, iv, tag, enc]);
}

function decryptSparkBackup(buf: Buffer, passphrase: string): string {
  if (buf.length < 6 + 16 + 12 + 16) throw new Error('Invalid .spark file');
  const magic = buf.subarray(0, 6);
  if (!magic.equals(SPARK_MAGIC)) throw new Error('Unsupported .spark format');
  const salt = buf.subarray(6, 22);
  const iv = buf.subarray(22, 34);
  const tag = buf.subarray(34, 50);
  const enc = buf.subarray(50);
  const key = crypto.scryptSync(passphrase, salt, 32);
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(enc), decipher.final()]).toString('utf8');
}

function createWindow() {
  const iconPath = path.join(__dirname, '..', 'build', 'icon.png');
  mainWindow = new BrowserWindow({
    width: 1380,
    height: 860,
    minWidth: 960,
    minHeight: 620,
    backgroundColor: '#0D0D0F',
    title: 'SparkNote',
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false
    }
  });

  Menu.setApplicationMenu(null);

  const devUrl = process.env.VITE_DEV_SERVER_URL;
  if (devUrl) {
    mainWindow.loadURL(devUrl);
  } else {
    mainWindow.loadFile(path.join(__dirname, '..', 'dist', 'index.html'));
  }

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://') || url.startsWith('http://')) {
      shell.openExternal(url);
    }
    return { action: 'deny' };
  });

  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

// IPC Handlers
ipcMain.handle('vault:load', async () => {
  try {
    const { vaultPath } = getVaultPaths();
    if (!fs.existsSync(vaultPath)) return { ok: true, data: null };
    const key = getOrCreateLocalKey();
    const raw = fs.readFileSync(vaultPath);
    const json = decryptWithKey(raw, key);
    return { ok: true, data: json };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('vault:save', async (_evt, json: string) => {
  try {
    const { vaultPath } = getVaultPaths();
    const key = getOrCreateLocalKey();
    const enc = encryptWithKey(json, key);
    const tmp = `${vaultPath}.tmp`;
    fs.writeFileSync(tmp, enc);
    fs.renameSync(tmp, vaultPath);
    return { ok: true };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('spark:export', async (_evt, payload: { json: string; passphrase: string; defaultName?: string }) => {
  try {
    const res = await dialog.showSaveDialog({
      title: 'Export Encrypted SparkNote Backup (.spark)',
      defaultPath: payload.defaultName || `sparknote-backup-${new Date().toISOString().slice(0, 10)}.spark`,
      filters: [{ name: 'SparkNote Encrypted Backup', extensions: ['spark'] }]
    });
    if (res.canceled || !res.filePath) return { ok: false, canceled: true };
    const enc = encryptSparkBackup(payload.json, payload.passphrase);
    fs.writeFileSync(res.filePath, enc);
    return { ok: true, filePath: res.filePath };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('spark:import', async (_evt, payload: { passphrase: string }) => {
  try {
    const res = await dialog.showOpenDialog({
      title: 'Restore Encrypted SparkNote Backup (.spark)',
      properties: ['openFile'],
      filters: [{ name: 'SparkNote Encrypted Backup', extensions: ['spark'] }]
    });
    if (res.canceled || !res.filePaths.length) return { ok: false, canceled: true };
    const raw = fs.readFileSync(res.filePaths[0]);
    const json = decryptSparkBackup(raw, payload.passphrase);
    return { ok: true, data: json, filePath: res.filePaths[0] };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('file:saveText', async (_evt, payload: { content: string; defaultName: string; ext: string; filterName: string }) => {
  try {
    const res = await dialog.showSaveDialog({
      defaultPath: payload.defaultName,
      filters: [{ name: payload.filterName, extensions: [payload.ext] }]
    });
    if (res.canceled || !res.filePath) return { ok: false, canceled: true };
    fs.writeFileSync(res.filePath, payload.content, 'utf8');
    return { ok: true, filePath: res.filePath };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('file:savePng', async (_evt, payload: { dataUrl: string; defaultName: string }) => {
  try {
    const res = await dialog.showSaveDialog({
      defaultPath: payload.defaultName,
      filters: [{ name: 'PNG Image', extensions: ['png'] }]
    });
    if (res.canceled || !res.filePath) return { ok: false, canceled: true };
    const base64 = payload.dataUrl.replace(/^data:image\/png;base64,/, '');
    fs.writeFileSync(res.filePath, Buffer.from(base64, 'base64'));
    return { ok: true, filePath: res.filePath };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('file:exportPdf', async (_evt, payload: { html: string; defaultName: string }) => {
  try {
    const res = await dialog.showSaveDialog({
      defaultPath: payload.defaultName,
      filters: [{ name: 'PDF Document', extensions: ['pdf'] }]
    });
    if (res.canceled || !res.filePath) return { ok: false, canceled: true };
    const printWin = new BrowserWindow({ show: false, webPreferences: { sandbox: true } });
    await printWin.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(payload.html)}`);
    const pdfBuf = await printWin.webContents.printToPDF({
      printBackground: true,
      pageSize: 'A4',
      margins: { top: 0.5, bottom: 0.5, left: 0.5, right: 0.5 }
    });
    fs.writeFileSync(res.filePath, pdfBuf);
    printWin.close();
    return { ok: true, filePath: res.filePath };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
});

ipcMain.handle('shell:openExternal', async (_evt, url: string) => {
  if (url.startsWith('https://') || url.startsWith('http://')) {
    await shell.openExternal(url);
    return { ok: true };
  }
  return { ok: false };
});

ipcMain.handle('notify:show', async (_evt, payload: { title: string; body: string }) => {
  if (Notification.isSupported()) {
    new Notification({ title: payload.title, body: payload.body }).show();
    return { ok: true };
  }
  return { ok: false };
});

ipcMain.handle('app:info', async () => {
  return {
    version: app.getVersion(),
    platform: process.platform,
    userData: app.getPath('userData')
  };
});

app.whenReady().then(() => {
  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
