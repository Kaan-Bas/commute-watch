import { test, expect, type Page } from '@playwright/test'
import type { Commute, Preferences } from '../src/shared/models'

const user = {
  firstName: 'Sam',
  lastName: 'Visser',
  email: 'sam@example.org',
  role: 'USER',
  status: 'ACTIVE',
  createdAt: '2026-03-01T10:00Z',
}
const origin = { name: 'Amsterdam Centraal', code: 'ASD' },
  destination = { name: 'Utrecht Centraal', code: 'UT' }
const testsTime = '2026-12-28T07:00:00Z'
async function fixtures(page: Page) {
  let signed = false,
    read = false,
    commute: Commute | undefined
  let prefs: Preferences = {
    delays: false,
    cancellations: false,
    weather: false,
    disruptions: false,
    email: false,
    inApp: false,
    delayThresholdMinutes: 5,
  }
  const empty = { items: [], totalPages: 0, totalElements: 0 }
  const notification = {
    id: 'n',
    commuteId: 'c',
    severity: 'WARNING',
    type: 'DELAY',
    transition: 'NEW',
    title: 'Delay reported',
    message: 'Estimated delay of 6 minutes',
    createdAt: testsTime,
  }
  await page.route('**/api/v1/**', async (route) => {
    const req = route.request()
    const path = new URL(req.url()).pathname.slice(7)
    const body = req.postDataJSON()
    const send = (json: unknown, status = 200) => route.fulfill({ status, json })
    const done = () => route.fulfill({ status: 204 })
    if (path === '/auth/csrf') return send({ headerName: 'X-CSRF-TOKEN', token: 'test-only' })
    if (req.method() !== 'GET') expect(req.headers()['x-csrf-token']).toBe('test-only')
    if (path === '/auth/register') return send(user, 201)
    if (path === '/auth/login') {
      signed = true
      return done()
    }
    if (path === '/auth/logout') {
      signed = false
      return done()
    }
    if (!signed) return send({ detail: 'Please sign in.' }, 401)
    if (path === '/features') return send({ simulator: true })
    if (path === '/analytics/archive/coverage')
      return send({
        days: 400,
        stops: 1234567,
        from: '2025-10-05',
        to: '2026-11-08',
        stations: [origin, destination],
      })
    if (path === '/analytics/archive') return send({ evidence: 'ARCHIVE', metrics: { journeys: 0 } })
    const assessment = {
      observedAt: testsTime,
      condition: 'UNKNOWN',
      journey: null,
      details: {
        weather: { origin: { state: 'UNAVAILABLE' }, destination: { state: 'UNAVAILABLE' } },
        warnings: [],
        recommendations: [],
        limitations: ['Travel advice unavailable or incomplete.'],
      },
    }
    if (path === '/commutes/c/check') return send({ assessment, connections: [], source: 'MANUAL' })
    if (path === '/demo/scenarios/OUTAGE')
      return send({
        assessment,
        scenario: 'OUTAGE',
        alerts: [],
        resolutions: [],
        notifications: [],
        source: 'SIMULATED',
      })
    if (path === '/users/me') return send(user)
    if (path === '/stations') return send([origin, destination])
    if (path === '/trips') return send({ detail: 'Travel information is temporarily unavailable.' }, 503)
    if (path === '/commutes' && req.method() === 'GET')
      return send({ ...empty, items: commute ? [commute] : [] })
    if (path === '/commutes' || path === '/commutes/c') {
      if (req.method() === 'DELETE') {
        commute = undefined
        return done()
      }
      if (body) commute = { ...body, id: 'c', origin, destination }
      return send(commute)
    }
    if (path.endsWith('/preferences')) {
      if (body) prefs = body
      return send(prefs)
    }
    if (path.endsWith('/status')) {
      if (body && commute) {
        commute.active = body.active
        return send(commute)
      }
      return send({ freshness: 'UNAVAILABLE', condition: 'UNKNOWN', latest: null })
    }
    if (path === '/alerts') return send(empty)
    if (path === '/disruptions')
      return send([
        {
          id: 'd',
          type: 'MAINTENANCE',
          title: 'Track works',
          active: true,
          sections: [],
          alternativeTransport: [],
          periods: [],
          retrievedAt: testsTime,
        },
      ])
    if (path.endsWith('/analytics') || path === '/analytics/overview')
      return send({ metrics: { journeys: 0 } })
    if (path.endsWith('/unread-count')) return send({ count: read ? 0 : 1 })
    if (path === '/notifications')
      return send({ ...empty, items: [{ ...notification, readAt: read ? testsTime : null }] })
    if (path.endsWith('/read-all')) {
      read = true
      return done()
    }
    return send({}, 404)
  })
}
async function go(page: Page, path: string) {
  const menu = page.getByRole('button', { name: 'Open menu' })
  if (await menu.isVisible()) await menu.click()
  await page.locator('nav a[href="' + path + '"]').click()
}
async function auth(page: Page, register: boolean) {
  await fixtures(page)
  await page.goto('/analytics')
  await expect(page).toHaveURL(/login$/)
  if (register) {
    await page.getByText('Create an account').click()
    await page.getByLabel('First name').fill('Sam')
    await page.getByLabel('Last name').fill('Visser')
  }
  await page.getByLabel('Email address').fill(user.email)
  await page.getByLabel('Password', { exact: true }).fill('only a test value')
  await page.getByRole('button', { name: register ? 'Create account' : 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: /Good/ })).toBeVisible()
  await expect(page.getByText('Set up your first commute')).toBeVisible()
}
async function stations(page: Page) {
  await page.getByLabel('From', { exact: true }).fill('Amster')
  await page.getByRole('button', { name: /Amsterdam Centraal/ }).click()
  await page.getByLabel('To', { exact: true }).fill('Utrecht')
  await page.getByRole('button', { name: /Utrecht Centraal/ }).click()
}
test('register, plan, save, update and remove a recurring commute', async ({ page }) => {
  await auth(page, true)
  await go(page, '/planner')
  await stations(page)
  await page.getByText('Find journeys').click()
  await expect(page.getByRole('alert')).toContainText('temporarily unavailable')
  await page.getByText('Save as recurring commute').click()
  await page.getByLabel('Commute name').fill('Office')
  await page.getByText('Save commute').click()
  await page.getByRole('button', { name: 'Check commute now' }).click()
  await expect(page.getByText('Manual snapshot', { exact: false })).toBeVisible()
  await expect(page.getByText(/Check again in/)).toBeDisabled()
  await page.getByLabel('In-app notifications').check()
  await page.getByText('Save preferences').click()
  await expect(page.getByText('Preferences saved.')).toBeVisible()
  await page.getByText('Deactivate', { exact: true }).click()
  await expect(page.getByText('Activate', { exact: true })).toBeVisible()
  await page.getByText('Edit', { exact: true }).click()
  await page.getByLabel('Commute name').fill('Work')
  await page.getByText('Save commute').click()
  await expect(page.getByRole('heading', { name: 'Work' })).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByText('Delete commute').click()
  await expect(page.getByText(/No saved commutes/)).toBeVisible()
})
test('restores session, reads inbox, checks coverage and signs out', async ({ page }) => {
  await auth(page, false)
  await page.reload()
  await expect(page.getByText('Recent notifications')).toBeVisible()
  await go(page, '/notifications')
  await page.getByText('Mark all as read').click()
  await expect(page.getByText('0 unread notifications')).toBeVisible()
  await go(page, '/analytics')
  await expect(page.getByText('No journey history yet')).toBeVisible()
  await go(page, '/disruptions')
  await expect(page.getByText('Track works')).toBeVisible()
  await go(page, '/settings')
  await page.getByText('Sign out').click()
  await expect(page).toHaveURL(/login$/)
})
test('renders estimated delay charts and coverage for a selected period', async ({ page }) => {
  await auth(page, false)
  const sample = { journeys: 6, samples: 6, averageDelay: 1.5, onTime: 3, late: 3, overFive: 0 }
  const report = {
    evidence: 'ESTIMATES',
    latestObservation: testsTime,
    metrics: {
      journeys: 12,
      delaySamples: 12,
      averageDelay: 1.5,
      maximumDelay: 3,
      onTimePercent: 50,
      cancellationSamples: 12,
      cancellations: 0,
      cancellationPercent: 0,
      railSamples: 12,
      disruptions: 0,
      disruptionPercent: 0,
      reliabilitySamples: 12,
      reliabilityPercent: 100,
    },
    trends: {
      daily: [
        { ...sample, label: '2026-12-21' },
        { ...sample, label: '2026-12-22' },
      ],
      weekdays: [
        { ...sample, label: '1' },
        { ...sample, label: '2' },
      ],
    },
    weather: [
      { ...sample, label: 'Dry' },
      { ...sample, label: 'Wet' },
    ],
  }
  await page.route('**/analytics/overview?*', (route) => route.fulfill({ json: report }))
  await go(page, '/analytics')
  await expect(page.getByText('12 unique departures', { exact: false })).toBeVisible()
  await expect(page.locator('.chart .recharts-line-dot')).toHaveCount(2)
  await expect(page.locator('.chart .recharts-bar-rectangle').first()).toBeVisible()
  const filtered = page.waitForRequest(
    (r) =>
      r.url().includes('analytics/overview?from=') &&
      r.url().includes('to=') &&
      r.url().split('from=')[1].split('&')[0] === r.url().split('to=')[1],
  )
  await page
    .getByLabel('From', { exact: true })
    .fill(await page.getByLabel('To', { exact: true }).inputValue())
  await filtered
  await page.getByText('View daily measurements').click()
  await expect(page.getByText('2026-12-21')).toBeVisible()
  await expect(page.getByText(/Dry forecast/)).toBeVisible()
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
  ).toBeTruthy()
})
test('an expired session removes private screens', async ({ page }) => {
  await auth(page, false)
  await page.route('**/api/v1/analytics/overview?*', (route) =>
    route.fulfill({ status: 401, json: { detail: 'Authentication required.' } }),
  )
  await go(page, '/analytics')
  await expect(page).toHaveURL(/login$/)
})
test('explores historical services and a simulated outage without a saved commute', async ({ page }) => {
  await auth(page, false)
  await page.getByText('Explore train archive').click()
  await expect(page.getByText('No direct services found')).toBeVisible()
  await expect(page.getByText('CC BY 4.0')).toBeVisible()
  await expect(page.getByText(/1,234,567 imported stops/)).toBeVisible()
  const start = page.getByLabel('Start date')
  const end = page.getByLabel('End date')
  await expect(start).toHaveValue('2026-09-01')
  await expect(end).toHaveValue('2026-11-08')
  for (const field of [start, end]) {
    await expect(field).toHaveAttribute('min', '2025-10-05')
    await expect(field).toHaveAttribute('max', '2026-11-08')
  }
  await start.fill('2025-10-04')
  await expect(page.getByText(/within the imported period/)).toBeVisible()
  await start.fill('2026-02-01')
  const query = page.waitForRequest(/analytics\/archive\?.*from=2026-02-01&to=2026-02-01/)
  await end.fill('2026-02-01')
  await query
  await expect(page.getByText('No direct services found')).toBeVisible()
  await expect(page.getByLabel('From', { exact: true })).toHaveValue('Amsterdam Centraal')
  await page.getByLabel('From', { exact: true }).fill('Utr')
  await page.getByRole('button', { name: /Utrecht Centraal/ }).click()
  await expect(page.getByText('Choose two different stations.')).toBeVisible()
  await go(page, '/simulator')
  await page.getByText('Provider outage').click()
  await page.getByText('Run scenario').click()
  await expect(page.getByText('Simulated inbox')).toBeVisible()
  await expect(page.getByText('Travel advice unavailable or incomplete.')).toBeVisible()
  await page.getByText('Reset').click()
  await expect(page.getByText('Simulated inbox')).toHaveCount(0)
})

