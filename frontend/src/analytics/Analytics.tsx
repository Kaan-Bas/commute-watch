import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import Charts from './Charts'
import { ChartNoAxesCombined } from 'lucide-react'
import { analytics, commutes } from '../shared/api'
import { date, localDay, shift, number } from '../shared/time'
import { Title, Loading, Empty, ErrorBox } from '../shared/ui'
import { Archive } from './Archive'
import { Metrics } from './Metrics'

export default function Analytics() {
  const [params] = useSearchParams()
  const archive = params.get('mode') === 'archive'
  return (
    <>
      <Title
        title="Travel analytics"
        subtitle={
          archive
            ? 'Direct train performance from published railway records.'
            : 'Estimates from monitored journeys, by planned departure date.'
        }
      />
      <nav className="modes" aria-label="Analytics mode">
        <Link aria-current={!archive ? 'page' : undefined} to="/analytics">
          Personal commutes
        </Link>
        <Link aria-current={archive ? 'page' : undefined} to="/analytics?mode=archive">
          Historical routes
        </Link>
      </nav>
      {archive ? <Archive /> : <Personal />}
    </>
  )
}
function Personal() {
  const [params, setParams] = useSearchParams()
  const id = params.get('commute') || ''
  const [to, setTo] = useState(localDay())
  const [from, setFrom] = useState(shift(to, -29))
  const list = useQuery(commutes)
  const valid = !!from && !!to && from <= to && Date.parse(to) - Date.parse(from) < 366 * 86400000
  const query = useQuery({ ...analytics(id, '?from=' + from + '&to=' + to), enabled: valid })
  const r = query.data
  return (
    <>
      <div className="card filters">
        <label>
          Commute
          <select
            value={id}
            onChange={(e) => setParams(e.target.value ? { commute: e.target.value } : {})}
          >
            <option value="">All commutes</option>
            {list.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          From
          <input type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
        </label>
        <label>
          To
          <input type="date" value={to} max={localDay()} onChange={(e) => setTo(e.target.value)} />
        </label>
      </div>
      <ErrorBox error={list.error || query.error} />
      {!valid ? (
        <p role="alert">Select a date range of 1–366 days.</p>
      ) : query.isPending ? (
        <Loading />
      ) : (
        r &&
        (!r.metrics.journeys ? (
          <section className="card">
            <Empty>
              <ChartNoAxesCombined />
              <h2>No journey history yet</h2>Try a different date range or check back after a monitored
              departure.{' '}
              <Link className="link" to="/analytics?mode=archive">
                Explore historical train services
              </Link>
            </Empty>
          </section>
        ) : (
          <>
            <p>
              {r.metrics.journeys} unique departures · {r.metrics.delaySamples} delay estimates · Latest
              observation {date(r.latestObservation)}
              {r.metrics.delaySamples < 10 ? ' · Limited coverage' : ''}
            </p>
            <Metrics full report={r} />
            {r.metrics.delaySamples ? (
              <Charts report={r} />
            ) : (
              <Empty>No delay estimates available for this period.</Empty>
            )}
            <section className="card">
              <h2>Precipitation and delay</h2>
              {r.weather.length ? (
                <>
                  {r.weather.map((p) => (
                    <div key={p.label} className="row">
                      {p.label} forecast · {p.samples} estimates
                      <strong>{number(p.averageDelay, ' min')}</strong>
                    </div>
                  ))}
                  <p>Departure forecasts only. This comparison does not establish a cause.</p>
                </>
              ) : (
                <p>Requires at least five delay estimates each with wet and dry departure forecasts.</p>
              )}
            </section>
          </>
        ))
      )}
      <details className="card">
        <summary>How estimates are calculated</summary>
        <p className="mt-4">
          The latest snapshot per route and planned departure is used. These are estimates, not verified
          arrivals. Delay uses the larger known endpoint delay, with early running counted as zero.
          On-time journeys have zero delay. Reliability counts journeys within five minutes, including
          cancellations as failures. Unknown values are excluded from each metric. Disruptions include
          engineering works. All times use Europe/Amsterdam.
        </p>
      </details>
    </>
  )
}
