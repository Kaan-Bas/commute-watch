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
import { date, days, pretty, number } from '../shared/time'
import type { Report } from '../shared/models'

export default function Charts({ report: r }: { report: Report }) {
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
                <CartesianGrid vertical={false} stroke="var(--color-stroke)" />
                <XAxis dataKey="label" minTickGap={30} />
                <YAxis />
                <Tooltip />
                <Line
                  type="linear"
                  dataKey="averageDelay"
                  name="Avg. delay"
                  unit=" min"
                  stroke="var(--color-gold-deep)"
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
                <CartesianGrid vertical={false} stroke="var(--color-stroke)" />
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
                  fill="var(--color-gold)"
                  maxBarSize={38}
                  isAnimationActive={false}
                />
                <Bar
                  dataKey="overFive"
                  name="Over 5 min"
                  stackId="a"
                  fill="#cf592c"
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
