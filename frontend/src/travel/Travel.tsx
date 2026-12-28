import { RoutePerformance } from '../analytics/Archive'
import { useState, useEffect } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { Search, Plus, TrainFront, ArrowRight, TriangleAlert, Construction } from 'lucide-react'
import { resource, disruptions } from '../shared/api'
import { Title, Loading, Empty, ErrorBox, Badge } from '../shared/ui'
import { date, time, localDay, instant, number, pretty } from '../shared/time'
import type { Trip, RailEvent, Stop } from '../shared/models'
import { Stations, pairError, type PairValue } from './Stations'
function Stopping({ stop: s }: { stop: Stop }) {
  return (
    <div>
      <strong>{s.stationName || s.stationCode || 'Unknown stop'}</strong>
      <p>
        Planned {date(s.plannedTime)} · Platform {s.plannedPlatform ?? '—'}
      </p>
      <p>
        Updated {date(s.updatedTime)} · Platform {s.updatedPlatform ?? '—'}
      </p>
      <small>
        Delay {number(s.delaySeconds === null ? null : Math.max(0, s.delaySeconds / 60), ' min')}
      </small>
    </div>
  )
}
function Option({ trip: t }: { trip: Trip }) {
  const a = t.legs[0].departure,
    b = t.legs[t.legs.length - 1].arrival
  const cancelled = t.cancelled || t.legs.some((l) => l.cancelled || l.partiallyCancelled)
  return (
    <details className="card">
      <summary>
        <div className="flex flex-wrap gap-4 items-center">
          <h2 className="flex items-center gap-3">
            {time(a.plannedTime)}
            <ArrowRight />
            {time(b.plannedTime)}
          </h2>
          <span>
            {number(t.plannedDurationMinutes, ' min')} ·{' '}
            {t.transfers === 0 ? 'Direct' : number(t.transfers) + ' transfers'}
          </span>
          <Badge
            value={
              cancelled
                ? 'CANCELLED'
                : (a.delaySeconds ?? 0) > 0 || (b.delaySeconds ?? 0) > 0
                  ? 'DELAYED'
                  : b.delaySeconds == null || a.delaySeconds == null || t.cancelled == null
                    ? 'UNKNOWN'
                    : 'ON TIME'
            }
          />
        </div>
      </summary>
      <p className="mt-4">
        Updated duration {number(t.updatedDurationMinutes, ' min')} · Arrival delay{' '}
        {number(b.delaySeconds == null ? null : Math.max(b.delaySeconds / 60, 0), ' min')} · Cancellation{' '}
        {cancelled ? 'reported' : t.cancelled === false ? 'none reported' : 'unknown'}
      </p>
      {t.legs.map((l, i) => (
        <div className="row wrap" key={i}>
          <span className="inline-flex items-center gap-2">
            <TrainFront />
            {l.trainType || 'Service'}
            {(l.cancelled || l.partiallyCancelled) && ' · Cancelled'}
          </span>
          <Stopping stop={l.departure} />
          <ArrowRight />
          <Stopping stop={l.arrival} />
        </div>
      ))}
    </details>
  )
}
export function Planner() {
  const [pair, setPair] = useState<PairValue>([null, null])
  const [day, setDay] = useState(localDay())
  const [clock, setClock] = useState(time(new Date().toISOString()))
  const [path, setPath] = useState('')
  const [error, setError] = useState('')
  const q = useQuery({ ...resource<Trip[]>(path), enabled: !!path, refetchOnWindowFocus: false })
  function find() {
    const message = pairError(pair)
    setError(message)
    if (message) return
    const departure = instant(day, clock)
    if (time(departure) !== clock) {
      setError('This time does not exist in Amsterdam on this date.')
      return
    }
    const next =
      '/trips?' +
      new URLSearchParams({
        from: pair[0]!.code,
        to: pair[1]!.code,
        departureTime: departure.toISOString(),
      })
    if (path === next) void q.refetch()
    else setPath(next)
  }
  return (
    <>
      <Title title="Travel planner" subtitle="Find a connection between Dutch railway stations." />
      <form
        className="card stack"
        onSubmit={(e) => {
          e.preventDefault()
          find()
        }}
      >
        <Stations
          pair={pair}
          set={(p) => {
            setPath('')
            setPair(p)
          }}
        />
        <div className="filters">
          <label>
            Departure date
            <input
              type="date"
              required
              value={day}
              onChange={(e) => {
                setDay(e.target.value)
                setPath('')
              }}
            />
          </label>
          <label>
            Time in Amsterdam
            <input
              type="time"
              required
              value={clock}
              onChange={(e) => {
                setClock(e.target.value)
                setPath('')
              }}
            />
          </label>
          <button className="btn primary" disabled={q.isFetching}>
            <Search />
            Find journeys
          </button>
        </div>
        <ErrorBox error={error ? new Error(error) : null} />
      </form>
      {!pairError(pair) && (
        <Link className="link" to="/commutes/new" state={{ pair, clock }}>
          <Plus />
          Save as recurring commute
        </Link>
      )}
      {!pairError(pair) && <RoutePerformance pair={pair} compact />}
      {path &&
        (q.isFetching ? (
          <Loading />
        ) : q.error ? (
          <ErrorBox error={q.error} />
        ) : q.data?.length ? (
          <>
            <h2>Journey options</h2>
            {q.data.map((t, i) => (
              <Option key={i} trip={t} />
            ))}
          </>
        ) : (
          <Empty>No connections returned</Empty>
        ))}
    </>
  )
}
function railway(e: RailEvent) {
  return e.sections
    .map((s) =>
      (s.affectedStations.length ? s.affectedStations : s.stations)
        .map((st) => st.name || st.code)
        .join(' → '),
    )
    .filter(Boolean)
}
export function Incident({ event: e, small = false }: { event: RailEvent; small?: boolean }) {
  const works = e.type === 'MAINTENANCE'
  const Icon = works ? Construction : TriangleAlert
  const alternatives = [
    ...e.alternativeTransport.flatMap((t) => [
      t.description,
      ...t.boardingPoints.map((p) => [p.station?.name, p.description].filter(Boolean).join(' · ')),
    ]),
    ...e.periods.map((p) => p.alternativeTransport),
  ].filter(Boolean)
  const body = (
    <>
      <span className={'symbol ' + (works ? 'amber' : 'red')}>
        <Icon />
      </span>
      <div className="grow min-w-0">
        <strong>{e.title}</strong>
        <p>
          {pretty(e.type)} · {e.active ? 'Active' : 'Inactive'}
          {e.expectedEndTime ? ' · Until ' + date(e.expectedEndTime) : ''}
        </p>
      </div>
    </>
  )
  if (small)
    return (
      <Link className="message" to={'/disruptions#' + e.id}>
        {body}
      </Link>
    )
  const sections = railway(e)
  return (
    <article id={e.id} className="card stack">
      <div className="flex items-center gap-3">
        {body}
        <Badge value={works ? 'WORKS' : e.type} />
      </div>
      <p>{e.description || 'No description available.'}</p>
      <div>
        <strong>Affected sections</strong>
        {sections.length ? sections.map((s, i) => <p key={i}>{s}</p>) : <p>Not specified</p>}
      </div>
      <div className="flex flex-wrap gap-x-6 gap-y-2">
        <span>Start · {date(e.startTime)}</span>
        <span>
          Expected end · {e.expectedEndTime ? date(e.expectedEndTime) : e.expectedDuration || 'Unknown'}
        </span>
        <span>NS impact · {e.impact ?? 'Unknown'}</span>
      </div>
      {e.sections.map(
        (s, i) =>
          (s.consequence || s.severity) && (
            <p key={i}>
              {[s.consequence, s.severity ? pretty(s.severity) : null].filter(Boolean).join(' · ')}
            </p>
          ),
      )}
      {e.additionalTravelTime && <p>Extra travel time · {e.additionalTravelTime}</p>}
      {!!alternatives.length && (
        <div>
          <strong>Alternative transport</strong>
          {[...new Set(alternatives)].map((a) => (
            <p key={a}>{a}</p>
          ))}
        </div>
      )}
    </article>
  )
}
export function Disruptions() {
  const q = useQuery(disruptions)
  const { hash } = useLocation()
  useEffect(() => {
    if (q.data && hash) document.getElementById(hash.slice(1))?.scrollIntoView()
  }, [hash, q.data])
  const [filter, set] = useState('')
  const [search, query] = useState('')
  const items = q.data?.filter(
    (e) =>
      (!filter || (filter === 'active' ? e.active : e.type === filter)) &&
      [
        e.title,
        e.description,
        ...railway(e),
        ...e.sections.flatMap((s) =>
          [...s.stations, ...s.affectedStations].flatMap((st) => [st.code, st.name]),
        ),
      ]
        .join(' ')
        .toLowerCase()
        .includes(search.toLowerCase().trim()),
  )
  return (
    <>
      <Title
        title="Disruptions"
        subtitle="Railway incidents and engineering works across the Netherlands."
      />
      <div className="card filters">
        <label>
          Search
          <input
            type="search"
            placeholder="Station, code or title"
            value={search}
            onChange={(e) => query(e.target.value)}
          />
        </label>
        <label>
          Show
          <select value={filter} onChange={(e) => set(e.target.value)}>
            <option value="">All reports</option>
            <option value="active">Active now</option>
            <option value="MAINTENANCE">Engineering works</option>
            <option value="DISRUPTION">Disruptions</option>
            <option value="CALAMITY">Calamities</option>
          </select>
        </label>
        <button className="btn" disabled={q.isFetching} onClick={() => q.refetch()}>
          Refresh
        </button>
      </div>
      {q.isPending ? (
        <Loading />
      ) : q.error ? (
        <ErrorBox error={q.error} />
      ) : items?.length ? (
        <>
          <p>
            {items.length} reports · Retrieved {date(items[0].retrievedAt)}
          </p>
          {items.map((e) => (
            <Incident event={e} key={e.type + e.id} />
          ))}
        </>
      ) : (
        <Empty>No matching reports</Empty>
      )}
    </>
  )
}
