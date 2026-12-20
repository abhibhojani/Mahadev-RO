import { post } from './services/api.js'

const STORE = 'operations'
let database

function open() {
  if (!database) {
    database = new Promise((resolve, reject) => {
      const request = indexedDB.open('aquarent-local', 1)
      request.onupgradeneeded = () => request.result.createObjectStore(STORE, { keyPath: 'key' })
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => reject(request.error)
    }).catch((error) => { database = null; throw error })
  }
  return database
}

async function access(mode, action) {
  const db = await open()
  return new Promise((resolve, reject) => {
    const transaction = db.transaction(STORE, mode)
    const request = action(transaction.objectStore(STORE))
    transaction.oncomplete = () => resolve(request.result)
    transaction.onabort = () => reject(transaction.error)
    transaction.onerror = () => reject(transaction.error)
  })
}

export async function ownerQueue(owner) {
  const records = await access('readonly', (store) => store.getAll())
  return records.filter((entry) => entry.owner === owner).sort((a, b) => a.created.localeCompare(b.created))
}

export async function queueOperation(owner, type, path, payload, key) {
  const actionIsValid = (type === 'payment' && path === '/payments')
    || (type === 'service' && /^\/services\/\d+\/complete$/.test(path))
  if (!owner || !actionIsValid) throw new Error('Unsupported offline operation')
  await access('readwrite', (store) => store.put({
    owner, type, path, payload, key, created: new Date().toISOString(), status: 'pending'
  }))
}

export async function removeOperation(owner, key) {
  const entry = await access('readonly', (store) => store.get(key))
  if (entry?.owner === owner) await access('readwrite', (store) => store.delete(key))
}

export async function syncQueue(owner) {
  const entries = await ownerQueue(owner)
  for (const entry of entries) {
    if (entry.status === 'conflict') continue
    try {
      await post(entry.path, entry.payload, entry.key)
      await removeOperation(owner, entry.key)
    } catch (error) {
      if ([400, 404, 409].includes(error.response?.status)) {
        await access('readwrite', (store) => store.put({ ...entry, status: 'conflict', error: error.response?.data?.code }))
      } else {
        return false
      }
    }
  }
  return true
}
