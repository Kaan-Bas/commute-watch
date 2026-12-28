import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router-dom'
import { ArrowRight, Eye, EyeOff } from 'lucide-react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { zodResolver } from '@hookform/resolvers/zod'
import { Brand, ErrorBox } from '../shared/ui'
import Scene from '../shared/Scene'
import { client, session, write } from '../shared/api'

export function Auth({ registering = false }: { registering?: boolean }) {
  const navigate = useNavigate()
  const [show, setShow] = useState(false)
  const name = registering ? z.string().trim().min(1, 'Enter your name').max(80) : z.string().optional()
  const schema = z.object({
    firstName: name,
    lastName: name,
    email: z.email('Enter a valid email address').max(254),
    password: z
      .string()
      .min(registering ? 15 : 1, registering ? 'Use at least 15 characters' : 'Enter your password')
      .max(128),
  })
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm({ resolver: zodResolver(schema) })
  const sign = useMutation({
    gcTime: 0,
    mutationFn: async (values: z.infer<typeof schema>) => {
      if (registering) await write('/auth/register', 'POST', values)
      await write('/auth/login', 'POST', { email: values.email, password: values.password })
      client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'session' })
      await client.invalidateQueries({ queryKey: session.queryKey })
      navigate('/', { replace: true })
    },
  })
  return (
    <main className="auth">
      <section>
        <Brand />
        <form noValidate onSubmit={handleSubmit((v) => sign.mutate(v))}>
          <div>
            <h1>{registering ? 'Create your account' : 'Welcome back'}</h1>
            <p>
              {registering
                ? 'Start tracking your daily train journeys.'
                : 'Sign in to your CommuteWatch account.'}
            </p>
          </div>
          {registering && (
            <div className="grid grid-cols-2 gap-3">
              <label>
                First name
                <input autoComplete="given-name" {...register('firstName')} />
              </label>
              <label>
                Last name
                <input autoComplete="family-name" {...register('lastName')} />
              </label>
            </div>
          )}
          <label>
            Email address
            <input
              placeholder="you@example.com"
              autoComplete="email"
              type="email"
              {...register('email')}
            />
          </label>
          <div>
            <label htmlFor="password">Password</label>
            <div className="relative">
              <input
                id="password"
                autoComplete={registering ? 'new-password' : 'current-password'}
                type={show ? 'text' : 'password'}
                placeholder={registering ? 'At least 15 characters' : 'Enter your password'}
                {...register('password')}
              />
              <button
                type="button"
                className="reveal"
                aria-label={show ? 'Hide password' : 'Show password'}
                onClick={() => setShow(!show)}
              >
                {show ? <EyeOff /> : <Eye />}
              </button>
            </div>
          </div>
          <ErrorBox
            error={
              sign.error ||
              (Object.keys(errors).length ? new Error(Object.values(errors)[0]?.message) : null)
            }
          />
          <button className="btn primary" disabled={sign.isPending}>
            {sign.isPending ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}
            <ArrowRight />
          </button>
          <p className="text-center">
            {registering ? 'Already have an account?' : 'New to CommuteWatch?'}{' '}
            <Link className="link" to={registering ? '/login' : '/register'}>
              {registering ? 'Sign in' : 'Create an account'}
            </Link>
          </p>
        </form>
      </section>
      <aside>
        <Scene />
        <div>
          <h2>
            Your commute,
            <br />
            under control.
          </h2>
          <p>Train updates, weather and travel alerts for your daily journeys across the Netherlands.</p>
        </div>
      </aside>
    </main>
  )
}
