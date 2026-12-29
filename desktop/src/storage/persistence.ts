import { AppState, Note } from '../types';
import { createInitialState } from '../data/seed';

const LOCAL_STORAGE_KEY = 'sparknote_desktop_vault_v1';

export async function loadAppState(): Promise<AppState> {
  try {
    if (window.sparkDesktop?.isElectron) {
      const res = await window.sparkDesktop.loadVault();
      if (res.ok && res.data) {
        const parsed = JSON.parse(res.data) as AppState;
        if (parsed && Array.isArray(parsed.notes)) return parsed;
      }
    } else {
      const raw = localStorage.getItem(LOCAL_STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw) as AppState;
        if (parsed && Array.isArray(parsed.notes)) return parsed;
      }
    }
  } catch (err) {
    console.warn('Failed to load saved state, using initial seed:', err);
  }
  return createInitialState();
}

export async function saveAppState(state: AppState): Promise<void> {
  const json = JSON.stringify(state);
  if (window.sparkDesktop?.isElectron) {
    await window.sparkDesktop.saveVault(json);
  } else {
    try {
      localStorage.setItem(LOCAL_STORAGE_KEY, json);
    } catch (err) {
      console.warn('localStorage quota exceeded:', err);
    }
  }
}

export function openExternalUrl(url: string): void {
  if (window.sparkDesktop?.isElectron) {
    window.sparkDesktop.openExternal(url);
  } else {
    window.open(url, '_blank', 'noopener,noreferrer');
  }
}

export function showDesktopNotification(title: string, body: string): void {
  if (window.sparkDesktop?.isElectron) {
    window.sparkDesktop.notify({ title, body });
  } else if ('Notification' in window && Notification.permission === 'granted') {
    new Notification(title, { body });
  }
}

export function htmlToMarkdown(note: Note): string {
  const tmp = document.createElement('div');
  tmp.innerHTML = note.bodyHtml;
  const lines: string[] = [`# ${note.title || 'Untitled Note'}`, ''];

  const walk = (node: ChildNode): string => {
    if (node.nodeType === Node.TEXT_NODE) {
      return node.textContent || '';
    }
    if (node.nodeType !== Node.ELEMENT_NODE) return '';
    const el = node as HTMLElement;
    const tag = el.tagName.toLowerCase();
    const inner = Array.from(el.childNodes).map(walk).join('');
    switch (tag) {
      case 'h1':
        return `# ${inner}\n\n`;
      case 'h2':
        return `## ${inner}\n\n`;
      case 'h3':
        return `### ${inner}\n\n`;
      case 'strong':
      case 'b':
        return `**${inner}**`;
      case 'em':
      case 'i':
        return `*${inner}*`;
      case 's':
      case 'strike':
      case 'del':
        return `~~${inner}~~`;
      case 'code':
        return `\`${inner}\``;
      case 'blockquote':
        return `> ${inner.trim()}\n\n`;
      case 'li':
        return `- ${inner.trim()}\n`;
      case 'ul':
      case 'ol':
        return `${inner}\n`;
      case 'br':
        return '\n';
      case 'p':
      case 'div':
        return `${inner}\n\n`;
      default:
        return inner;
    }
  };

  lines.push(Array.from(tmp.childNodes).map(walk).join('').trim());
  return lines.join('\n').replace(/\n{3,}/g, '\n\n');
}

export function buildExportHtml(note: Note): string {
  const safeTitle = (note.title || 'SparkNote').replace(/[<>]/g, '');
  return `<!doctype html>
<html>
<head>
  <meta charset="utf-8" />
  <title>${safeTitle}</title>
  <style>
    body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Inter, sans-serif; max-width: 780px; margin: 40px auto; padding: 0 24px; color: #17171B; line-height: 1.65; }
    h1 { border-bottom: 2px solid #FFDD00; padding-bottom: 8px; }
    blockquote { border-left: 4px solid #FFDD00; margin: 16px 0; padding: 6px 16px; background: #f8f8fa; }
    code { background: #f1f1f5; padding: 2px 6px; border-radius: 4px; font-family: monospace; }
    mark { background: #FFDD00; padding: 1px 3px; border-radius: 3px; }
  </style>
</head>
<body>
  <h1>${safeTitle}</h1>
  ${note.bodyHtml}
</body>
</html>`;
}

