import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import {
  BarChart,
  Bar,
  LineChart,
  Line,
  Tooltip,
  CartesianGrid,
  ResponsiveContainer,
  XAxis,
  YAxis,
  Legend,
} from 'recharts'
import { ChartNoAxesCombined } from 'lucide-react'
import { analytics, commutes } from '../shared/api'
import { date, days, localDay, shift, pretty, number } from '../shared/time'
import { Title, Loading, Empty, ErrorBox } from '../shared/ui'
import type { Report } from '../shared/models'
import { Archive } from './Archive'
import { Metrics } from './Metrics'

export function Charts({ report: r }: { report: Report }) {
  const archive = r.evidence === 'ARCHIVE'
  const showYear = archive && r.from.slice(0, 4) !== r.to.slice(0, 4)
  const daily = r.trends.daily.map((p) => ({
    ...p,
    averageDelay: p.averageDelay == null ? null : +p.averageDelay.toFixed(1),
    label: date(p.label + 'T12:00Z', {
      day: 'numeric',
      month: 'short',
      year: showYear ? 'numeric' : undefined,
    }),
  }))
  const weekly = r.trends.weekdays
    .filter((p) => p.samples)
    .map((p) => ({ ...p, label: pretty(days[+p.label - 1]).slice(0, 3) }))
  return (
    <>
      <div className="columns even">
        <section className="card">
          <h2>Average delay over time</h2>
          <p>Minutes per observed day</p>
          <div className="chart" role="group" aria-label="Average delay in minutes by day">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={daily} margin={{ top: 18, right: 16, left: -23, bottom: 0 }}>
                <CartesianGrid vertical={false} stroke="#e7edf5" />
                <XAxis dataKey="label" minTickGap={30} />
                <YAxis />
                <Tooltip />
                <Line
                  type="linear"
                  dataKey="averageDelay"
                  name="Avg. delay"
                  unit=" min"
                  stroke="#2266ee"
                  strokeWidth={3}
                  dot={daily.length > 31 ? false : { r: 3 }}
                  isAnimationActive={false}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </section>
        <section className="card">
          <h2>Delay by weekday</h2>
          <p>{archive ? 'Services by arrival delay' : 'Journeys by estimated delay'}</p>
          <div
            className="chart"
            role="group"
            aria-label={
              archive ? 'Direct services by weekday and arrival delay' : 'Journeys by weekday and delay'
            }
          >
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={weekly} margin={{ top: 18, left: -23 }}>
                <CartesianGrid vertical={false} stroke="#e7edf5" />
                <XAxis dataKey="label" />
                <YAxis allowDecimals={false} />
                <Legend itemSorter={null} />
                <Tooltip />
                <Bar
                  dataKey="onTime"
                  name="On time"
                  stackId="a"
                  fill="#148770"
                  maxBarSize={38}
                  isAnimationActive={false}
                />
                <Bar
                  dataKey="late"
                  name="Up to 5 min"
                  stackId="a"
                  fill="#3676ed"
                  maxBarSize={38}
                  isAnimationActive={false}
                />
                <Bar
                  dataKey="overFive"
                  name="Over 5 min"
                  stackId="a"
                  fill="#ef9241"
                  maxBarSize={38}
                  isAnimationActive={false}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </section>
      </div>
      <details className="card">
        <summary>View daily measurements</summary>
        {r.trends.daily.map((p) => (
          <div key={p.label} className="row">
            {p.label}
            <span>
              {number(p.averageDelay, ' min')} · {p.samples} {archive ? 'arrivals' : 'estimates'}
            </span>
          </div>
        ))}
      </details>
    </>
  )
}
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
      {archive ? <Archive charts={Charts} /> : <Personal />}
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
