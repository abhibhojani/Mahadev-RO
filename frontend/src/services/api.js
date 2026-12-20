import axios from 'axios'

const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL || '/api/v1', withCredentials: true })

api.interceptors.response.use(undefined, (error) => {
  if (error.response?.status === 401 && !['/auth/me', '/auth/login'].includes(error.config?.url)) {
    window.dispatchEvent(new Event('aquarent-session-ended'))
  }
  return Promise.reject(error)
})

async function write(method, url, body, key) {
  const { data } = await api.get('/auth/csrf')
  const headers = { [data.headerName]: data.token }
  if (key) headers['Idempotency-Key'] = key
  return api.request({ method, url, data: body, headers })
}

export const post = (url, body, key) => write('post', url, body, key)
export const put = (url, body) => write('put', url, body)

export const authApi = {
  me: () => api.get('/auth/me'),
  login: (credentials) => post('/auth/login', new URLSearchParams(credentials)),
  logout: () => post('/auth/logout'),
  changePassword: (credentials) => post('/auth/password', credentials)
}
export const customerApi = {
  list: (search, page, signal, filters) => api.get('/customers', { params: { search, page, ...filters }, signal }),
  detail: (id) => api.get(`/customers/${id}`),
  create: (customer) => post('/customers', customer),
  update: (id, customer) => put(`/customers/${id}`, customer),
  status: (id, status) => post(`/customers/${id}/status`, { status })
}
export const dashboardApi = { summary: () => api.get('/dashboard/summary') }
export default api
