import { RoutePerformance } from '../analytics/Archive'
import { useState, useEffect } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { Pencil, Plus, Trash2, TrainFront, ArrowRight } from 'lucide-react'
import { analytics, commutes, refresh, resource, write } from '../shared/api'
import type { Commute, Preferences, Page, Alert } from '../shared/models'
import { Title, BlankCommutes, Badge, Pair, Loading, ErrorBox, Pager } from '../shared/ui'
import { days, pretty } from '../shared/time'
import { Stations, pairError, type PairValue } from '../travel/Stations'
import { Metrics } from '../analytics/Metrics'
import { ManualCheck } from './ManualCheck'
import { Current } from './Status'

export function Add() {
  return (
    <Link className="btn primary" to="/commutes/new">
      <Plus />
      Add commute
    </Link>
  )
}
function Toggle({ c }: { c: Commute }) {
  const update = useMutation({
    mutationFn: () => write('/commutes/' + c.id + '/status', 'PATCH', { active: !c.active }),
    onSuccess: refresh,
  })
  return (
    <div>
      <button className="btn" disabled={update.isPending} onClick={() => update.mutate()}>
        {c.active ? 'Deactivate' : 'Activate'}
      </button>
      <ErrorBox error={update.error} />
    </div>
  )
}
function Summary({ c }: { c: Commute }) {
  const s = c.schedule
  return (
    <div className="stack">
      <div className="bar wrap">
        <Pair from={c.origin.name} to={c.destination.name} />
        <Badge value={!c.active ? 'INACTIVE' : s.enabled ? 'ACTIVE' : 'SCHEDULE PAUSED'} />
      </div>
      <p>
        {s.basis === 'ARRIVAL' ? 'Arrive by' : 'Depart at'} {s.preferredTime.slice(0, 5)} ·{' '}
        {days
          .filter((d) => s.days.includes(d))
          .map((d) => pretty(d.slice(0, 3)))
          .join(', ')}
      </p>
    </div>
  )
}
export function Commutes() {
  const list = useQuery(commutes)
  return (
    <>
      <Title
        title="My commutes"
        subtitle="Your recurring journeys and monitoring schedules."
        action={<Add />}
      />
      {list.error ? (
        <ErrorBox error={list.error} />
      ) : !list.data ? (
        <Loading />
      ) : list.data.length === 0 ? (
        <section className="card">
          <BlankCommutes />
        </section>
      ) : (
        <div className="columns even">
          {list.data.map((c) => (
            <article key={c.id} className="card stack">
              <Link to={'/commutes/' + c.id} className="stack">
                <h2 className="inline-flex items-center gap-3">
                  <span className="symbol blue">
                    <TrainFront />
                  </span>
                  {c.name}
                </h2>
                <Summary c={c} />
              </Link>
              <div className="bar">
                <Link className="link" to={'/commutes/' + c.id}>
                  View commute <ArrowRight />
                </Link>
                <Toggle c={c} />
              </div>
            </article>
          ))}
        </div>
      )}
    </>
  )
}

