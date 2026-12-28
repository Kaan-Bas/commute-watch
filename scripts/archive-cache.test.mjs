import { test } from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, mkdtempSync, readFileSync, unlinkSync, rmdirSync } from 'node:fs'
import { join } from 'node:path'
import { tmpdir } from 'node:os'
import { gzipSync } from 'node:zlib'
import { cacheArchive } from './archive-cache.mjs'

test('only a complete gzip response enters the monthly cache, even after a retry', async t => {
  const dir = mkdtempSync(join(tmpdir(), 'commutewatch-'))
  const file = join(dir, 'services-test.csv.gz')
  t.after(() => {
    for (const path of [file, file + '.part']) if (existsSync(path)) unlinkSync(path)
    rmdirSync(dir)
  })
  const gzip = gzipSync('Service:RDT-ID,Service:Date\n')
  await assert.rejects(cacheArchive(new Response(gzip.subarray(0, -4)).body, file))
  assert.equal(existsSync(file), false)
  await cacheArchive(new Response(gzip).body, file)
  assert.deepEqual(readFileSync(file), gzip)
  assert.equal(existsSync(file + '.part'), false)
})
