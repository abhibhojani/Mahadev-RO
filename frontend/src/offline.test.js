import 'fake-indexeddb/auto'
import { expect, test, vi } from 'vitest'
import { ownerQueue, queueOperation, syncQueue } from './offline.js'

const post = vi.hoisted(() => vi.fn())
vi.mock('./services/api.js', () => ({ post }))

test('keeps offline operations private to the owner and reuses their key on retry', async () => {
  const values = { customerId: '10', amount: '125.25', date: '2026-11-10', method: 'CASH', allocation: 'AUTO' }
  const key = '57cc603a-ff68-40e8-b28a-fd619f58e7c1'
  await queueOperation('fixture-owner-a', 'payment', '/payments', values, key)
  expect(await ownerQueue('fixture-owner-b')).toHaveLength(0)
  post.mockRejectedValueOnce({ response: { status: 401 } }).mockResolvedValueOnce({ data: { id: 9 } })
  expect(await syncQueue('fixture-owner-a')).toBe(false)
  expect(await ownerQueue('fixture-owner-a')).toHaveLength(1)
  expect(await syncQueue('fixture-owner-a')).toBe(true)
  expect(await ownerQueue('fixture-owner-a')).toHaveLength(0)
  expect(post.mock.calls).toEqual([['/payments', values, key], ['/payments', values, key]])
})

test('stops retrying a service conflict and keeps it for review', async () => {
  post.mockClear().mockRejectedValueOnce({ response: { status: 409, data: { code: 'service_closed' } } })
  const key = 'ec5b0d5b-3d8f-4ea0-8c85-f5252f7e3c79'
  await queueOperation('fixture-service-owner', 'service', '/services/12/complete', { date: '2026-11-10' }, key)
  await syncQueue('fixture-service-owner')
  await syncQueue('fixture-service-owner')
  expect(post).toHaveBeenCalledTimes(1)
  expect(await ownerQueue('fixture-service-owner')).toEqual([expect.objectContaining({ key, status: 'conflict' })])
})
