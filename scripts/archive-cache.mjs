import { createReadStream, createWriteStream, renameSync } from 'node:fs'
import { createGunzip } from 'node:zlib'
import { pipeline } from 'node:stream/promises'

export async function cacheArchive(body, file) {
  // Only publish a cache entry once the entire response has been received.
  const partial = file + '.part'
  await pipeline(body, async function* (source) {
    let size = 0
    for await (const chunk of source) {
      size += chunk.length
      if (size > 64000000) throw new Error('Download exceeds monthly size limit')
      yield chunk
    }
  }, createWriteStream(partial))
  // Verify the gzip checksum before making this file eligible for offline imports.
  await pipeline(createReadStream(partial), createGunzip(), async source => {
    let bytes = 0
    for await (const chunk of source) {
      bytes += chunk.length
      if (bytes > 2_000_000_000) throw new Error('Expanded archive exceeds monthly size limit')
    }
    if (!bytes) throw new Error('Empty archive')
  })
  renameSync(partial, file)
}
