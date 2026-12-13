import type { ParseActivityOptions } from './index';
import { processActivityFile } from './process';
import type { ProcessedActivity } from './process';

export const WORKER_THRESHOLD_BYTES = 5 * 1024 * 1024;

function looksLikeFit(bytes: Uint8Array, fileName: string): boolean {
  const gz = bytes.length > 1 && bytes[0] === 0x1f && bytes[1] === 0x8b;
  if (gz) return /\.fit\.gz$/i.test(fileName);
  return bytes.length >= 12 && bytes[8] === 0x2e && bytes[9] === 0x46 && bytes[10] === 0x49 && bytes[11] === 0x54;
}

/** Large binary FIT files go to a module Web Worker; everything else (and any worker failure) runs inline. */
export async function processActivityInBackground(bytes: Uint8Array, fileName: string, opts: ParseActivityOptions = {}): Promise<ProcessedActivity> {
  if (bytes.length > WORKER_THRESHOLD_BYTES && typeof Worker !== 'undefined' && looksLikeFit(bytes, fileName)) {
    try {
      return await new Promise<ProcessedActivity>((resolve, reject) => {
        const worker = new Worker(new URL('./parse.worker.ts', import.meta.url), { type: 'module' });
        worker.onmessage = (ev: MessageEvent<ProcessedActivity>) => {
          worker.terminate();
          resolve(ev.data);
        };
        worker.onerror = (e) => {
          worker.terminate();
          reject(new Error(e.message));
        };
        worker.postMessage({ bytes, fileName, opts });
      });
    } catch {
      /* fall through to the main thread */
    }
  }
  return processActivityFile(bytes, fileName, opts);
}
