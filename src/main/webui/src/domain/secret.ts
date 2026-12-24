/** A secret of the writable store: its value is never served. */
export interface SecretMetadata {
  key: string
  createdAt: string
  updatedAt: string
}

/** The keys an asset form accepts, as the server checks them on creation. */
const SECRET_KEY_PATTERN = /^[A-Za-z0-9_-]+$/

/** Why the key would be refused, null when it is valid. */
export function secretKeyError(key: string): string | null {
  if (!key) return 'A name is required.'
  if (!SECRET_KEY_PATTERN.test(key)) return 'Letters, digits, dashes and underscores only.'
  return null
}
