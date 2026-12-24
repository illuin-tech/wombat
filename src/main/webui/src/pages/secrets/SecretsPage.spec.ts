import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { ApiError } from '@/services/api/client'
import SecretsPage from './SecretsPage.vue'

const session = vi.hoisted(() => ({ setAuth: (_enabled: boolean): void => {} }))
const api = vi.hoisted(() => ({ fetchSecrets: vi.fn(), createSecret: vi.fn(), replaceSecret: vi.fn(), deleteSecret: vi.fn() }))

vi.mock('@/services/api/secrets', () => api)
vi.mock('@/services/auth/session', async () => {
  const { readonly, ref } = await import('vue')
  const appInfo = ref<unknown>(null)
  session.setAuth = enabled => { appInfo.value = { auth: { enabled } } }
  return { useAppInfo: () => ({ appInfo: readonly(appInfo) }) }
})

const SECRETS = [
  { key: 'ANTHROPIC_ADMIN_KEY', createdAt: '2026-11-12T08:00:00Z', updatedAt: '2026-12-03T09:30:00Z' },
  { key: 'team/kubeconfig', createdAt: '2026-11-12T08:00:00Z', updatedAt: '2026-11-12T08:00:00Z' },
]

let wrapper: VueWrapper

async function render(secrets = SECRETS, authEnabled = true): Promise<void> {
  session.setAuth(authEnabled)
  api.fetchSecrets.mockResolvedValue(secrets)
  wrapper = mount(SecretsPage, { attachTo: document.body })
  await flushPromises()
}

/** The modals are teleported out of the page. */
function find<T extends HTMLElement>(selector: string): T {
  return document.body.querySelector<T>(selector)!
}

function dialogOpen(form: string): boolean {
  return !find(form).closest<HTMLElement>('.asset-modal-overlay')!.hidden
}

async function type(selector: string, text: string): Promise<void> {
  const input = find<HTMLInputElement>(selector)
  input.value = text
  input.dispatchEvent(new Event('input'))
  await flushPromises()
}

async function submit(form: string): Promise<void> {
  find(form).dispatchEvent(new Event('submit'))
  await flushPromises()
}

beforeEach(() => { vi.resetAllMocks() })

afterEach(() => {
  wrapper.unmount()
  document.body.innerHTML = ''
})

describe('SecretsPage', () => {
  it('lists the secrets with their dates, and says so when there are none', async () => {
    await render()
    expect(wrapper.findAll('.secret-row').map(row => row.findAll('td').slice(0, 3).map(cell => cell.text()))).toEqual([
      ['ANTHROPIC_ADMIN_KEY', 'Nov 12, 2026 08:00 UTC', 'Dec 3, 2026 09:30 UTC'],
      ['team/kubeconfig', 'Nov 12, 2026 08:00 UTC', 'Nov 12, 2026 08:00 UTC'],
    ])
    wrapper.unmount()

    await render([])
    expect(wrapper.find('.table-empty').text()).toBe('No secrets yet.')
  })

  it('tells a list that failed to load from an empty one', async () => {
    api.fetchSecrets.mockRejectedValue(new ApiError(500, 'Unexpected error (500), try again.'))
    session.setAuth(true)
    wrapper = mount(SecretsPage, { attachTo: document.body })
    await flushPromises()

    expect(wrapper.find('[role="alert"]').text()).toBe('Unexpected error (500), try again.')
    expect(wrapper.find('.table-empty').exists()).toBe(false)
  })

  it('warns when anyone can manage the secrets', async () => {
    await render()
    expect(wrapper.find('.notice-card').exists()).toBe(false)
    wrapper.unmount()

    await render(SECRETS, false)
    expect(wrapper.find('.notice-card').text()).toContain('Authentication is disabled')
  })

  it('adds a secret, keeping its inner line breaks but not the trailing ones, then lists again without keeping the value', async () => {
    await render()
    await wrapper.find('#newSecret').trigger('click')
    await type('.secret-form input', 'KUBECONFIG')
    await type('.secret-form textarea', 'apiVersion: v1\nkind: Config\r\n\n')
    await submit('.secret-form')

    expect(api.createSecret).toHaveBeenCalledWith('KUBECONFIG', 'apiVersion: v1\nkind: Config')
    expect(api.fetchSecrets).toHaveBeenCalledTimes(2)
    expect(dialogOpen('.secret-form')).toBe(false)
    expect(find<HTMLTextAreaElement>('.secret-form textarea').value).toBe('')
  })

  it('does not send a name the asset forms refuse, nor a blank value', async () => {
    await render()
    await wrapper.find('#newSecret').trigger('click')
    await type('.secret-form input', 'team/service')
    await submit('.secret-form')

    expect(api.createSecret).not.toHaveBeenCalled()
    expect([...document.querySelectorAll('.secret-form .form-error')].map(error => error.textContent)).toEqual([
      'Letters, digits, dashes and underscores only.', 'A value is required.',
    ])
  })

  it('keeps the dialog open with what was typed when the name is taken', async () => {
    await render()
    api.createSecret.mockRejectedValue(new ApiError(409, 'A secret with this name already exists: replace it from the list instead.'))
    await wrapper.find('#newSecret').trigger('click')
    await type('.secret-form input', 'ANTHROPIC_ADMIN_KEY')
    await type('.secret-form textarea', 'sk-new')
    await submit('.secret-form')

    expect(find('.secret-form [role="alert"]').textContent).toContain('already exists')
    expect(dialogOpen('.secret-form')).toBe(true)
    expect(find<HTMLTextAreaElement>('.secret-form textarea').value).toBe('sk-new')
    expect(api.replaceSecret).not.toHaveBeenCalled()
  })

  it('replaces a secret whatever its name, which cannot be changed', async () => {
    await render()
    await wrapper.findAll('.secret-replace')[1].trigger('click')
    const name = find<HTMLInputElement>('.secret-form input')
    expect([name.value, name.disabled]).toEqual(['team/kubeconfig', true])
    expect(find<HTMLTextAreaElement>('.secret-form textarea').value).toBe('')

    await type('.secret-form textarea', 'rotated')
    await submit('.secret-form')

    expect(api.replaceSecret).toHaveBeenCalledWith('team/kubeconfig', 'rotated')
    expect(api.createSecret).not.toHaveBeenCalled()
    expect(dialogOpen('.secret-form')).toBe(false)
  })

  it('drops the typed value when the dialog is cancelled', async () => {
    await render()
    await wrapper.find('#newSecret').trigger('click')
    await type('.secret-form textarea', 'sk-abandoned')
    find('.secret-form .btn-reset').click()
    await flushPromises()

    expect(dialogOpen('.secret-form')).toBe(false)
    expect(find<HTMLTextAreaElement>('.secret-form textarea').value).toBe('')
  })

  it('deletes a secret once its name is typed', async () => {
    await render()
    await wrapper.findAll('.secret-delete')[0].trigger('click')
    await submit('.confirm-delete')
    expect(api.deleteSecret).not.toHaveBeenCalled()

    await type('.confirm-delete-input', 'ANTHROPIC_ADMIN_KEY')
    await submit('.confirm-delete')

    expect(api.deleteSecret).toHaveBeenCalledWith('ANTHROPIC_ADMIN_KEY')
    expect(api.fetchSecrets).toHaveBeenCalledTimes(2)
    expect(dialogOpen('.confirm-delete')).toBe(false)
  })
})
