import { decryptGroupMessage, encryptGroupMessage } from '../crypto/aesGcm';
import { decryptFromContact, encryptForContact } from '../crypto/ecdh';

const MAX_MEDIA_BYTES = 5 * 1024 * 1024; // 5 MB safety limit for RTDB payloads

export function readFileAsDataUrl(file: Blob): Promise<string> {
  if (file.size > MAX_MEDIA_BYTES) {
    return Promise.reject(new Error('File exceeds 5 MB encrypted relay limit.'));
  }
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ''));
    reader.onerror = () => reject(reader.error ?? new Error('Failed to read file.'));
    reader.readAsDataURL(file);
  });
}

export async function compressImageToDataUrl(
  file: File,
  maxDimension = 1280,
  quality = 0.78,
): Promise<string> {
  const rawDataUrl = await readFileAsDataUrl(file);
  if (typeof document === 'undefined' || !file.type.startsWith('image/')) {
    return rawDataUrl;
  }

  return new Promise((resolve) => {
    const img = new Image();
    img.onload = () => {
      const scale = Math.min(1, maxDimension / Math.max(img.width, img.height));
      const width = Math.round(img.width * scale);
      const height = Math.round(img.height * scale);
      const canvas = document.createElement('canvas');
      canvas.width = width;
      canvas.height = height;
      const ctx = canvas.getContext('2d');
      if (!ctx) {
        resolve(rawDataUrl);
        return;
      }
      ctx.drawImage(img, 0, 0, width, height);
      resolve(canvas.toDataURL('image/jpeg', quality));
    };
    img.onerror = () => resolve(rawDataUrl);
    img.src = rawDataUrl;
  });
}

export async function encryptMediaPayload(
  dataUrl: string,
  targetUid: string | null,
): Promise<string> {
  if (targetUid) {
    return encryptForContact(targetUid, dataUrl);
  }
  return encryptGroupMessage(dataUrl);
}

export async function decryptMediaPayload(
  ciphertext: string,
  targetUid: string | null,
): Promise<string> {
  if (targetUid) {
    return decryptFromContact(targetUid, ciphertext);
  }
  return decryptGroupMessage(ciphertext);
}

export interface VoiceRecorderHandle {
  stop: () => Promise<string>;
  cancel: () => void;
}

export async function startVoiceRecording(): Promise<VoiceRecorderHandle> {
  if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
    throw new Error('Microphone recording is unavailable in this environment.');
  }
  const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
  const mimeType = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
    ? 'audio/webm;codecs=opus'
    : 'audio/webm';
  const recorder = new MediaRecorder(stream, { mimeType });
  const chunks: BlobPart[] = [];

  recorder.ondataavailable = (ev) => {
    if (ev.data.size > 0) chunks.push(ev.data);
  };
  recorder.start();

  const stopTracks = () => stream.getTracks().forEach((t) => t.stop());

  return {
    stop: () =>
      new Promise((resolve, reject) => {
        recorder.onstop = async () => {
          stopTracks();
          try {
            const blob = new Blob(chunks, { type: mimeType });
            const dataUrl = await readFileAsDataUrl(blob);
            resolve(dataUrl);
          } catch (err) {
            reject(err);
          }
        };
        recorder.onerror = () => {
          stopTracks();
          reject(new Error('Voice recording failed.'));
        };
        recorder.stop();
      }),
    cancel: () => {
      if (recorder.state !== 'inactive') {
        recorder.stop();
      }
      stopTracks();
    },
  };
}
