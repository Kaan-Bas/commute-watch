import '@testing-library/jest-dom/vitest'
import { afterEach, vi } from 'vitest'
import { cleanup } from '@testing-library/react'
import { client } from '../shared/api'
afterEach(() => {
  cleanup()
  client.clear()
  vi.unstubAllGlobals()
})
