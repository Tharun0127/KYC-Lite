/**
 * Globals jsdom does not provide but MSW 2 and RTK Query need.
 *
 * jsdom implements the DOM, not the whole web platform: it has no fetch, no streams and
 * no TextEncoder. MSW intercepts at the fetch layer, so those have to exist before any
 * test module is loaded, which is why this runs in `setupFiles` rather than
 * `setupFilesAfterEnv`.
 */
import { TextDecoder, TextEncoder } from 'node:util';
import { ReadableStream, TransformStream, WritableStream } from 'node:stream/web';
import { performance } from 'node:perf_hooks';

Object.assign(globalThis, {
  TextEncoder,
  TextDecoder,
  ReadableStream,
  TransformStream,
  WritableStream,
  performance,
});

// undici supplies the fetch primitives MSW's Node interceptor patches.
// eslint-disable-next-line @typescript-eslint/no-var-requires
const undici = require('undici');
Object.assign(globalThis, {
  fetch: undici.fetch,
  Headers: undici.Headers,
  Request: undici.Request,
  Response: undici.Response,
  FormData: undici.FormData,
});

if (typeof globalThis.BroadcastChannel === 'undefined') {
  // MSW uses it to coordinate handlers; a no-op suffices for a single-process test run.
  class NoopBroadcastChannel {
    onmessage: ((event: MessageEvent) => void) | null = null;
    postMessage(): void {}
    close(): void {}
    addEventListener(): void {}
    removeEventListener(): void {}
  }
  Object.assign(globalThis, { BroadcastChannel: NoopBroadcastChannel });
}

export {};
