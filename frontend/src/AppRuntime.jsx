import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { registerSW } from 'virtual:pwa-register'
import { ownerQueue, queueOperation, removeOperation, syncQueue } from './offline.js'
import { post } from './services/api.js'

const QueueContext = createContext(null)

export function useOfflineAction() {
  return useContext(QueueContext)
}

export function AppRuntime({ owner, children }) {
  const { t } = useTranslation()
  const [online, setOnline] = useState(navigator.onLine)
  const [installPrompt, setInstallPrompt] = useState(null)
  const [updateReady, setUpdateReady] = useState(false)
  const [entries, setEntries] = useState([])
  const [busy, setBusy] = useState(false)
  const [syncFailed, setSyncFailed] = useState(false)
  const updateRef = useRef(null)
  const running = useRef(false)

  const refresh = useCallback(async () => {
    if (!owner || !('indexedDB' in window)) return
    setEntries(await ownerQueue(owner))
  }, [owner])

  const synchronize = useCallback(async () => {
    if (!owner || !navigator.onLine || !('indexedDB' in window) || running.current) return
    running.current = true
    setBusy(true)
    setSyncFailed(false)
    try {
      setSyncFailed(!(await syncQueue(owner)))
      await refresh()
    } catch {
      setSyncFailed(true)
    } finally {
      running.current = false
      setBusy(false)
    }
  }, [owner, refresh])

  useEffect(() => {
    const network = () => setOnline(navigator.onLine)
    const install = (event) => { event.preventDefault(); setInstallPrompt(event) }
    const installed = () => setInstallPrompt(null)
    window.addEventListener('online', network)
    window.addEventListener('offline', network)
    window.addEventListener('beforeinstallprompt', install)
    window.addEventListener('appinstalled', installed)
    updateRef.current = registerSW({ immediate: true, onNeedRefresh: () => setUpdateReady(true) })
    return () => {
      window.removeEventListener('online', network)
      window.removeEventListener('offline', network)
      window.removeEventListener('beforeinstallprompt', install)
      window.removeEventListener('appinstalled', installed)
    }
  }, [])

  useEffect(() => {
    setEntries([])
    refresh().catch(() => {})
  }, [refresh])

  useEffect(() => {
    if (online) synchronize()
  }, [online, synchronize])

  async function submit(type, path, values, key) {
    if (navigator.onLine) {
      try {
        return await post(path, values, key)
      } catch (error) {
        if (error.response || navigator.onLine) throw error
      }
    }
    await queueOperation(owner, type, path, values, key)
    await refresh()
    return { data: { queued: true } }
  }

  async function install() {
    await installPrompt.prompt()
    setInstallPrompt(null)
  }

  return <QueueContext.Provider value={submit}>
    {(!online || installPrompt || updateReady || (owner && (entries.length > 0 || syncFailed))) &&
      <section className="runtime-banner no-print">
        {!online && <p role="status">{t(owner ? 'offlineNotice' : 'offlineSignIn')}</p>}
        {(installPrompt || updateReady) && <div className="button-row">
          {installPrompt && <button className="secondary" onClick={install}>{t('installApp')}</button>}
          {updateReady && <button className="secondary" onClick={() => updateRef.current?.(true)}>{t('updateApp')}</button>}
        </div>}
        {owner && (entries.length > 0 || syncFailed) && <details>
          <summary>{t('queuedOperations', { count: entries.length })}</summary>
          {syncFailed && <p role="alert">{t('syncFailed')}</p>}
          <button className="secondary" disabled={!online || busy} onClick={synchronize}>{t('retrySync')}</button>
          <ul>{entries.map((entry) => <li className="button-row" key={entry.key}>
            <span>{t(entry.type === 'payment' ? 'payments' : 'services')} · {t(entry.status === 'conflict' ? 'syncConflict' : 'queued')}</span>
            <button className="secondary" onClick={async () => {
              if (window.confirm(t('confirmDiscard'))) { await removeOperation(owner, entry.key); await refresh() }
            }}>{t('remove')}</button>
          </li>)}</ul>
        </details>}
      </section>}
    {children}
  </QueueContext.Provider>
}
