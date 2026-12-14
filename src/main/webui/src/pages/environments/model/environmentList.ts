import { FAMILY_ORDER } from '@/domain/assetTypeDisplay'
import { assetFamily, type AssetType, type EnvironmentInfo, type ServiceFamily } from '@/domain/environment'

export type EnvironmentStatus = 'active' | 'disabled' | 'provisioned'

export const STATUS_LABELS: Record<EnvironmentStatus, string> = {
  active: 'Active',
  disabled: 'Disabled',
  provisioned: 'Provisioned',
}

export interface FamilyCount {
  family: ServiceFamily
  count: number
}

/** How many assets the environment has per family, leaving out the families it has none of. */
export function familyCounts(environment: EnvironmentInfo, typesByName: ReadonlyMap<string, AssetType>): FamilyCount[] {
  const counts = new Map<ServiceFamily, number>()
  for (const asset of environment.assets) {
    const family = assetFamily(asset, typesByName)
    counts.set(family, (counts.get(family) ?? 0) + 1)
  }
  return FAMILY_ORDER.filter(family => counts.has(family)).map(family => ({ family, count: counts.get(family)! }))
}