function downloadBlob(content: string | Blob, filename: string, mime = 'text/plain;charset=utf-8') {
  const blob = content instanceof Blob ? content : new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export async function exportNoteMarkdown(note: Note): Promise<boolean> {
  const md = htmlToMarkdown(note);
  const base = (note.title || 'sparknote').replace(/[^\w\u00C0-\u024F\u0400-\u04FF\u0600-\u06FF-]+/g, '_').slice(0, 48);
  if (window.sparkDesktop?.isElectron) {
    const res = await window.sparkDesktop.saveTextFile({
      content: md,
      defaultName: `${base}.md`,
      ext: 'md',
      filterName: 'Markdown'
    });
    return Boolean(res.ok);
  }
  downloadBlob(md, `${base}.md`, 'text/markdown;charset=utf-8');
  return true;
}

export async function exportNoteHtml(note: Note): Promise<boolean> {
  const html = buildExportHtml(note);
  const base = (note.title || 'sparknote').replace(/[^\w\u00C0-\u024F\u0400-\u04FF\u0600-\u06FF-]+/g, '_').slice(0, 48);
  if (window.sparkDesktop?.isElectron) {
    const res = await window.sparkDesktop.saveTextFile({
      content: html,
      defaultName: `${base}.html`,
      ext: 'html',
      filterName: 'HTML Document'
    });
    return Boolean(res.ok);
  }
  downloadBlob(html, `${base}.html`, 'text/html;charset=utf-8');
  return true;
}

export async function exportNotePdf(note: Note): Promise<boolean> {
  const html = buildExportHtml(note);
  const base = (note.title || 'sparknote').replace(/[^\w\u00C0-\u024F\u0400-\u04FF\u0600-\u06FF-]+/g, '_').slice(0, 48);
  if (window.sparkDesktop?.isElectron) {
    const res = await window.sparkDesktop.exportPdf({ html, defaultName: `${base}.pdf` });
    return Boolean(res.ok);
  }
  const w = window.open('', '_blank');
  if (w) {
    w.document.write(html);
    w.document.close();
    w.print();
  }
  return true;
}

export async function exportPngDataUrl(dataUrl: string, defaultName: string): Promise<boolean> {
  if (window.sparkDesktop?.isElectron) {
    const res = await window.sparkDesktop.savePngFile({ dataUrl, defaultName });
    return Boolean(res.ok);
  }
  const a = document.createElement('a');
  a.href = dataUrl;
  a.download = defaultName;
  a.click();
  return true;
}

// Browser fallback AES-256-GCM encryption for .spark backup when not in Electron
async function deriveWebKey(passphrase: string, salt: Uint8Array): Promise<CryptoKey> {
  const enc = new TextEncoder();
  const baseKey = await crypto.subtle.importKey('raw', enc.encode(passphrase), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt: salt as BufferSource, iterations: 100000, hash: 'SHA-256' },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

export async function exportSparkVault(state: AppState, passphrase: string): Promise<{ ok: boolean; canceled?: boolean; error?: string }> {
  const json = JSON.stringify(state);
  if (window.sparkDesktop?.isElectron) {
    return window.sparkDesktop.exportSpark({
      json,
      passphrase,
      defaultName: `sparknote-backup-${new Date().toISOString().slice(0, 10)}.spark`
    });
  }
  try {
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const key = await deriveWebKey(passphrase, salt);
    const enc = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, new TextEncoder().encode(json)));
    const magic = new TextEncoder().encode('SPKW01');
    const out = new Uint8Array(magic.length + salt.length + iv.length + enc.length);
    out.set(magic, 0);
    out.set(salt, 6);
    out.set(iv, 22);
    out.set(enc, 34);
    downloadBlob(new Blob([out], { type: 'application/octet-stream' }), `sparknote-backup-${new Date().toISOString().slice(0, 10)}.spark`);
    return { ok: true };
  } catch (err) {
    return { ok: false, error: (err as Error).message };
  }
}

export async function importSparkVault(passphrase: string): Promise<{ ok: boolean; state?: AppState; canceled?: boolean; error?: string }> {
  if (window.sparkDesktop?.isElectron) {
    const res = await window.sparkDesktop.importSpark({ passphrase });
    if (!res.ok || !res.data) return { ok: false, canceled: res.canceled, error: res.error };
    try {
      const parsed = JSON.parse(res.data) as AppState;
      if (!parsed || !Array.isArray(parsed.notes)) return { ok: false, error: 'Invalid backup structure' };
      return { ok: true, state: parsed };
    } catch (err) {
      return { ok: false, error: (err as Error).message };
    }
  }
  return new Promise((resolve) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.spark';
    input.onchange = async () => {
      const file = input.files?.[0];
      if (!file) {
        resolve({ ok: false, canceled: true });
        return;
      }
      try {
        const buf = new Uint8Array(await file.arrayBuffer());
        const magic = new TextDecoder().decode(buf.subarray(0, 6));
        if (magic !== 'SPKW01') {
          resolve({ ok: false, error: 'Use Electron desktop app to open native .spark files' });
          return;
        }
        const salt = buf.subarray(6, 22);
        const iv = buf.subarray(22, 34);
        const enc = buf.subarray(34);
        const key = await deriveWebKey(passphrase, salt);
        const dec = await crypto.subtle.decrypt({ name: 'AES-GCM', iv }, key, enc);
        const parsed = JSON.parse(new TextDecoder().decode(dec)) as AppState;
        resolve({ ok: true, state: parsed });
      } catch (err) {
        resolve({ ok: false, error: (err as Error).message });
      }
    };
    input.click();
  });
}
