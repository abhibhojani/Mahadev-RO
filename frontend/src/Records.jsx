import { useEffect, useState, useRef } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import api from './services/api.js'

export function useRecords(path, revision = 0) {
  const [result, setResult] = useState(null)
  const [failed, setFailed] = useState(false)
  const [attempt, retry] = useState(0)
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    setFailed(false)
    api.get(path, { signal: controller.signal }).then((response) => {
      if (!controller.signal.aborted) setResult({ path, data: response.data })
    }).catch(() => {
      if (!controller.signal.aborted) setFailed(true)
    })
    return () => controller.abort()
  }, [path, revision, attempt])
  return { data: result?.path === path ? result.data : null, failed, retry: () => retry((value) => value + 1) }
}

export function useSave(onSuccess) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const pending = useRef(null)
  const inFlight = useRef(false)

  async function run(operation, signature = '') {
    if (inFlight.current) return
    if (pending.current?.signature !== signature) pending.current = { signature, key: crypto.randomUUID() }
    inFlight.current = true
    setBusy(true)
    setError('')
    try {
      const result = await operation(pending.current.key)
      pending.current = null
      onSuccess?.(result?.data)
    } catch (failure) {
      setError(failure.response?.data?.code || 'operationError')
    } finally {
      inFlight.current = false
      setBusy(false)
    }
  }
  return { busy, error, run }
}

export function formValues(event) {
  event.preventDefault()
  return Object.fromEntries(new FormData(event.currentTarget))
}

export function Heading({ title, to, action }) {
  return <div className="workspace-heading"><h1>{title}</h1>{to && <Link className="primary action-button" to={to}>{action}</Link>}</div>
}

export function LoadState({ resource, empty }) {
  const { t } = useTranslation()
  if (resource.failed) return <div className="notice" role="alert">{t('loadError')} <button className="secondary" onClick={resource.retry}>{t('retry')}</button></div>
  if (!resource.data) return <p role="status">{t('loading')}</p>
  return empty ? <p className="panel">{t('noRecords')}</p> : null
}

export function SaveButton({ saving, label = 'save' }) {
  const { t } = useTranslation()
  return <>
    {saving.error && <p role="alert" className="error">{t(saving.error, { defaultValue: t('operationError') })}</p>}
    <button className="primary" disabled={saving.busy}>{t(saving.busy ? 'loading' : label)}</button>
  </>
}

export function Field({ name, label = name, value, ...props }) {
  const { t } = useTranslation()
  return <label>{t(label)}<input name={name} defaultValue={value ?? ''} {...props} /></label>
}

export function Select({ name, label = name, options, value, ...props }) {
  const { t } = useTranslation()
  return <label>{t(label)}<select name={name} defaultValue={value ?? ''} {...props}>
    <option value="" disabled={props.required}>{t(props.required ? 'select' : 'all')}</option>
    {options.map((option) => <option key={option} value={option}>{t(option)}</option>)}
  </select></label>
}

export function RecordPicker({ kind, name, label, active = false, fixed, onSelect, optional = false }) {
  const { t } = useTranslation()
  const [search, setSearch] = useState('')
  const [selected, setSelected] = useState(null)
  const params = new URLSearchParams({ search })
  if (active) params.set('status', kind === 'customers' ? 'ACTIVE' : 'AVAILABLE')
  const resource = useRecords(fixed ? null : `/${kind}?${params}`)
  const selectedRecord = useRecords(fixed ? `/${kind}/${fixed}` : null)
  const rows = resource.data?.items ?? resource.data ?? []
  const display = (row) => row.fullName ?? row.name ?? `${row.brand} ${row.model}`
  if (fixed) return <>
    <input type="hidden" name={name} value={fixed} />
    <LoadState resource={selectedRecord} />
    {selectedRecord.data && <p>{t(label)}: {selectedRecord.data.code} · {display(selectedRecord.data)}</p>}
  </>
  return <>
    <label>{t('search')} · {t(label)}<input type="search" value={search} maxLength={120} onChange={(event) => setSearch(event.target.value)} /></label>
    <label>{t(label)}<select name={name} required={!optional} value={selected?.id ?? ''} onChange={(event) => {
      const choice = rows.find((row) => String(row.id) === event.target.value) ?? null
      setSelected(choice)
      onSelect?.(choice?.id)
    }}>
      <option value="">{t('select')}</option>
      {selected && !rows.some((row) => row.id === selected.id) && <option value={selected.id}>{selected.code} · {display(selected)}</option>}
      {rows.map((row) => <option key={row.id} value={row.id}>{row.code} · {display(row)}</option>)}
    </select></label>
    {resource.failed && <LoadState resource={resource} />}
  </>
}

export function today() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
}

export function dateText(value) {
  return value?.slice(0, 10).split('-').reverse().join('/') || '—'
}

export function inr(value) {
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' }).format(value || 0)
}