test('direct service history follows station selection and is shared with commute details', async ({
  page,
}) => {
  await auth(page, false)
  const requests: string[] = []
  await page.route('**/analytics/archive?*', (route) => {
    const params = new URL(route.request().url()).searchParams
    requests.push(params.toString())
    const reverse = params.get('origin') === 'UT'
    const sample = { journeys: 6, samples: 6, averageDelay: 1.5, onTime: 3, late: 3, overFive: 0 }
    return route.fulfill({
      json: {
        evidence: 'ARCHIVE',
        from: params.get('from'),
        to: params.get('to'),
        metrics: {
          journeys: 12,
          delaySamples: 12,
          averageDelay: reverse ? 2 : 1.5,
          maximumDelay: 3,
          onTimePercent: 50,
          cancellations: 0,
          cancellationSamples: 12,
          cancellationPercent: reverse ? null : 0,
          reliabilityPercent: 100,
          reliabilitySamples: 12,
        },
        trends: {
          daily: [
            { ...sample, label: '2026-09-01' },
            { ...sample, label: '2026-09-02' },
          ],
          weekdays: [
            { ...sample, label: '2' },
            { ...sample, label: '3' },
          ],
        },
      },
    })
  })
  await go(page, '/planner')
  await stations(page)
  const section = page.getByRole('region', { name: 'Historical route performance' })
  await expect(section.locator('.tile strong')).toHaveText(['1.5 min', '50%', '0%'])
  await expect(section.locator('.chart')).toHaveCount(0)
  expect(requests).toEqual(['origin=ASD&destination=UT&from=2026-09-01&to=2026-11-08'])
  const swap = page.getByRole('button', { name: 'Swap stations' })
  await swap.click()
  await expect(section.locator('.tile strong')).toHaveText(['2 min', '50%', '—'])
  await swap.click()
  await expect(section.locator('.tile strong').first()).toHaveText('1.5 min')
  await page.getByText('Save as recurring commute').click()
  await page.getByLabel('Commute name').fill('Office')
  await page.getByText('Save commute').click()
  await expect(section.getByText('Train services')).toBeVisible()
  await expect(section.getByText('1.5 min', { exact: true })).toBeVisible()
  await expect(section.locator('.chart .recharts-line-dot')).toHaveCount(2)
  await expect(section.locator('.chart .recharts-bar-rectangle').first()).toBeVisible()
  const charts = await section
    .locator('.chart')
    .evaluateAll((nodes) => nodes.map((node) => node.getBoundingClientRect().top))
  expect(Math.abs(charts[1] - charts[0]) < 5).toBe(page.viewportSize()!.width > 760)
})

