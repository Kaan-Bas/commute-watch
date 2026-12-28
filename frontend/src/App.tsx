import { useEffect, useState, lazy, Suspense } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, NavLink, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import {
  FlaskConical,
  Bell,
  CalendarDays,
  ChartNoAxesCombined,
  ChevronRight,
  LayoutDashboard,
  Map,
  Menu,
  Settings2,
  TrainFront,
  TriangleAlert,
  X,
} from 'lucide-react'
import { session, useUnread, client, features as featureOptions } from './shared/api'
import type { User } from './shared/models'
import { Brand, ErrorBox, Loading } from './shared/ui'
import { date } from './shared/time'
import { Auth } from './account/Auth'
import { Settings } from './account/Settings'
import Dashboard from './dashboard/Dashboard'
import { Commutes, Detail, Editor } from './commutes/Commutes'
import { Planner, Disruptions } from './travel/Travel'
import { Notifications } from './notifications/Notifications'
const Simulator = lazy(() => import('./demo/Simulator'))
const Analytics = lazy(() => import('./analytics/Analytics'))
const links = [
  ['/', 'Dashboard', LayoutDashboard],
  ['/commutes', 'My commutes', TrainFront],
  ['/planner', 'Travel planner', Map],
  ['/disruptions', 'Disruptions', TriangleAlert],
  ['/notifications', 'Notifications', Bell],
  ['/analytics', 'Analytics', ChartNoAxesCombined],
  ['/simulator', 'Scenario lab', FlaskConical],
  ['/settings', 'Settings', Settings2],
] as const
function Shell({ user }: { user: User }) {
  const [open, setOpen] = useState(false)
  const { pathname, hash } = useLocation()
  const features = useQuery(featureOptions)
  const demo = features.data?.simulator
  const count = useUnread().data?.count
  const initials = user.firstName[0] + user.lastName[0]
  useEffect(() => {
    const desktop = window.matchMedia('(min-width:1001px)')
    function close() {
      if (desktop.matches) setOpen(false)
    }
    desktop.addEventListener('change', close)
    return () => desktop.removeEventListener('change', close)
  }, [])
  const title = links.find(([path]) => path !== '/' && pathname.startsWith(path))?.[1] ?? 'Dashboard'
  useEffect(() => {
    if (!hash) window.scrollTo(0, 0)
  }, [pathname, hash])
  useEffect(() => {
    const close = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false)
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [])
  return (
    <div className="app">
      {open && <button className="veil" aria-label="Close navigation" onClick={() => setOpen(false)} />}
      <aside className={'sidebar ' + (open ? 'visible' : '')}>
        <div className="bar">
          <Brand />
          <button className="mobile icon" aria-label="Close menu" onClick={() => setOpen(false)}>
            <X />
          </button>
        </div>
        <nav>
          {links
            .filter(([href]) => href !== '/simulator' || demo)
            .map(([href, label, Icon], i) => (
              <div key={href}>
                {(i === 0 || href === '/settings') && <small>{i ? 'Account' : 'Workspace'}</small>}
                <NavLink onClick={() => setOpen(false)} to={href} end={href === '/'}>
                  <Icon />
                  {label}
                  {href === '/notifications' && !!count && <b className="dot">{count}</b>}
                </NavLink>
              </div>
            ))}
        </nav>
        <Link onClick={() => setOpen(false)} className="identity" to="/settings">
          <span className="avatar">{initials}</span>
          <div>
            <strong>
              {user.firstName} {user.lastName}
            </strong>
            <p>{user.email}</p>
          </div>
          <ChevronRight size={16} />
        </Link>
      </aside>
      <div className="frame" inert={open}>
        <div className="top">
          <button
            className="icon mobile"
            aria-label="Open menu"
            aria-expanded={open}
            onClick={() => setOpen(true)}
          >
            <Menu />
          </button>
          <strong>{title}</strong>
          <span className="today">
            <CalendarDays size={17} />
            {date(new Date(), { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric' })}
          </span>
          <Link
            to="/notifications"
            className="icon relative"
            aria-label={'Notifications' + (count ? ' (' + count + ' unread)' : '')}
          >
            <Bell />
            {!!count && <i />}
          </Link>
          <Link className="avatar" aria-label="Profile settings" to="/settings">
            {initials}
          </Link>
        </div>
        <main className="content">
          <Suspense fallback={<Loading />}>
            <Routes>
              <Route path="/" element={<Dashboard user={user} />} />
              <Route path="/commutes" element={<Commutes />} />
              <Route path="/commutes/new" element={<Editor />} />
              <Route path="/commutes/:id" element={<Detail />} />
              <Route path="/commutes/:id/edit" element={<Editor />} />
              <Route path="/planner" element={<Planner />} />
              <Route path="/disruptions" element={<Disruptions />} />
              {demo && <Route path="/simulator" element={<Simulator />} />}
              {features.isPending && <Route path="/simulator" element={<Loading />} />}
              <Route path="/analytics" element={<Analytics />} />
              <Route path="/notifications" element={<Notifications />} />
              <Route path="/settings" element={<Settings user={user} />} />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          </Suspense>
        </main>
      </div>
    </div>
  )
}
export function App() {
  const me = useQuery(session)
  useEffect(() => {
    if (me.data === null) client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'session' })
  }, [me.data])
  if (me.isPending) return <Loading />
  if (me.isError)
    return (
      <main className="card stack m-8">
        <ErrorBox error={me.error} />
        <button className="btn" onClick={() => me.refetch()}>
          Reconnect
        </button>
      </main>
    )
  if (me.data) return <Shell key={me.data.id} user={me.data} />
  return (
    <Routes>
      <Route path="/login" element={<Auth key="login" />} />
      <Route path="/register" element={<Auth key="register" registering />} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  )
}
