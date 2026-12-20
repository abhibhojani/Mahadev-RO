import { useEffect, useState } from 'react'
import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { BarChart3, Bell, ClipboardList, Droplets, FileText, Home, Menu, MessageSquare, Package, Plus, ReceiptText,
  Settings as SettingsIcon, Users, Wallet, Wrench } from 'lucide-react'
import { Customers, CustomerDetail, NewCustomer } from './Customers.jsx'
import { Inventory, MachineDetail, MachineForm, MachineLabel } from './Inventory.jsx'
import { NewRental, RentalDetail, Rentals } from './Rentals.jsx'
import { BillDetail, Bills, GenerateBills, NewPayment, Payments, ReceiptDetail } from './Finance.jsx'
import { BusinessProfile } from './BusinessProfile.jsx'
import { useRecords } from './Records.jsx'
import { NewOperation, OperationDetail, OperationList } from './Operations.jsx'
import { DashboardPanels, Notifications, Reports } from './Analytics.jsx'
import { AppRuntime } from './AppRuntime.jsx'
import { MessageSettings, ReminderSettings } from './Communication.jsx'
import { authApi, dashboardApi } from './services/api.js'
import './workspace.css'

const nav = [['/', Home, 'home'], ['/customers', Users, 'customers'], ['/machines', Droplets, 'machines'],
  ['/rentals', ClipboardList, 'rentals'], ['/bills', FileText, 'bills'], ['/payments', Wallet, 'payments'],
  ['/services', Wrench, 'services'], ['/complaints', MessageSquare, 'complaints'], ['/parts', Package, 'parts'],
  ['/expenses', ReceiptText, 'expenses'], ['/reports', BarChart3, 'reports'], ['/notifications', Bell, 'notifications'],
  ['/settings', SettingsIcon, 'settings']]
const mobileNav = [nav[0], nav[1], nav[5], nav[6], ['/more', Menu, 'more']]

function LanguagePicker() {
  const { t, i18n } = useTranslation()
  return (
    <label className="language-picker">
      {t('language')}
      <select value={i18n.resolvedLanguage} onChange={(event) => i18n.changeLanguage(event.target.value)}>
        <option value="en">English</option>
        <option value="gu">ગુજરાતી</option>
      </select>
    </label>
  )
}

function Login({ onLogin, passwordChanged }) {
  const { t } = useTranslation()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event) {
    event.preventDefault()
    const credentials = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError('')
    try {
      await authApi.login(credentials)
      const { data } = await authApi.me()
      onLogin(data)
    } catch (failure) {
      setError(failure.response?.status === 401 ? 'loginError' : 'loadError')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="login-wrap">
      <form className="login-card" onSubmit={submit}>
        <div className="brand-mark"><Droplets aria-hidden="true" /></div>
        <h1>Mahadev RO</h1>
        <p>{t('ownerLogin')}</p>
        <LanguagePicker />
        {passwordChanged && <p role="status">{t('passwordChanged')}</p>}
        <label>{t('username')}<input name="username" autoComplete="username" maxLength={80} required /></label>
        <label>{t('password')}<input name="password" type="password" autoComplete="current-password" maxLength={72} required /></label>
        {error && <p className="error" role="alert">{t(error)}</p>}
        <button className="primary full" disabled={busy}>{t(busy ? 'loading' : 'login')}</button>
      </form>
    </main>
  )
}

