/// <reference lib="webworker" />
import { processActivityFile } from './process';
import type { ParseActivityOptions } from './index';

interface WorkerRequest {
  bytes: Uint8Array;
  fileName: string;
  opts: ParseActivityOptions;
}

// DOMParser is unavailable in workers, so the main thread only routes binary FIT files here.
self.onmessage = async (ev: MessageEvent<WorkerRequest>) => {
  const { bytes, fileName, opts } = ev.data;
  const result = await processActivityFile(bytes, fileName, opts);
  (self as unknown as Worker).postMessage(result);
};
