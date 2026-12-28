import type { ReactNode } from 'react'
import {
  AlertCircle,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  LoaderCircle,
  TrainFront,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { pretty } from './time'
export function Brand() {
  return (
    <span className="brand">
      <img width="38" height="38" src="/mark.svg" alt="" />
      Commute<span>Watch</span>
    </span>
  )
}
export function ErrorBox({ error }: { error: unknown }) {
  return error ? (
    <div role="alert" className="error">
      <AlertCircle size={17} />
      {error instanceof Error ? error.message : 'Please try again.'}
    </div>
  ) : null
}
export function Loading() {
  return (
    <div className="empty" role="status">
      <LoaderCircle className="animate-spin" /> Loading…
    </div>
  )
}
export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty">{children}</div>
}
export function Title({
  title,
  subtitle,
  action,
}: {
  title: string
  subtitle: string
  action?: ReactNode
}) {
  return (
    <header className="heading">
      <div>
        <h1>{title}</h1>
        <p>{subtitle}</p>
      </div>
      {action}
    </header>
  )
}
export function Badge({ value }: { value: string }) {
  return <span className={'badge ' + value.toLowerCase()}>{pretty(value)}</span>
}
export function Pair({ from, to }: { from: string; to: string }) {
  return (
    <span className="pair">
      {from}
      <ArrowRight size={17} />
      {to}
    </span>
  )
}
export function BlankCommutes() {
  return (
    <Empty>
      <TrainFront />
      No saved commutes yet.{' '}
      <Link className="link" to="/commutes/new">
        Add a commute
      </Link>
    </Empty>
  )
}
export function Pager({
  page,
  pages,
  change,
}: {
  page: number
  pages: number
  change: (n: number) => void
}) {
  return pages > 1 ? (
    <div className="flex items-center justify-center gap-4 py-4">
      <button
        className="icon"
        aria-label="Previous page"
        disabled={!page}
        onClick={() => change(page - 1)}
      >
        <ChevronLeft />
      </button>
      {page + 1} / {pages}
      <button
        className="icon"
        aria-label="Next page"
        disabled={page + 1 >= pages}
        onClick={() => change(page + 1)}
      >
        <ChevronRight />
      </button>
    </div>
  ) : null
}