function Dashboard() {
  const { t } = useTranslation()
  const [data, setData] = useState(null)
  const [error, setError] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let active = true
    setError(false)
    dashboardApi.summary()
      .then((response) => { if (active) setData(response.data) })
      .catch(() => { if (active) setError(true) })
    return () => { active = false }
  }, [attempt])

  return (
    <>
      <div className="workspace-heading">
        <h1>{t('dashboard')}</h1>
        <Link className="primary action-button" to="/customers/new"><Plus size={19} />{t('addCustomer')}</Link>
      </div>
      {error && <div className="notice" role="alert">
        {t('loadError')} <button className="secondary" onClick={() => setAttempt(attempt + 1)}>{t('retry')}</button>
      </div>}
      {!data && !error && <p role="status">{t('loading')}</p>}
      {data && <section className="stat-grid">
        {['totalCustomers', 'activeCustomers', 'totalMachines', 'availableMachines', 'rentedMachines', 'maintenanceMachines'].filter((key) => data[key] != null).map((key) => (
          <Link to={key.endsWith('Machines') ? '/machines' : '/customers'} className="stat-card" key={key}>
            <div className="stat-icon">{key.endsWith('Machines') ? <Droplets size={20} /> : <Users size={20} />}</div>
            <span>{t(key)}</span><strong>{data[key]}</strong>
          </Link>
        ))}
      </section>}
      <div className="record-section button-row">
        {[
          ['/rentals/new', 'assignMachine'], ['/payments/new', 'recordPayment'], ['/bills/generate', 'generateBill'],
          ['/services/new', 'scheduleService'], ['/expenses/new', 'addExpense']
        ].map(([path, action]) => <Link key={path} className="secondary action-button" to={path}>{t(action)}</Link>)}
      </div>
      <DashboardPanels summary={data} />
    </>
  )
}

