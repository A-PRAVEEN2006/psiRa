import {
  decryptGroupMessage,
  decryptWithKey,
  encryptGroupMessage,
  encryptWithKey,
} from '../crypto/aesGcm';
import { decryptFromContact, encryptForContact } from '../crypto/ecdh';
import { getOrLoadGroupKey } from './chatService';

const MAX_MEDIA_BYTES = 5 * 1024 * 1024; // 5 MB safety limit for RTDB payloads

export function readFileAsDataUrl(file: Blob): Promise<string> {
  if (file.size === 0) {
    return Promise.reject(new Error('Cannot attach an empty file.'));
  }
  if (file.size > MAX_MEDIA_BYTES) {
    const sizeMb = (file.size / (1024 * 1024)).toFixed(1);
    return Promise.reject(
      new Error(`File (${sizeMb} MB) exceeds 5 MB encrypted relay limit.`),
    );
  }
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = typeof reader.result === 'string' ? reader.result : '';
      if (!result) {
        reject(new Error('Failed to read file contents.'));
        return;
      }
      resolve(result);
    };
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
  groupId?: string | null,
): Promise<string> {
  if (targetUid) {
    return encryptForContact(targetUid, dataUrl);
  }
  if (groupId) {
    const groupKey = await getOrLoadGroupKey(groupId);
    if (groupKey) {
      return encryptWithKey(dataUrl, groupKey);
    }
  }
  return encryptGroupMessage(dataUrl);
}

export async function decryptMediaPayload(
  ciphertext: string,
  targetUid: string | null,
  groupId?: string | null,
): Promise<string> {
  if (targetUid) {
    return decryptFromContact(targetUid, ciphertext);
  }
  if (groupId) {
    const groupKey = await getOrLoadGroupKey(groupId);
    if (groupKey) {
      try {
        return await decryptWithKey(ciphertext, groupKey);
      } catch {
        // Fall back to legacy GLOBAL_GROUP_KEY
      }
    }
  }
  return decryptGroupMessage(ciphertext);
}

export interface VoiceRecorderHandle {
  stop: () => Promise<string>;
  cancel: () => void;
}

const CANDIDATE_AUDIO_MIME_TYPES = [
  'audio/webm;codecs=opus',
  'audio/webm',
  'audio/mp4',
] as const;

function pickSupportedAudioMimeType(): string | undefined {
  if (typeof MediaRecorder === 'undefined' || typeof MediaRecorder.isTypeSupported !== 'function') {
    return undefined;
  }
  return CANDIDATE_AUDIO_MIME_TYPES.find((type) => {
    try {
      return MediaRecorder.isTypeSupported(type);
    } catch {
      return false;
    }
  });
}

export async function startVoiceRecording(): Promise<VoiceRecorderHandle> {
  if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
    throw new Error('Microphone recording is unavailable in this environment.');
  }
  if (typeof MediaRecorder === 'undefined') {
    throw new Error('Voice recording is not supported in this browser.');
  }

  let stream: MediaStream;
  try {
    stream = await navigator.mediaDevices.getUserMedia({ audio: true });
  } catch (err) {
    throw new Error(
      err instanceof Error
        ? `Microphone access denied or unavailable: ${err.message}`
        : 'Microphone access denied or unavailable.',
    );
  }

  const stopTracks = () => stream.getTracks().forEach((t) => t.stop());
  const selectedMimeType = pickSupportedAudioMimeType();

  let recorder: MediaRecorder;
  try {
    recorder = selectedMimeType
      ? new MediaRecorder(stream, { mimeType: selectedMimeType })
      : new MediaRecorder(stream);
  } catch (err) {
    stopTracks();
    throw new Error(
      err instanceof Error
        ? `Could not initialize voice recorder: ${err.message}`
        : 'Could not initialize voice recorder.',
    );
  }

  const chunks: BlobPart[] = [];
  recorder.ondataavailable = (ev) => {
    if (ev.data.size > 0) chunks.push(ev.data);
  };

  try {
    recorder.start();
  } catch (err) {
    stopTracks();
    throw new Error(
      err instanceof Error
        ? `Failed to start voice recording: ${err.message}`
        : 'Failed to start voice recording.',
    );
  }

  return {
    stop: () =>
      new Promise((resolve, reject) => {
        if (recorder.state === 'inactive') {
          stopTracks();
          reject(new Error('Voice recorder is not active.'));
          return;
        }
        recorder.onstop = async () => {
          stopTracks();
          try {
            const mimeType = recorder.mimeType || selectedMimeType || 'audio/webm';
            const blob = new Blob(chunks, { type: mimeType });
            if (blob.size === 0) {
              reject(new Error('No audio was captured. Please try again.'));
              return;
            }
            const dataUrl = await readFileAsDataUrl(blob);
            resolve(dataUrl);
          } catch (err) {
            reject(err instanceof Error ? err : new Error('Failed to process voice note.'));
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
