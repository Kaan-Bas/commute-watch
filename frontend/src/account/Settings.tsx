import { useMutation, useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { LogOut, ChevronRight } from 'lucide-react'
import { clearSession, client, commutes, write } from '../shared/api'
import { BlankCommutes, ErrorBox, Loading, Title } from '../shared/ui'
import { date, pretty } from '../shared/time'
import type { User } from '../shared/models'
export function Settings({ user }: { user: User }) {
  const routes = useQuery(commutes)

  const logout = useMutation({
    mutationFn: () => write('/auth/logout', 'POST'),
    onSuccess() {
      clearSession()
    },
  })
  const profile = useMutation({
    mutationFn: (body: FormData) => write<User>('/users/me', 'PATCH', Object.fromEntries(body)),
    onSuccess(value) {
      client.setQueryData(['session'], value)
    },
  })
  return (
    <>
      <Title title="Settings" subtitle="Manage your personal information and notifications." />
      <div className="columns">
        <form
          className="card stack"
          onChange={() => profile.reset()}
          onSubmit={(e) => {
            e.preventDefault()
            profile.mutate(new FormData(e.currentTarget))
          }}
        >
          <h2>Personal information</h2>
          <label>
            First name
            <input name="firstName" required maxLength={80} defaultValue={user.firstName} />
          </label>
          <label>
            Last name
            <input name="lastName" required maxLength={80} defaultValue={user.lastName} />
          </label>
          <label>
            Email address
            <input name="email" type="email" required maxLength={254} defaultValue={user.email} />
          </label>
          <ErrorBox error={profile.error} />
          {profile.isSuccess && <p role="status">Profile updated.</p>}
          <button className="btn primary self-start" disabled={profile.isPending}>
            Save changes
          </button>
        </form>
        <div className="stack">
          <section className="card stack">
            <h2>Account</h2>
            <p>
              {pretty(user.role)} · {pretty(user.status)} · Joined{' '}
              {date(user.createdAt, { dateStyle: 'medium' })}
            </p>
            <ErrorBox error={logout.error} />
            <button
              className="btn self-start"
              onClick={() => logout.mutate()}
              disabled={logout.isPending}
            >
              <LogOut />
              Sign out
            </button>
          </section>
          <section className="card">
            <h2>Notification preferences</h2>
            <p>Choose categories and channels for each commute.</p>
            {routes.isPending ? <Loading /> : routes.error ? <ErrorBox error={routes.error} /> : null}
            {routes.data?.length === 0 && <BlankCommutes />}
            {routes.data?.map((c) => (
              <Link className="row" key={c.id} to={'/commutes/' + c.id + '#preferences'}>
                {c.name}
                <ChevronRight />
              </Link>
            ))}
          </section>
        </div>
      </div>
    </>
  )
}