function Settings({ username, onLogout, onPasswordChanged }) {
  const { t } = useTranslation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function change(event) {
    event.preventDefault()
    const { currentPassword, newPassword, confirmPassword } = Object.fromEntries(new FormData(event.currentTarget))
    if (newPassword !== confirmPassword) {
      setError('passwordsMismatch')
      return
    }
    setBusy(true)
    setError('')
    try {
      await authApi.changePassword({ currentPassword, newPassword })
      onPasswordChanged()
    } catch {
      setError('passwordError')
    } finally {
      setBusy(false)
    }
  }

  async function logout() {
    setBusy(true)
    setError('')
    try {
      await authApi.logout()
      onLogout()
    } catch {
      setError('logoutError')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <div className="workspace-heading"><h1>{t('settings')}</h1></div>
      <p>{username}</p>
      <LanguagePicker />
      <BusinessProfile />
      <MessageSettings />
      <ReminderSettings />
      <details className="panel"><summary>{t('installHelp')}</summary><p>{t('installInstructions')}</p></details>
      <form className="panel workspace-form" onSubmit={change}>
        <h2>{t('changePassword')}</h2>
        <label>{t('currentPassword')}<input name="currentPassword" type="password" autoComplete="current-password" required maxLength={72} /></label>
        <label>{t('newPassword')}<input name="newPassword" type="password" autoComplete="new-password" minLength={12} maxLength={72} required /></label>
        <label>{t('confirmPassword')}<input name="confirmPassword" type="password" autoComplete="new-password" minLength={12} maxLength={72} required /></label>
        <p className="muted">{t('passwordHelp')}</p>
        <button className="primary" disabled={busy}>{t('changePassword')}</button>
      </form>
      <button className="secondary" disabled={busy} onClick={logout}>{t('logout')}</button>
      {error && <p className="error" role="alert">{t(error)}</p>}
    </>
  )
}

function Shell({ owner, onLogout, onPasswordChanged }) {
  const { t } = useTranslation()
  const [revision, revise] = useState(0)
  const profile = useRecords('/settings', revision)
  const savedBusinessName = profile.data?.businessName
  const businessName = !savedBusinessName || savedBusinessName === 'AquaRent' ? 'Mahadev RO' : savedBusinessName
  useEffect(() => {
    const refresh = () => revise((value) => value + 1)
    window.addEventListener('aquarent-settings-saved', refresh)
    return () => window.removeEventListener('aquarent-settings-saved', refresh)
  }, [])
  return (
    <div className="app-shell">
      <aside className="sidebar">
        <Link to="/" className="logo"><Droplets /> {businessName}</Link>
        {nav.map(([url, Icon, key]) => (
          <NavLink key={url} to={url} end={url === '/'} className="side-link">
            <Icon size={20} />{t(key === 'more' ? 'settings' : key)}
          </NavLink>
        ))}
      </aside>
      <main className="main">
        <header className="topbar">
          <Link to="/" className="mobile-logo"><Droplets /> {businessName}</Link>
          <LanguagePicker />
        </header>
        <div className="content">
          <Routes>
            <Route index element={<Dashboard />} />
            <Route path="customers" element={<Customers />} />
            <Route path="customers/new" element={<NewCustomer />} />
            <Route path="customers/:id" element={<CustomerDetail />} />
            <Route path="customers/:id/edit" element={<NewCustomer />} />
            <Route path="machines" element={<Inventory />} />
            <Route path="machines/new" element={<MachineForm />} />
            <Route path="machines/:id" element={<MachineDetail />} />
            <Route path="machines/:id/edit" element={<MachineForm />} />
            <Route path="machines/:id/qr" element={<MachineLabel />} />
            <Route path="rentals" element={<Rentals />} />
            <Route path="rentals/new" element={<NewRental />} />
            <Route path="rentals/:id" element={<RentalDetail />} />
            <Route path="bills" element={<Bills />} />
            <Route path="bills/generate" element={<GenerateBills />} />
            <Route path="bills/:id" element={<BillDetail />} />
            <Route path="payments" element={<Payments />} />
            <Route path="payments/new" element={<NewPayment />} />
            <Route path="payments/:id" element={<ReceiptDetail />} />
            {['services', 'complaints', 'parts', 'expenses'].map((kind) => <Route key={kind} path={kind}>
              <Route index element={<OperationList key={kind} kind={kind} />} />
              <Route path="new" element={<NewOperation key={kind} kind={kind} />} />
              <Route path=":id" element={<OperationDetail key={kind} kind={kind} />} />
              {['parts', 'expenses'].includes(kind) && <Route path=":id/edit" element={<NewOperation key={kind} kind={kind} />} />}
            </Route>)}
            <Route path="reports" element={<Reports />} />
            <Route path="notifications" element={<Notifications />} />
            <Route path="more" element={<><h1>{t('more')}</h1><div className="record-section button-row">
              {nav.slice(2).map(([url, Icon, key]) => <Link key={url} className="secondary action-button" to={url}><Icon size={20} />{t(key)}</Link>)}
            </div></>} />
            <Route path="settings" element={<Settings username={owner.username} onLogout={onLogout} onPasswordChanged={onPasswordChanged} />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </div>
        <nav className="bottom-nav">
          {mobileNav.map(([url, Icon, key]) => <NavLink to={url} end={url === '/'} key={url}><Icon size={20} />{t(key)}</NavLink>)}
        </nav>
      </main>
    </div>
  )
}

export default function App() {
  const { t } = useTranslation()
  const location = useLocation()
  const [owner, setOwner] = useState(undefined)
  const [passwordChanged, setPasswordChanged] = useState(false)

  useEffect(() => {
    let active = true
    const expire = () => setOwner(null)
    window.addEventListener('aquarent-session-ended', expire)
    authApi.me()
      .then(({ data }) => { if (active) setOwner(data) })
      .catch(() => { if (active) setOwner(null) })
    return () => {
      active = false
      window.removeEventListener('aquarent-session-ended', expire)
    }
  }, [])

  if (owner === undefined) return <p className="loading" role="status">{t('loading')}</p>
  const destination = location.state?.returnTo
  const returnTo = typeof destination === 'string' && destination.startsWith('/') && !destination.startsWith('//') ? destination : '/'
  return (
    <div className={owner ? 'app-runtime-owner' : undefined}>
      <AppRuntime owner={owner?.username}>
        <Routes>
      <Route path="/login" element={owner ? <Navigate to={returnTo} replace /> : <Login passwordChanged={passwordChanged}
        onLogin={(account) => { setPasswordChanged(false); setOwner(account) }} />} />
      <Route path="/*" element={owner ? <Shell owner={owner} onLogout={() => setOwner(null)}
        onPasswordChanged={() => { setPasswordChanged(true); setOwner(null) }} /> : <Navigate to="/login" replace
          state={{ returnTo: location.pathname + location.search }} />} />
        </Routes>
      </AppRuntime>
    </div>
  )
}
