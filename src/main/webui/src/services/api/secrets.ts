import type { SecretMetadata } from '@/domain/secret'
import { request, type StatusMessages } from '@/services/api/client'

export interface SecretKeyCheck {
  key: string
  exists: boolean
}

/** Whether the key resolves through the server's secret resolvers; never discloses the value. */
export function checkSecretKey(key: string): Promise<SecretKeyCheck> {
  return request<SecretKeyCheck>(`/api/secret-keys/check?key=${encodeURIComponent(key)}`, {
    messages: { 400: 'Invalid secret name.', 403: 'You are not allowed to check secrets.' },
  })
}

const SECRET_MESSAGES: StatusMessages = {
  400: 'Not saved: fix the highlighted fields.',
  403: 'You are not allowed to manage secrets.',
  404: 'This secret no longer exists.',
}

/** The secrets of the writable store, by name. */
export function fetchSecrets(): Promise<SecretMetadata[]> {
  return request<SecretMetadata[]>('/api/secrets', { messages: SECRET_MESSAGES })
}

/** Refused when the store already holds the key. */
export function createSecret(key: string, value: string): Promise<void> {
  return request<void>('/api/secrets', {
    method: 'POST',
    body: { key, value },
    messages: { ...SECRET_MESSAGES, 409: 'A secret with this name already exists: replace it from the list instead.' },
  })
}

export function replaceSecret(key: string, value: string): Promise<void> {
  return request<void>('/api/secrets', { method: 'PUT', body: { key, value }, messages: SECRET_MESSAGES })
}

export function deleteSecret(key: string): Promise<void> {
  return request<void>(`/api/secrets?key=${encodeURIComponent(key)}`, { method: 'DELETE', messages: SECRET_MESSAGES })
}
