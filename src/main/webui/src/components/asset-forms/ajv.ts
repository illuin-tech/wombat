import Ajv2020 from 'ajv/dist/2020'
import addFormats from 'ajv-formats'

/** Format of the string properties naming a secret, rather than holding it. */
export const SECRET_KEY_FORMAT = 'secret-key'
/** Formats of the string properties holding a term: any is accepted, some are suggested. */
export const MODEL_PROVIDER_ID_FORMAT = 'model-provider-id'
export const MODEL_ID_FORMAT = 'model-id'
export const SERVER_PROVIDER_ID_FORMAT = 'server-provider-id'
export const CLOUD_INSTANCE_ID_FORMAT = 'cloud-instance-id'
/** Every term format */
export const TERM_FORMATS = [MODEL_PROVIDER_ID_FORMAT, MODEL_ID_FORMAT, SERVER_PROVIDER_ID_FORMAT, CLOUD_INSTANCE_ID_FORMAT]

/** Asset schemas are generated as JSON schema draft 2020-12, which the AJV instance JSON Forms creates does not read. */
export function createAssetAjv(): Ajv2020 {
  const ajv = new Ajv2020({ allErrors: true, verbose: true, strict: false })
  addFormats(ajv)
  // A Java LocalTime has no time zone, which the standard format requires: 08:00 and 08:00:00 are both accepted
  ajv.addFormat('time', /^\d{2}:\d{2}(:\d{2}(\.\d+)?)?$/)
  // Its `pattern` carries the naming rule
  ajv.addFormat(SECRET_KEY_FORMAT, true)
  TERM_FORMATS.forEach(format => ajv.addFormat(format, true))
  return ajv
}