test('short archive and failed history do not block live planning', async ({ page }) => {
  await auth(page, false)
  await page.route('**/analytics/archive/coverage', (route) =>
    route.fulfill({
      json: {
        days: 2,
        stops: 250,
        from: '2025-12-31',
        to: '2026-01-01',
        stations: [origin, destination],
      },
    }),
  )
  await page.route('**/trips?*', (route) => route.fulfill({ json: [] }))
  await page.route('**/analytics/archive?*', (route) => route.fulfill({ status: 503, json: {} }))
  await go(page, '/planner')
  const history = page.waitForRequest(/archive\?.*from=2025-12-31&to=2026-01-01/)
  await stations(page)
  await history
  await page.getByText('Find journeys').click()
  await expect(page.getByText('No connections returned')).toBeVisible()
  await expect(page.getByText(/Historical route statistics are temporarily unavailable/)).toBeVisible()
})

test('an empty archive never requests a route report', async ({ page }) => {
  await auth(page, false)
  await page.route('**/analytics/archive/coverage', (route) =>
    route.fulfill({ json: { days: 0, stops: 0, from: null, to: null, stations: [] } }),
  )
  const requests: string[] = []
  page.on('request', (req) => {
    if (req.url().includes('/analytics/archive?')) requests.push(req.url())
  })
  await go(page, '/planner')
  await stations(page)
  await expect(page.getByText('No railway archive loaded.')).toBeVisible()
  await expect(page.locator('.tiles')).toHaveCount(0)
  expect(requests).toEqual([])
})
