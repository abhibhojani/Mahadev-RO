import api from './services/api.js'

export async function saveDocument(path, filename, share = false) {
  const response = await api.get(path, { responseType: 'blob' })
  if (share && typeof navigator.canShare === 'function' && typeof navigator.share === 'function') {
    const file = new File([response.data], filename, { type: response.data.type })
    if (navigator.canShare({ files: [file] })) {
      try {
        await navigator.share({ files: [file] })
        return
      } catch (error) {
        if (error.name === 'AbortError') return
      }
    }
  }
  const url = URL.createObjectURL(response.data)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.append(anchor)
  anchor.click()
  anchor.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
