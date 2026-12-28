import { it, expect, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { QueryClientProvider } from '@tanstack/react-query'
import { App } from '../App'
import { client, get, refresh } from '../shared/api'
import { instant } from '../shared/time'
import { Editor } from '../commutes/Commutes'
import Analytics from '../analytics/Analytics'
import { Notifications } from '../notifications/Notifications'

function mount(element: React.ReactNode, path = '/') {
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>{element}</MemoryRouter>
    </QueryClientProvider>,
  )
}
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
it('redirects protected pages to login and displays authentication errors', async () => {
  const fetch = vi.fn(async (path: string) =>
    path.endsWith('csrf')
      ? json({ headerName: 'X-CSRF-TOKEN', token: 'test' })
      : json({ detail: 'Invalid email or password.' }, 401),
  )
  vi.stubGlobal('fetch', fetch)
  mount(<App />, '/settings')
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('Email address'), 'rider@example.org')
  await user.type(screen.getByLabelText('Password'), 'invalid')
  await user.click(screen.getByRole('button', { name: 'Sign in' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.')
  expect(fetch).toHaveBeenLastCalledWith(
    '/api/v1/auth/login',
    expect.objectContaining({
      credentials: 'same-origin',
      headers: expect.objectContaining({ 'X-CSRF-TOKEN': 'test' }),
    }),
  )
})
it('reports service failures without producing travel results', async () => {
  vi.stubGlobal('fetch', async () =>
    json({ detail: 'Travel information is temporarily unavailable.' }, 503),
  )
  await expect(get('/trips')).rejects.toMatchObject({
    status: 503,
    message: 'Travel information is temporarily unavailable.',
  })
})
it('validates station selections before creating a commute', async () => {
  const user = userEvent.setup()
  mount(<Editor />)
  await user.type(screen.getByLabelText('Commute name'), 'Office')
  await user.type(screen.getByLabelText('From'), 'asd')
  await user.type(screen.getByLabelText('To'), 'ut')
  await user.click(screen.getByText('Save commute'))
  expect(await screen.findByRole('alert')).toHaveTextContent('Select both stations')
})
it('shows missing history without charts or made-up percentages', async () => {
  vi.stubGlobal('fetch', async (path: string) =>
    json(path.includes('analytics') ? { metrics: { journeys: 0 } } : { totalPages: 0, items: [] }),
  )
  mount(<Analytics />)
  expect(await screen.findByText('No journey history yet')).toBeVisible()
  expect(screen.queryByText('0%')).toBeNull()
})
it('updates the inbox after reading a notification', async () => {
  let read = false
  vi.stubGlobal('fetch', async (path: string) => {
    if (path.endsWith('/csrf')) return json({ headerName: 'X-CSRF-TOKEN', token: 'test' })
    if (path.endsWith('/n/read')) {
      read = true
      return new Response(null, { status: 204 })
    }
    if (path.endsWith('count')) return json({ count: read ? 0 : 1 })
    return json({
      items: [
        {
          id: 'n',
          commuteId: 'a',
          transition: 'NEW',
          severity: 'WARNING',
          type: 'DELAY',
          title: 'Delay',
          createdAt: '2026-01-01T10:00Z',
          readAt: read ? 'now' : null,
        },
      ],
      totalPages: 1,
    })
  })
  mount(<Notifications />)
  await userEvent.click(await screen.findByText('Mark as read'))
  expect(await screen.findByText('0 unread notifications')).toBeVisible()
  expect(screen.queryByText('Mark as read')).toBeNull()
})
it('refreshes personal reports without rescanning the shared railway archive', async () => {
  const keys = [
    '/analytics/overview',
    '/commutes/c/analytics',
    '/analytics/archive/coverage',
    '/analytics/archive?origin=ASD',
  ]
  for (const key of keys) client.setQueryData([key], {})
  await refresh()
  expect(keys.map((key) => client.getQueryState([key])?.isInvalidated)).toEqual([
    true,
    true,
    false,
    false,
  ])
})
it('matches Amsterdam DST gap and overlap rules', () => {
  expect(instant('2026-03-29', '02:30').toISOString()).toBe('2026-03-29T01:30:00.000Z')
  expect(instant('2026-10-25', '02:30').toISOString()).toBe('2026-10-25T00:30:00.000Z')
})