export function Editor() {
  const { id } = useParams()
  const q = useQuery({ ...resource<Commute>('/commutes/' + id), enabled: !!id })
  if (id && q.error) return <ErrorBox error={q.error} />
  if (id && !q.data) return <Loading />
  return <CommuteForm key={id} c={q.data} />
}
function CommuteForm({ c }: { c?: Commute }) {
  const state = useLocation().state as { pair?: PairValue; clock?: string } | null
  const [pair, set] = useState<PairValue>(c ? [c.origin, c.destination] : (state?.pair ?? [null, null]))
  const navigate = useNavigate()
  const s = c?.schedule
  const save = useMutation({
    mutationFn: (data: FormData) => {
      const error = pairError(pair)
      if (error) throw new Error(error)
      if (!data.getAll('days').length) throw new Error('Select at least one travel day.')
      if (!String(data.get('name')).trim()) throw new Error('Enter a commute name.')
      const minutesBefore = Number(data.get('before')),
        minutesAfter = Number(data.get('after'))
      if (!minutesBefore && !minutesAfter) throw new Error('Set a positive monitoring window.')
      return write<Commute>(c ? '/commutes/' + c.id : '/commutes', c ? 'PUT' : 'POST', {
        name: data.get('name'),
        active: data.has('active'),
        originCode: pair[0]!.code,
        destinationCode: pair[1]!.code,
        delayThresholdMinutes: Number(data.get('threshold')),
        schedule: {
          days: data.getAll('days'),
          enabled: data.has('enabled'),
          preferredTime: data.get('time'),
          basis: data.get('basis'),
          minutesBefore,
          minutesAfter,
        },
      })
    },
    onSuccess: async (item) => {
      await refresh()
      navigate('/commutes/' + item.id + (c ? '' : '#preferences'), { replace: true })
    },
  })
  return (
    <>
      <Title
        title={c ? 'Edit commute' : 'Add commute'}
        subtitle="Set a weekly schedule in Amsterdam time."
      />
      <form
        className="stack editor"
        onSubmit={(e) => {
          e.preventDefault()
          save.mutate(new FormData(e.currentTarget))
        }}
      >
        <section className="card stack">
          <h2>Journey</h2>
          <label>
            Commute name
            <input
              name="name"
              required
              maxLength={100}
              defaultValue={c?.name}
              placeholder="Morning commute"
            />
          </label>
          <Stations pair={pair} set={set} />
          <label className="check">
            <input type="checkbox" name="active" defaultChecked={c?.active ?? true} />
            Active commute
          </label>
        </section>
        <section className="card stack">
          <h2>Travel schedule</h2>
          <div className="filters">
            <label>
              Schedule by
              <select name="basis" defaultValue={s?.basis}>
                <option value="DEPARTURE">Departure</option>
                <option value="ARRIVAL">Arrival</option>
              </select>
            </label>
            <label>
              Preferred time
              <input
                name="time"
                type="time"
                required
                defaultValue={s?.preferredTime.slice(0, 5) ?? state?.clock ?? '08:00'}
              />
            </label>
          </div>
          <fieldset>
            <legend>Travel days</legend>
            <div className="days">
              {days.map((day, i) => (
                <label key={day}>
                  <input
                    name="days"
                    type="checkbox"
                    value={day}
                    defaultChecked={s ? s.days.includes(day) : i < 5}
                  />
                  {pretty(day.slice(0, 3))}
                </label>
              ))}
            </div>
          </fieldset>
          <div className="filters">
            {(
              [
                ['Minutes before', 'before', s?.minutesBefore ?? 30],
                ['Minutes after', 'after', s?.minutesAfter ?? 15],
                ['Delay threshold (min)', 'threshold', c?.delayThresholdMinutes ?? 5],
              ] as const
            ).map(([label, key, value]) => (
              <label key={key}>
                {label}
                <input
                  type="number"
                  name={key}
                  required
                  min="0"
                  max={key === 'threshold' ? 2147483647 : 720}
                  defaultValue={value}
                />
              </label>
            ))}
          </div>
          <label className="check">
            <input name="enabled" type="checkbox" defaultChecked={s?.enabled ?? true} />
            Enable scheduled monitoring
          </label>
          <p>
            Both the commute and schedule must be active. Manage notification channels on the commute
            page.
          </p>
        </section>
        <ErrorBox error={save.error} />
        <div className="flex gap-3">
          <button className="btn primary" disabled={save.isPending}>
            {save.isPending ? 'Saving…' : 'Save commute'}
          </button>
          <Link className="btn" to={c ? '/commutes/' + c.id : '/commutes'}>
            Cancel
          </Link>
        </div>
      </form>
    </>
  )
}
function PreferenceForm({ id }: { id: string }) {
  const path = '/commutes/' + id + '/preferences'
  const q = useQuery(resource<Preferences>(path))
  const save = useMutation({
    mutationFn: (data: FormData) =>
      write(path, 'PUT', {
        ...Object.fromEntries(flags.map(([key]) => [key, data.has(key)])),
        delayThresholdMinutes: Number(data.get('threshold')),
      }),
    onSuccess: refresh,
  })
  const flags = [
    ['delays', 'Delays'],
    ['cancellations', 'Cancellations'],
    ['disruptions', 'Disruptions and works'],
    ['weather', 'Weather warnings'],
    ['inApp', 'In-app notifications'],
    ['email', 'Email notifications'],
  ] as const
  const p = q.data
  if (q.error) return <ErrorBox error={q.error} />
  if (!p) return <Loading />
  return (
    <form
      className="card stack"
      id="preferences"
      onChange={() => save.reset()}
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate(new FormData(e.currentTarget))
      }}
    >
      <h2>Notification preferences</h2>
      <p>
        Select alerts and at least one channel to receive updates. Email requires a configured mail
        server.
      </p>
      {flags.map(([key, label], i) => (
        <label key={key} className={'check ' + (i === 4 ? 'border-t border-slate-200 pt-4' : '')}>
          <input name={key} type="checkbox" defaultChecked={p[key]} />
          {label}
        </label>
      ))}
      <label>
        Delay threshold (min)
        <input
          required
          type="number"
          min="0"
          max={2147483647}
          name="threshold"
          defaultValue={p.delayThresholdMinutes}
        />
      </label>
      <ErrorBox error={save.error} />
      {save.isSuccess && <p role="status">Preferences saved.</p>}
      <button className="btn primary" disabled={save.isPending}>
        Save preferences
      </button>
    </form>
  )
}
function ActiveAlerts({ id }: { id: string }) {
  const [page, set] = useState(0)
  const q = useQuery({
    ...resource<Page<Alert>>('/alerts?active=true&commuteId=' + id + '&page=' + page),
    refetchInterval: 180000,
  })
  return (
    <section className="card stack">
      <h2>Active alerts</h2>
      {q.error ? (
        <ErrorBox error={q.error} />
      ) : !q.data ? (
        <Loading />
      ) : !q.data.items.length ? (
        <p>No open alerts</p>
      ) : (
        q.data.items.map((a) => (
          <div key={a.id}>
            <Badge value={a.severity} /> <strong>{a.title}</strong>
            <p>{a.description}</p>
          </div>
        ))
      )}
      <Pager page={page} pages={q.data?.totalPages ?? 0} change={set} />
    </section>
  )
}
export function Detail() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const { hash } = useLocation()
  const path = '/commutes/' + id
  const q = useQuery(resource<Commute>(path))
  const history = useQuery(analytics(id))
  const remove = useMutation({
    mutationFn: () => write(path, 'DELETE'),
    onSuccess() {
      navigate('/commutes', { replace: true })
      void refresh()
    },
  })
  const c = q.data
  useEffect(() => {
    if (c && hash === '#preferences') document.getElementById('preferenceArea')?.scrollIntoView()
  }, [hash, c])
  if (q.error) return <ErrorBox error={q.error} />
  if (!c) return <Loading />
  return (
    <>
      <Title
        title={c.name}
        subtitle="Commute details and travel updates"
        action={
          <div className="flex gap-2">
            <Toggle c={c} />
            <Link className="btn" to={path + '/edit'}>
              <Pencil />
              Edit
            </Link>
          </div>
        }
      />
      <div className="columns">
        <div className="stack">
          <section className="card stack">
            <Summary c={c} />
            <p>
              Monitoring from {c.schedule.minutesBefore} min before until {c.schedule.minutesAfter} min
              after · Threshold {c.delayThresholdMinutes} min
            </p>
            <ManualCheck commute={c} />
            <h2>Scheduled checks</h2>
            <Current commute={c} />
          </section>
          <ActiveAlerts id={id} />
          <div className="bar">
            <h2>Personal monitoring · Last 30 days</h2>
            <Link className="link" to={'/analytics?commute=' + id}>
              Analytics <ArrowRight />
            </Link>
          </div>
          {history.error ? (
            <ErrorBox error={history.error} />
          ) : !history.data ? (
            <Loading />
          ) : history.data.metrics.journeys ? (
            <Metrics report={history.data} />
          ) : (
            <p>No monitored departures in this period.</p>
          )}
        </div>
        <div id="preferenceArea">
          <PreferenceForm key={id} id={id} />
        </div>
      </div>
      <RoutePerformance pair={[c.origin, c.destination]} />
      <ErrorBox error={remove.error} />
      <button
        className="btn danger self-start"
        disabled={remove.isPending}
        onClick={() => {
          if (
            window.confirm(
              'Delete this commute and all its history, alerts and notifications? This cannot be undone.',
            )
          )
            remove.mutate()
        }}
      >
        <Trash2 />
        Delete commute
      </button>
    </>
  )
}
