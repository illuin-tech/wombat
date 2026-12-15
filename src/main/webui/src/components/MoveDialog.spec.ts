import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import MoveDialog from './MoveDialog.vue'

const api = vi.hoisted(() => ({ fetchWorkspacePage: vi.fn() }))

vi.mock('@/services/auth/session', async () => {
  const { ref } = await import('vue')
  /* Edits environments in the default workspace and in Team Kangaroo, and only reads Platform */
  const appInfo = ref({
    auth: { enabled: true },
    user: {
      authenticated: true, name: 'someone', roles: [], permissions: ['api.environment.write'],
      workspaces: [{ id: 'kangaroo', permissions: ['api.environment.write'] }, { id: 'platform', permissions: ['api.environment.read'] }],
    },
  })
  return { useAppInfo: () => ({ appInfo }), loadAppInfo: vi.fn() }
})
vi.mock('@/services/api/workspaces', () => api)

const SANDBOX = { id: 'sandbox', name: 'Sandbox', environmentCount: 1, simulationCount: 0 }
const KANGAROO = { id: 'kangaroo', name: 'Team Kangaroo', icon: '🦘', environmentCount: 0, simulationCount: 0 }
const PLATFORM = { id: 'platform', name: 'Platform', environmentCount: 0, simulationCount: 0 }

let wrapper: VueWrapper

async function render(props: { from: string | null; expected?: string }): Promise<void> {
  api.fetchWorkspacePage.mockResolvedValue({ rows: [KANGAROO, PLATFORM, SANDBOX], total: 3 })
  wrapper = mount(MoveDialog, {
    props: { open: true, title: 'Move', permissions: ['api.environment.write'], ...props },
    slots: { default: '<template #default="{ target }">Moves to {{ target }}.</template>' },
    attachTo: document.body,
  })
  await flushPromises()
}

function options(): string[] {
  return [...document.querySelectorAll('.pick-option')].map(option => option.textContent!.trim())
}

async function pick(name: string): Promise<void> {
  const option = [...document.querySelectorAll<HTMLLabelElement>('.pick-option')].find(label => label.textContent!.includes(name))!
  option.querySelector('input')!.click()
  await flushPromises()
}

function submit(): HTMLButtonElement {
  return document.querySelector<HTMLButtonElement>('.move-dialog-submit')!
}

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
})

describe('MoveDialog', () => {
  it('offers the workspaces the user can act in, but the one moved out of, and confirms with the one picked', async () => {
    await render({ from: 'sandbox' })

    expect(options()).toEqual(['Default workspace', '🦘 Team Kangaroo'])
    expect(submit().disabled).toBe(true)

    await pick('Team Kangaroo')
    expect(document.querySelector('.move-dialog-text')!.textContent).toBe('Moves to Team Kangaroo.')
    expect(document.querySelector('.notice-card')).toBeNull()
    submit().click()
    expect(wrapper.emitted('confirm')).toEqual([['kangaroo']])
  })

  it('warns that the default workspace is open to everyone', async () => {
    await render({ from: 'sandbox' })

    await pick('Default workspace')
    expect(document.body.textContent).toContain('Every role on the instance sees what is in the default workspace.')
    submit().click()
    expect(wrapper.emitted('confirm')).toEqual([[null]])
  })

  it('offers no default workspace to what is in it already', async () => {
    await render({ from: null })

    expect(options()).toEqual(['🦘 Team Kangaroo'])
  })

  it('waits for the expected id to be typed', async () => {
    await render({ from: 'sandbox', expected: 'sandbox' })
    await pick('Team Kangaroo')
    expect(submit().disabled).toBe(true)

    const input = document.querySelector<HTMLInputElement>('.confirm-delete-input')!
    input.value = 'sandbox'
    input.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(submit().disabled).toBe(false)
  })
})
