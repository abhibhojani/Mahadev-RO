// @vitest-environment jsdom

import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import i18n from './i18n.js'
import App from './App.jsx'
import { BillDetail, NewPayment } from './Finance.jsx'
import { Inventory } from './Inventory.jsx'

const fixture = vi.hoisted(() => ({ get: vi.fn(), me: vi.fn(), login: vi.fn(), list: vi.fn(), queue: vi.fn() }))

vi.mock('./services/api.js', () => ({
  default: { get: fixture.get },
  authApi: { me: fixture.me, login: fixture.login },
  customerApi: { list: fixture.list },
  dashboardApi: { summary: () => Promise.resolve({ data: { totalCustomers: 2, activeCustomers: 2 } }) },
  post: vi.fn(),
  put: vi.fn()
}))

vi.mock('./AppRuntime.jsx', () => ({
  AppRuntime: ({ children }) => children,
  useOfflineAction: () => fixture.queue
}))
vi.mock('./TrendChart.jsx', () => ({ default: () => null }))

function open(path, children = <App />) {
  return render(<MemoryRouter initialEntries={[path]}>{children}</MemoryRouter>)
}

beforeEach(async () => {
  vi.resetAllMocks()
  await i18n.changeLanguage('en')
  fixture.get.mockImplementation(async (path) => {
    if (path === '/settings') return { data: { businessName: 'AquaRent' } }
    if (path.startsWith('/dashboard/charts?')) return { data: { trend: [], stock: [], aging: [] } }
    return { data: [] }
  })
})

afterEach(cleanup)

describe('owner workspace', () => {
  test('requires sign-in and opens the dashboard after valid credentials', async () => {
    fixture.me.mockRejectedValueOnce({ response: { status: 401 } }).mockResolvedValue({ data: { username: 'fixture-owner' } })
    fixture.login.mockResolvedValue({})
    open('/')
    fireEvent.change(await screen.findByLabelText('Username'), { target: { value: 'fixture-owner' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'fixture-password' } })
    fireEvent.click(screen.getByRole('button', { name: 'Log in' }))
    await waitFor(() => expect(fixture.login).toHaveBeenCalledWith({ username: 'fixture-owner', password: 'fixture-password' }))
    expect(await screen.findByRole('heading', { name: 'Dashboard' })).toBeTruthy()
    await waitFor(() => expect(fixture.get).toHaveBeenCalledWith('/settings', expect.anything()))
    expect(screen.queryByText('AquaRent')).toBeNull()
    const mobile = screen.getByRole('navigation', { hidden: true })
    expect(mobile.textContent).toContain('Home')
    expect(mobile.textContent).toContain('Payments')
    expect(mobile.textContent).toContain('Services')
    expect(mobile.textContent).toContain('More')
  })

  test('searches customers and switches the interface to Gujarati', async () => {
    fixture.me.mockResolvedValue({ data: { username: 'fixture-owner' } })
    fixture.list.mockResolvedValue({ data: { items: [{ id: 2, fullName: 'Fixture Customer', code: 'CUS-0002', mobile: '9000000000' }], hasNext: false } })
    open('/customers')
    expect(await screen.findByText('Fixture Customer')).toBeTruthy()
    fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'Fixture' } })
    fireEvent.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(fixture.list).toHaveBeenLastCalledWith('Fixture', 0, expect.anything(), expect.anything()))
    fireEvent.change(screen.getByLabelText('Language'), { target: { value: 'gu' } })
    expect(await screen.findByRole('heading', { name: 'ગ્રાહકો' })).toBeTruthy()
  })

  test('reports an unsuccessful login without opening the workspace', async () => {
    fixture.me.mockRejectedValue({ response: { status: 401 } })
    fixture.login.mockRejectedValue({ response: { status: 401 } })
    open('/customers')
    fireEvent.change(await screen.findByLabelText('Username'), { target: { value: 'fixture' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'wrong' } })
    fireEvent.click(screen.getByRole('button', { name: 'Log in' }))
    expect(await screen.findByRole('alert')).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Customers' })).toBeNull()
  })
})

test('payment form submits exact decimal text and an idempotency key', async () => {
  fixture.queue.mockResolvedValue({ data: { payment: { id: 6 } } })
  fixture.get.mockImplementation(async (path) => path === '/customers/2'
    ? { data: { id: 2, fullName: 'Fixture', code: 'CUS-0002' } }
    : { data: { outstanding: 500, advance: 0, bills: [] } })
  open('/payments/new?customer=2', <NewPayment />)
  const amount = await screen.findByLabelText('Amount (₹)')
  expect(amount.required).toBe(true)
  fireEvent.change(amount, { target: { value: '125.25' } })
  fireEvent.click(screen.getByRole('button', { name: 'Record payment' }))
  await waitFor(() => expect(fixture.queue).toHaveBeenCalledWith('payment', '/payments',
    expect.objectContaining({ customerId: '2', amount: '125.25', method: 'CASH', allocation: 'AUTO' }),
    expect.stringMatching(/^[0-9a-f-]{36}$/)))
})

test('invoice preview shows earlier dues separately from the new charges', async () => {
  fixture.get.mockResolvedValue({
    data: {
      bill: { id: 6, number: 'INV-FIXTURE', customerId: 2, status: 'UNPAID', paid: 0, credited: 0,
        rent: 500, additional: 0, discount: 0, tax: 0, total: 500, remaining: 500, previousOutstanding: 400,
        periodStart: '2026-11-01', periodEnd: '2026-11-30', generatedOn: '2026-11-01', dueOn: '2026-11-08' },
      snapshot: { businessName: 'Fixture Water', customerName: 'Fixture Customer', machineCode: 'RO-0001', rentalCode: 'AGR-0001' },
      overdue: false
    }
  })
  open('/bills/6', <Routes><Route path="/bills/:id" element={<BillDetail />} /></Routes>)
  expect(await screen.findByRole('heading', { name: 'Invoice INV-FIXTURE' })).toBeTruthy()
  expect(screen.getByText('Earlier dues at issue').nextElementSibling.textContent).toBe('₹400.00')
  expect(screen.getByText('Total charges').nextElementSibling.textContent).toBe('₹500.00')
})

test('inventory shows the database total even when the current page has fewer machines', async () => {
  fixture.get.mockImplementation(async (path) => path === '/dashboard/summary'
    ? { data: { totalMachines: 73 } }
    : { data: [{ id: 1, brand: 'Fixture', model: 'RO', code: 'RO-0001', status: 'AVAILABLE' }] })
  open('/machines', <Inventory />)
  expect(await screen.findByText('73')).toBeTruthy()
  expect(screen.getByRole('heading', { name: 'Total RO machines' })).toBeTruthy()
})
