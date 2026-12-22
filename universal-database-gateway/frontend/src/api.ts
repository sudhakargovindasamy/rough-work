import axios, { AxiosError } from 'axios'
import type {
  AuditLogEntry,
  ConnectionRequest,
  DashboardSummary,
  DatabaseConnection,
  DatabaseTypeInfo,
  LoginResponse,
  PageResponse,
  QueryHistoryEntry,
  QueryResult,
  TableDataPage,
  TableMetadata,
  TableSummary,
  TestConnectionResponse,
  UserProfile,
} from './types'

const TOKEN_STORAGE_KEY = 'udg_auth_token'

export const apiClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  headers: { 'Content-Type': 'application/json' },
})

apiClient.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_STORAGE_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

apiClient.interceptors.response.use(
  (res) => res,
  (err: AxiosError) => {
    if (err.response?.status === 401 && !err.config?.url?.includes('/auth/login')) {
      localStorage.removeItem(TOKEN_STORAGE_KEY)
      if (window.location.pathname !== '/login') {
        window.location.href = '/login'
      }
    }
    return Promise.reject(err)
  }
)

export function extractErrorMessage(err: unknown): string {
  if (axios.isAxiosError(err)) {
    const data = err.response?.data as { message?: string; fieldErrors?: Record<string, string> } | undefined
    if (data?.fieldErrors && Object.keys(data.fieldErrors).length > 0) {
      return Object.entries(data.fieldErrors)
        .map(([k, v]) => `${k}: ${v}`)
        .join(' | ')
    }
    if (data?.message) return data.message
    if (err.message) return err.message
  }
  if (err instanceof Error) return err.message
  return 'An unexpected error occurred.'
}

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_STORAGE_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_STORAGE_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_STORAGE_KEY),
}

export const api = {
  // Auth
  login: (usernameOrEmail: string, password: string) =>
    apiClient.post<LoginResponse>('/auth/login', { usernameOrEmail, password }).then((r) => r.data),
  logout: () => apiClient.post('/auth/logout').then((r) => r.data),
  me: () => apiClient.get<UserProfile>('/auth/me').then((r) => r.data),

  // Metadata & Dashboard
  getDatabaseTypes: () => apiClient.get<DatabaseTypeInfo[]>('/database-types').then((r) => r.data),
  getDashboard: () => apiClient.get<DashboardSummary>('/dashboard').then((r) => r.data),

  // Connections
  listConnections: () => apiClient.get<DatabaseConnection[]>('/connections').then((r) => r.data),
  getConnection: (id: string) => apiClient.get<DatabaseConnection>(`/connections/${id}`).then((r) => r.data),
  testConnection: (payload: ConnectionRequest) =>
    apiClient.post<TestConnectionResponse>('/connections/test', payload).then((r) => r.data),
  createConnection: (payload: ConnectionRequest) =>
    apiClient.post<DatabaseConnection>('/connections', payload).then((r) => r.data),
  updateConnection: (id: string, payload: ConnectionRequest) =>
    apiClient.put<DatabaseConnection>(`/connections/${id}`, payload).then((r) => r.data),
  deleteConnection: (id: string) => apiClient.delete(`/connections/${id}`).then((r) => r.data),
  connect: (id: string) => apiClient.post<DatabaseConnection>(`/connections/${id}/connect`).then((r) => r.data),
  disconnect: (id: string) => apiClient.post<DatabaseConnection>(`/connections/${id}/disconnect`).then((r) => r.data),

  // Explorer
  getCatalogs: (id: string) => apiClient.get<string[]>(`/connections/${id}/catalogs`).then((r) => r.data),
  getSchemas: (id: string, catalog?: string) =>
    apiClient.get<string[]>(`/connections/${id}/schemas`, { params: { catalog } }).then((r) => r.data),
  getTables: (id: string, catalog?: string, schema?: string) =>
    apiClient.get<TableSummary[]>(`/connections/${id}/tables`, { params: { catalog, schema } }).then((r) => r.data),
  getTableColumns: (id: string, table: string, catalog?: string, schema?: string) =>
    apiClient
      .get<TableMetadata>(`/connections/${id}/tables/${encodeURIComponent(table)}/columns`, {
        params: { catalog, schema },
      })
      .then((r) => r.data),
  getTableData: (
    id: string,
    table: string,
    params: { catalog?: string; schema?: string; page: number; size: number; sortBy?: string; sortDir?: string; search?: string }
  ) =>
    apiClient
      .get<TableDataPage>(`/connections/${id}/tables/${encodeURIComponent(table)}/data`, { params })
      .then((r) => r.data),

  // SQL Query
  executeQuery: (
    id: string,
    payload: { sql: string; maxRows?: number; timeoutSeconds?: number; confirmWrite?: boolean }
  ) => apiClient.post<QueryResult>(`/connections/${id}/query`, payload).then((r) => r.data),
  exportQueryCsv: (id: string, payload: { sql: string; maxRows?: number; timeoutSeconds?: number }) =>
    apiClient.post(`/connections/${id}/query/export`, payload, { responseType: 'blob' }).then((r) => r.data as Blob),
  getQueryHistory: (id: string, page = 0, size = 25) =>
    apiClient
      .get<PageResponse<QueryHistoryEntry>>(`/connections/${id}/query-history`, { params: { page, size } })
      .then((r) => r.data),

  // Audit logs
  getAuditLogs: (params: { action?: string; page?: number; size?: number }) =>
    apiClient.get<PageResponse<AuditLogEntry>>('/audit-logs', { params }).then((r) => r.data),
}
