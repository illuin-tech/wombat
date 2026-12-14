import {afterEach, describe, expect, it, vi} from 'vitest'
import {flushPromises, mount} from '@vue/test-utils'
import {createMemoryHistory, createRouter} from 'vue-router'
import FilterBar from '@/pages/impact/components/FilterBar.vue'
import DateRangePicker from '@/components/DateRangePicker.vue'
import type {AssetInfo, LiveEnvironment} from '@/domain/environment'
import {resetServices, servicesState} from '@/pages/impact/model/useDashboardQuery'

const session = vi.hoisted(() => ({setPermissions: (_permissions: string[]): void => {}}))

vi.mock('@/services/auth/session', async () => {
  const {readonly, ref} = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setPermissions = permissions => {
    appInfo.value = {auth: {enabled: true}, user: {authenticated: true, name: 'someone', roles: [], permissions}, ui: {maxDateRange: {millis: 0, label: ''}}}
  }
  return {useAppInfo: () => ({appInfo: readonly(appInfo)}), loadAppInfo: vi.fn()}
})

const assetA: AssetInfo = {id: 'a', name: 'Asset A', namespace: 'one', type: 'container'}
const assetB: AssetInfo = {id: 'b', name: 'Asset B', namespace: 'two', type: 'container'}
const environments: LiveEnvironment[] = [
  {id: 'env', name: 'Environment', assets: [assetA, assetB]},
  {id: 'next', name: 'Next environment', assets: [assetA]},
]
const from = '2026-10-01T00:00'
const to = '2026-11-01T00:00'

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {path: '/impact/:environment', name: 'impact', component: {template: '<div />'}},
      {path: '/environments/:id', name: 'environment', component: {template: '<div />'}},
    ],
  })
}

async function mountFilter(selection = new Map<string, string[]>(), permissions: string[] = []) {
  session.setPermissions(permissions)
  const router = makeRouter()
  await router.push({name: 'impact', params: {environment: 'env'}, query: {from, to}})
  await router.isReady()
  const wrapper = mount(FilterBar, {
    props: {environments, environmentId: 'env', assets: [assetA, assetB], services: ['api', 'worker'], selection, from, to, maxSpanMs: 120 * 86_400_000},
    global: {plugins: [router]},
  })
  return {router, wrapper}
}

describe('FilterBar selection', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    resetServices()
  })

  it('navigates to the environment, keeping the dates in the URL', async () => {
    const {router, wrapper} = await mountFilter()
    wrapper.element.querySelector('#envTrigger')?.dispatchEvent(new MouseEvent('click', {bubbles: true}))
    const radio = wrapper.get('input[name="environment"][value="next"]')
    ;(radio.element as HTMLInputElement).checked = true
    await radio.trigger('change')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/impact/next')
    expect(router.currentRoute.value.query).toEqual({from, to})
    wrapper.unmount()
  })

  it('applies a picked date range immediately, keeping the stored services', async () => {
    const {router, wrapper} = await mountFilter(new Map([['a', []]]))
    const picker = wrapper.findComponent(DateRangePicker)
    picker.vm.$emit('update:from', '2026-11-01T00:00')
    picker.vm.$emit('update:to', '2026-11-08T00:00')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/impact/env')
    expect(router.currentRoute.value.query).toEqual({from: '2026-11-01T00:00', to: '2026-11-08T00:00'})
    expect(servicesState.value.services).toEqual([])
    wrapper.unmount()
  })

  it('does not navigate when the picked range is the current one', async () => {
    const {router, wrapper} = await mountFilter()
    const before = router.currentRoute.value.fullPath
    const picker = wrapper.findComponent(DateRangePicker)
    picker.vm.$emit('update:from', from)
    picker.vm.$emit('update:to', to)
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe(before)
    wrapper.unmount()
  })

  it('applies checked assets immediately and global service IDs to each selected asset', async () => {
    const {router, wrapper} = await mountFilter(new Map([['a', []], ['b', []]]))
    const asset = wrapper.get('input[name="assets"][value="b"]')
    ;(asset.element as HTMLInputElement).checked = false
    await asset.trigger('change')
    await flushPromises()
    expect(servicesState.value.services).toEqual(['a'])

    const secondAsset = wrapper.get('input[name="assets"][value="b"]')
    ;(secondAsset.element as HTMLInputElement).checked = true
    await secondAsset.trigger('change')
    await flushPromises()
    expect(servicesState.value.services).toEqual(['a', 'b'])

    await wrapper.get('#serviceTrigger').trigger('click')
    const worker = wrapper.get('input[name="containers"][value="worker"]')
    ;(worker.element as HTMLInputElement).checked = false
    await worker.trigger('change')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(servicesState.value).toEqual({environment: 'env', services: ['a=api', 'b=api']})
    expect(router.currentRoute.value.query).toEqual({from, to})
    wrapper.unmount()
  })

  it('links to the environment configuration for those who may read it', async () => {
    const {router, wrapper} = await mountFilter(new Map(), ['ui.dashboard.read', 'ui.environments.read'])
    await wrapper.get('#envConfigure').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/environments/env')
    wrapper.unmount()
  })

  it('leaves the link out for those who may not read environments', async () => {
    const {wrapper} = await mountFilter(new Map(), ['ui.dashboard.read'])

    expect(wrapper.find('#envConfigure').exists()).toBe(false)
    wrapper.unmount()
  })
})
