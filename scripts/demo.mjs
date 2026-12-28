// Local demo launcher. All paths are relative to the repository, including Docker bind mounts.
import { randomBytes } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, writeFileSync } from 'node:fs'
import { cacheArchive } from './archive-cache.mjs'
import { setTimeout as sleep } from 'node:timers/promises'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

process.chdir(fileURLToPath(new URL('../', import.meta.url)))
mkdirSync('.artifacts', { recursive: true })
const generated = '.artifacts/demo.env'
const instance = process.env.CW_DEMO_INSTANCE
if (instance && !/^[a-z0-9-]+$/.test(instance)) throw new Error('Invalid demo instance name')
const project = instance ? 'commutewatch-demo-' + instance : 'commutewatch-demo'
const config = ['compose', '-p', project, '-f', 'compose.yaml', '-f', 'compose.demo.yaml',
  '--profile', 'app']

// A clean checkout can run the archive and simulator without a subscription or a shared password.
if (!existsSync('.env') && !existsSync(generated)) {
  writeFileSync(generated, [
    'POSTGRES_DB=commutewatch',
    'POSTGRES_USER=commutewatch',
    'POSTGRES_PASSWORD=' + randomBytes(32).toString('hex'),
    '',
  ].join('\n'), { flag: 'wx', mode: 0o600 })
}
if (existsSync('.env')) config.push('--env-file', '.env')
if (existsSync(generated)) config.push('--env-file', generated)

function compose(...args) {
  const result = spawnSync('docker', [...config, ...args], { stdio: 'inherit', windowsHide: true })
  if (result.status !== 0) {
    console.error('Docker Compose failed. Check Docker and the configuration in docs/demo-guide.md.')
    process.exit(result.status ?? 1)
  }
}

if (process.argv[2] === 'stop') {
  compose('stop')
  process.exit(0)
}

const monthlyFile = /^services-\d{4}-(?:0[1-9]|1[0-2])\.csv\.gz$/
async function latestMonths() {
  const cached = () => readdirSync('.artifacts').filter(name => monthlyFile.test(name)).sort().slice(-3)
  if (process.argv[2] === 'offline') return cached()
  try {
    const response = await fetch('https://www.rijdendetreinen.nl/open-data/treinarchief',
      { signal: AbortSignal.timeout(15000) })
    if (!response.ok) throw new Error('HTTP ' + response.status)
    const links = (await response.text()).matchAll(
      /https:\/\/opendata\.rijdendetreinen\.nl\/public\/services\/(services-\d{4}-\d{2}\.csv\.gz)/g)
    const names = new Set(Array.from(links, match => match[1]).filter(name => monthlyFile.test(name)))
    if (names.size < 3) throw new Error('Incomplete archive index')
    return [...names].sort().slice(-3)
  } catch {
    console.warn('Archive index unavailable. Using cached months only. Check coverage in Analytics.')
    return cached()
  }
}

function importedMonths() {
  const result = spawnSync('docker', [...config, 'exec', '-T', 'postgres', 'sh', '-c',
    'psql -X -w -v ON_ERROR_STOP=1 -At -U "$POSTGRES_USER" -d "$POSTGRES_DB"'], {
    input: "SELECT filename FROM commutewatch.archive_imports WHERE status='COMPLETE' " +
      "AND from_date IS NULL AND to_date IS NULL AND selected > 0;",
    encoding: 'utf8', windowsHide: true,
  })
  // On first startup migrations may still be running. Stop IDs also deduplicate overlapping files.
  return new Set(result.status === 0 ? result.stdout.trim().split(/\r?\n/) : [])
}

compose('up', '--build', '-d', '--wait')
// Compose can report running before Spring finishes migrations and begins serving traffic.
for (let seconds = 0; ; seconds++) {
  const response = await fetch('http://127.0.0.1:5174/api/v1/auth/csrf',
    { signal: AbortSignal.timeout(1500) }).catch(() => null)
  await response?.body?.cancel()
  if (response?.ok) break
  if (seconds >= 60) throw new Error('Demo API did not become ready. Check the backend container.')
  await sleep(1000)
}
const imported = importedMonths()
const months = await latestMonths()
if (months.length < 3) {
  console.warn('Fewer than three monthly files cached. See docs/demo-guide.md to populate the cache.')
  process.exitCode = 1
}
for (const filename of months) {
  if (imported.has(filename)) {
    console.log('Already imported ' + filename)
    continue
  }
  const file = resolve('.artifacts', filename)
  if (!existsSync(file)) {
    console.log('Downloading ' + filename + ' from Rijden de Treinen (CC BY 4.0).')
    try {
      const response = await fetch('https://opendata.rijdendetreinen.nl/public/services/' + filename,
        { signal: AbortSignal.timeout(90000) })
      if (!response.ok) throw new Error('HTTP ' + response.status)
      await cacheArchive(response.body, file)
    } catch {
      console.error(filename + ' unavailable. See docs/demo-guide.md for manual import.')
      process.exitCode = 1
      continue
    }
  }
  compose('run', '--rm', '--no-deps', '-e', 'JAVA_TOOL_OPTIONS=-Xmx384m',
    '-v', file + ':/data/' + filename + ':ro', 'backend', '--server.address=127.0.0.1',
    '--server.port=0', '--archive.file=/data/' + filename,
    '--spring.datasource.hikari.data-source-properties.reWriteBatchedInserts=true')
}
console.log('Open http://localhost:5174 and register a demo account.')
