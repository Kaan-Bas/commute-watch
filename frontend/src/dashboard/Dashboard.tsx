import { useState, useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import {
  ArrowRight,
  ChevronRight,
  TrainFront,
  CalendarClock,
  Map,
  Plus,
  CheckCircle2,
} from 'lucide-react'
import { commutes, disruptions, analytics } from '../shared/api'
import { days, shift, time, date, localDay, instant } from '../shared/time'
import { Title, Loading, ErrorBox, Pair, Empty } from '../shared/ui'
import type { User, Commute } from '../shared/models'
import Scene from '../shared/Scene'
import { Metrics } from '../analytics/Metrics'
import { Messages } from '../notifications/Notifications'
import { Add } from '../commutes/Commutes'
import { ManualPanel } from '../commutes/ManualCheck'
import { Current } from '../commutes/Status'
import { Incident } from '../travel/Travel'

export function upcoming(list: Commute[], now: Date) {
  const today = localDay(now)
  return list
    .filter((c) => c.active && c.schedule.enabled)
    .map((c) => {
      const s = c.schedule
      for (let i = -1; i <= 7; i++) {
        const day = shift(today, i)
        if (!s.days.includes(days[(new Date(day + 'T12:00Z').getUTCDay() + 6) % 7])) continue
        const target = instant(day, s.preferredTime.slice(0, 5))
        if (target.getTime() + s.minutesAfter * 60000 > now.getTime()) return { c, target }
      }
    })
    .filter((x) => x != null)
    .sort((a, b) => a.target.getTime() - b.target.getTime())
}

function RoutesPanel({ now }: { now: Date }) {
  const q = useQuery(commutes)
  if (q.isPending) return <Loading />
  if (q.error) return <ErrorBox error={q.error} />
  const next = upcoming(q.data, now)
  const first = next[0]
  if (!first)
    return (
      <>
        <section className="hero">
          <Scene banner />
          <div>
            <small>MY COMMUTES</small>
            <h2>{q.data.length ? 'Monitoring paused' : 'Set up your first commute'}</h2>
            <p>
              {q.data.length
                ? 'Activate a commute and its schedule to start receiving updates.'
                : 'Save your regular train journey for delay alerts, weather and travel advice.'}
            </p>
            <Link className="btn primary" to={q.data.length ? '/commutes' : '/commutes/new'}>
              {q.data.length ? (
                <>
                  <TrainFront />
                  My commutes
                </>
              ) : (
                <>
                  <Plus />
                  Add commute
                </>
              )}
            </Link>
            {!q.data.length && (
              <Link className="link ml-4" to="/analytics?mode=archive">
                Explore train archive <ArrowRight />
              </Link>
            )}
          </div>
        </section>
        {!!q.data.length && <ManualPanel list={q.data} />}
      </>
    )
  return (
    <>
      <section className="hero">
        <Scene banner />
        <div>
          <small>
            <CalendarClock size={16} />
            {first.target > now ? 'Next journey' : 'Scheduled journey'} ·{' '}
            {date(first.target, { weekday: 'short', day: 'numeric', month: 'short' })}
          </small>
          <h2>{first.c.name}</h2>
          <Pair from={first.c.origin.name} to={first.c.destination.name} />
          <p>
            {first.c.schedule.basis === 'ARRIVAL' ? 'Arrive by' : 'Depart at'}{' '}
            {time(first.target.toISOString())}
          </p>
          <Link className="btn primary" to={'/commutes/' + first.c.id}>
            View commute
            <ArrowRight />
          </Link>
        </div>
      </section>
      <ManualPanel list={q.data} initial={first.c.id} />
      <section className="card">
        <div className="bar">
          <h2>Journey status</h2>
          <Link className="link" to="/commutes">
            All commutes <ArrowRight />
          </Link>
        </div>
        {next.slice(0, 3).map(({ c, target }) => (
          <div key={c.id} className="stack">
            <Link className="row" to={'/commutes/' + c.id}>
              <strong>{c.name}</strong>
              <span>
                {date(target)} <ChevronRight className="inline" size={16} />
              </span>
            </Link>
            <Current commute={c} compact />
          </div>
        ))}
      </section>
    </>
  )
}
export default function Dashboard({ user }: { user: User }) {
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    const tick = setInterval(() => setNow(new Date()), 60000)
    return () => clearInterval(tick)
  }, [])
  const saved = useQuery(commutes)
  const stats = useQuery(analytics())
  const rail = useQuery({ ...disruptions, refetchInterval: 300000 })
  const active = rail.data?.filter((e) => e.active)
  const hour = Number(time(now).slice(0, 2))
  return (
    <>
      <Title
        title={
          'Good ' + (hour < 12 ? 'morning' : hour < 18 ? 'afternoon' : 'evening') + ', ' + user.firstName
        }
        subtitle="Here’s your travel overview for today."
        action={
          saved.data?.length ? (
            <Add />
          ) : (
            <Link className="btn" to="/planner">
              <Map />
              Plan journey
            </Link>
          )
        }
      />
      <RoutesPanel now={now} />
      <section className="stack">
        <div className="bar">
          <h2>Last 30 days</h2>
          <Link className="link" to="/analytics">
            View analytics
            <ArrowRight />
          </Link>
        </div>
        {stats.isPending ? (
          <Loading />
        ) : stats.error ? (
          <ErrorBox error={stats.error} />
        ) : (
          <>
            <Metrics report={stats.data} />
            <small>
              {stats.data.metrics.journeys
                ? 'Based on estimates · Last observation ' + date(stats.data.latestObservation)
                : 'Estimates appear after your first monitored departure.'}
            </small>
          </>
        )}
      </section>
      <div className="columns even">
        <section className="card">
          <div className="bar">
            <div>
              <h2>Active disruptions</h2>
              {rail.data?.length ? <small>Checked {date(rail.data[0].retrievedAt)}</small> : null}
            </div>
            <Link className="link" to="/disruptions">
              View all <ArrowRight />
            </Link>
          </div>
          {rail.isPending ? (
            <Loading />
          ) : rail.error ? (
            <ErrorBox error={rail.error} />
          ) : active?.length ? (
            active.slice(0, 3).map((e) => <Incident key={e.type + e.id} event={e} small />)
          ) : (
            <Empty>
              <CheckCircle2 />
              No active disruptions reported
            </Empty>
          )}
        </section>
        <section className="card">
          <div className="bar">
            <h2>Recent notifications</h2>
            <Link className="link" to="/notifications">
              View all <ArrowRight />
            </Link>
          </div>
          <Messages compact />
        </section>
      </div>
    </>
  )
}
