import React, { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  CheckCircle2,
  AlertCircle,
  Loader2,
  Save,
  Zap,
  ArrowLeft,
  Shield,
} from 'lucide-react'
import { api, extractErrorMessage } from '../api'
import type {
  ConnectionRequest,
  DatabaseType,
  DatabaseTypeInfo,
  OracleConnectionMode,
  TestConnectionResponse,
} from '../types'

const DEFAULT_PORTS: Record<DatabaseType, number> = {
  POSTGRESQL: 5432,
  MYSQL: 3306,
  ORACLE: 1521,
  SQL_SERVER: 1433,
  MARIADB: 3306,
  COCKROACHDB: 26257,
  CLICKHOUSE: 8123,
  DB2: 50000,
  REDSHIFT: 5439,
  SQLITE: 0,
  DUCKDB: 0,
}

const DEFAULT_SSL_MODES: Record<DatabaseType, string[]> = {
  POSTGRESQL: ['disable', 'allow', 'prefer', 'require', 'verify-ca', 'verify-full'],
  MYSQL: ['DISABLED', 'PREFERRED', 'REQUIRED', 'VERIFY_CA', 'VERIFY_IDENTITY'],
  ORACLE: ['REQUIRED', 'OPTIONAL'],
  SQL_SERVER: ['true', 'false'],
  MARIADB: ['disable', 'trust', 'verify-ca', 'verify-full'],
  COCKROACHDB: ['require', 'verify-full', 'disable'],
  CLICKHOUSE: ['true', 'false'],
  DB2: ['true', 'false'],
  REDSHIFT: ['require', 'verify-full', 'verify-ca', 'disable'],
  SQLITE: [],
  DUCKDB: [],
}

const ENGINE_LABELS: Record<DatabaseType, string> = {
  POSTGRESQL: 'PostgreSQL',
  MYSQL: 'MySQL',
  ORACLE: 'Oracle',
  SQL_SERVER: 'SQL Server',
  MARIADB: 'MariaDB',
  COCKROACHDB: 'CockroachDB',
  CLICKHOUSE: 'ClickHouse',
  DB2: 'IBM Db2',
  REDSHIFT: 'Redshift',
  SQLITE: 'SQLite',
  DUCKDB: 'DuckDB',
}

const EMBEDDED_TYPES: DatabaseType[] = ['SQLITE', 'DUCKDB']

export const ConnectionFormPage: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const isEdit = Boolean(id)
  const navigate = useNavigate()

  const [dbTypes, setDbTypes] = useState<DatabaseTypeInfo[]>([])
  const [loading, setLoading] = useState(isEdit)
  const [testing, setTesting] = useState(false)
  const [saving, setSaving] = useState(false)
  const [testResult, setTestResult] = useState<TestConnectionResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  const [form, setForm] = useState<ConnectionRequest>({
    name: '',
    description: '',
    dbType: 'POSTGRESQL',
    host: '',
    port: 5432,
    databaseName: '',
    oracleConnectionMode: 'SERVICE_NAME',
    username: '',
    password: '',
    sslEnabled: false,
    sslMode: 'require',
    sslTrustServerCert: false,
    connectionTimeoutMs: 10000,
    queryTimeoutSeconds: 30,
    maxPoolSize: 5,
    readOnly: true,
  })

  useEffect(() => {
    api.getDatabaseTypes().then(setDbTypes).catch(() => {})
    if (isEdit && id) {
      api
        .getConnection(id)
        .then((c) => {
          setForm({
            name: c.name,
            description: c.description || '',
            dbType: c.dbType,
            host: c.host,
            port: c.port,
            databaseName: c.databaseName,
            oracleConnectionMode: c.oracleConnectionMode || 'SERVICE_NAME',
            username: c.username,
            password: '', // Never prefill saved passwords
            sslEnabled: c.sslEnabled,
            sslMode: c.sslMode || 'require',
            sslTrustServerCert: c.sslTrustServerCert,
            connectionTimeoutMs: c.connectionTimeoutMs,
            queryTimeoutSeconds: c.queryTimeoutSeconds,
            maxPoolSize: c.maxPoolSize,
            readOnly: c.readOnly,
          })
        })
        .catch((err) => setError(extractErrorMessage(err)))
        .finally(() => setLoading(false))
    }
  }, [id, isEdit])

  const selectDbType = (dbType: DatabaseType) => {
    const info = dbTypes.find((d) => d.type === dbType)
    setTestResult(null)
    setForm((prev) => ({
      ...prev,
      dbType,
      port: info?.defaultPort ?? DEFAULT_PORTS[dbType],
      oracleConnectionMode: dbType === 'ORACLE' ? 'SERVICE_NAME' : null,
      sslMode: (info?.supportedSslModes ?? DEFAULT_SSL_MODES[dbType])[0] || '',
    }))
  }

  const isEmbedded = EMBEDDED_TYPES.includes(form.dbType)

  const handleTest = async () => {
    setError(null)
    setTestResult(null)
    if (!isEmbedded && !form.password) {
      setError('Enter the database password to test this connection.')
      return
    }
    setTesting(true)
    try {
      const res = await api.testConnection(form)
      setTestResult(res)
    } catch (err) {
      setError(extractErrorMessage(err))
    } finally {
      setTesting(false)
    }
  }

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    setSaving(true)
    try {
      if (isEdit && id) {
        await api.updateConnection(id, form)
      } else {
        await api.createConnection(form)
      }
      navigate('/connections')
    } catch (err) {
      setError(extractErrorMessage(err))
    } finally {
      setSaving(false)
    }
  }

  const activeSslModes =
    dbTypes.find((d) => d.type === form.dbType)?.supportedSslModes ?? DEFAULT_SSL_MODES[form.dbType]

  const dbLabel =
    isEmbedded
      ? 'Database File Path (or :memory:)'
      : form.dbType === 'ORACLE'
        ? form.oracleConnectionMode === 'SID'
          ? 'Oracle SID'
          : 'Oracle Service Name'
        : 'Database Name'

  if (loading) {
    return (
      <div className="flex items-center justify-center py-24 text-slate-500">
        <Loader2 className="h-6 w-6 animate-spin mr-2" />
        Loading connection...
      </div>
    )
  }

  return (
    <div className="max-w-4xl mx-auto space-y-6">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={() => navigate('/connections')}
          className="rounded-lg border border-slate-300 dark:border-slate-700 p-2 hover:bg-slate-100 dark:hover:bg-slate-800"
        >
          <ArrowLeft className="h-4 w-4" />
        </button>
        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            {isEdit ? 'Edit Database Connection' : 'New Database Connection'}
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Credentials are encrypted with AES-256-GCM before storage in the gateway metadata database.
          </p>
        </div>
      </div>

      {error && (
        <div className="flex items-start gap-2.5 rounded-lg border border-rose-200 dark:border-rose-900 bg-rose-50 dark:bg-rose-950/40 px-4 py-3 text-sm text-rose-700 dark:text-rose-300">
          <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {testResult && (
        <div className="flex items-start gap-2.5 rounded-lg border border-emerald-200 dark:border-emerald-900 bg-emerald-50 dark:bg-emerald-950/40 px-4 py-3 text-sm text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
          <div>
            <p className="font-semibold">{testResult.message} ({testResult.latencyMs} ms)</p>
            <p className="text-xs mt-0.5">
              {testResult.databaseProduct} &mdash; {testResult.databaseVersion}
            </p>
          </div>
        </div>
      )}

      <form onSubmit={handleSave} className="space-y-6">
        {/* Database Type Selector */}
        <section className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 space-y-4">
          <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
            1. Select Database Engine
          </h2>
          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 gap-2.5">
            {(Object.keys(ENGINE_LABELS) as DatabaseType[]).map((type) => {
              const selected = form.dbType === type
              const emb = EMBEDDED_TYPES.includes(type)
              return (
                <button
                  key={type}
                  type="button"
                  onClick={() => selectDbType(type)}
                  className={`rounded-xl border px-3 py-2.5 text-center transition-all ${
                    selected
                      ? 'border-brand-500 bg-brand-50 dark:bg-brand-950/50 text-brand-700 dark:text-brand-300 ring-2 ring-brand-500/20'
                      : 'border-slate-200 dark:border-slate-700 hover:bg-slate-50 dark:hover:bg-slate-800'
                  }`}
                >
                  <p className="text-xs font-semibold">{ENGINE_LABELS[type]}</p>
                  <p className="text-[11px] text-slate-500 mt-0.5">{emb ? 'file / mem' : `:${DEFAULT_PORTS[type]}`}</p>
                </button>
              )
            })}
          </div>
        </section>

        {/* Connection Details */}
        <section className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 space-y-4">
          <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
            2. Connection Details
          </h2>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="md:col-span-2">
              <label className="block text-sm font-medium mb-1.5">Connection Name *</label>
              <input
                required
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="Production Analytics DB"
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              />
            </div>

            {!isEmbedded && (
              <>
                <div>
                  <label className="block text-sm font-medium mb-1.5">Hostname / IP Address *</label>
                  <input
                    required
                    value={form.host}
                    onChange={(e) => setForm({ ...form, host: e.target.value })}
                    placeholder="db.example.com"
                    className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm font-mono focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium mb-1.5">Port *</label>
                  <input
                    type="number"
                    required
                    min={1}
                    max={65535}
                    value={form.port}
                    onChange={(e) => setForm({ ...form, port: Number(e.target.value) })}
                    className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm font-mono focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
                  />
                </div>
              </>
            )}

            {form.dbType === 'ORACLE' && (
              <div>
                <label className="block text-sm font-medium mb-1.5">Oracle Connection Mode *</label>
                <select
                  value={form.oracleConnectionMode || 'SERVICE_NAME'}
                  onChange={(e) =>
                    setForm({ ...form, oracleConnectionMode: e.target.value as OracleConnectionMode })
                  }
                  className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
                >
                  <option value="SERVICE_NAME">Service Name (//host:port/service)</option>
                  <option value="SID">SID (host:port:sid)</option>
                </select>
              </div>
            )}

            <div className={form.dbType === 'ORACLE' ? '' : 'md:col-span-2'}>
              <label className="block text-sm font-medium mb-1.5">{dbLabel} *</label>
              <input
                required
                value={form.databaseName}
                onChange={(e) => setForm({ ...form, databaseName: e.target.value })}
                placeholder={
                  isEmbedded
                    ? ':memory: or ./data/sample.db'
                    : form.dbType === 'ORACLE'
                      ? 'XEPDB1 or ORCL'
                      : form.dbType === 'CLICKHOUSE'
                        ? 'default'
                        : 'postgres'
                }
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm font-mono focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              />
            </div>

            {!isEmbedded && (
              <>
                <div>
                  <label className="block text-sm font-medium mb-1.5">Username *</label>
                  <input
                    required
                    value={form.username}
                    onChange={(e) => setForm({ ...form, username: e.target.value })}
                    placeholder="db_readonly_user"
                    className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium mb-1.5">
                    Password {isEdit ? '(leave blank to keep existing)' : '*'}
                  </label>
                  <input
                    type="password"
                    required={!isEdit}
                    value={form.password}
                    onChange={(e) => setForm({ ...form, password: e.target.value })}
                    placeholder={isEdit ? '•••••••• (unchanged)' : 'Enter database password'}
                    className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
                  />
                </div>
              </>
            )}

            <div className="md:col-span-2">
              <label className="block text-sm font-medium mb-1.5">Description</label>
              <input
                value={form.description || ''}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="Optional notes about this database environment"
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3.5 py-2 text-sm focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              />
            </div>
          </div>
        </section>

        {/* Security & Pool Settings */}
        <section className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 space-y-4">
          <div className="flex items-center gap-2">
            <Shield className="h-4 w-4 text-emerald-500" />
            <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400">
              3. SSL, Timeouts &amp; Safety
            </h2>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div>
              <label className="block text-sm font-medium mb-1.5">Connection Timeout (ms)</label>
              <input
                type="number"
                min={1000}
                max={60000}
                value={form.connectionTimeoutMs}
                onChange={(e) => setForm({ ...form, connectionTimeoutMs: Number(e.target.value) })}
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3 py-2 text-sm font-mono"
              />
            </div>
            <div>
              <label className="block text-sm font-medium mb-1.5">Query Timeout (sec)</label>
              <input
                type="number"
                min={1}
                max={120}
                value={form.queryTimeoutSeconds}
                onChange={(e) => setForm({ ...form, queryTimeoutSeconds: Number(e.target.value) })}
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3 py-2 text-sm font-mono"
              />
            </div>
            <div>
              <label className="block text-sm font-medium mb-1.5">Max Pool Size</label>
              <input
                type="number"
                min={1}
                max={20}
                value={form.maxPoolSize}
                onChange={(e) => setForm({ ...form, maxPoolSize: Number(e.target.value) })}
                className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-3 py-2 text-sm font-mono"
              />
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-6 pt-2">
            {!isEmbedded && (
              <label className="inline-flex items-center gap-2 text-sm cursor-pointer">
                <input
                  type="checkbox"
                  checked={form.sslEnabled}
                  onChange={(e) => setForm({ ...form, sslEnabled: e.target.checked })}
                  className="rounded border-slate-300 text-brand-600 focus:ring-brand-500"
                />
                Enable SSL/TLS
              </label>
            )}

            {!isEmbedded && form.sslEnabled && activeSslModes.length > 0 && (
              <div className="flex items-center gap-2">
                <label className="text-xs font-medium text-slate-500">SSL Mode:</label>
                <select
                  value={form.sslMode || activeSslModes[0]}
                  onChange={(e) => setForm({ ...form, sslMode: e.target.value })}
                  className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2.5 py-1.5 text-xs"
                >
                  {activeSslModes.map((m) => (
                    <option key={m} value={m}>{m}</option>
                  ))}
                </select>
              </div>
            )}

            {form.dbType === 'SQL_SERVER' && form.sslEnabled && (
              <label className="inline-flex items-center gap-2 text-sm cursor-pointer">
                <input
                  type="checkbox"
                  checked={form.sslTrustServerCert}
                  onChange={(e) => setForm({ ...form, sslTrustServerCert: e.target.checked })}
                  className="rounded border-slate-300 text-brand-600 focus:ring-brand-500"
                />
                Trust Server Certificate
              </label>
            )}

            <label className="inline-flex items-center gap-2 text-sm cursor-pointer">
              <input
                type="checkbox"
                checked={form.readOnly}
                onChange={(e) => setForm({ ...form, readOnly: e.target.checked })}
                className="rounded border-slate-300 text-brand-600 focus:ring-brand-500"
              />
              Read-only mode (recommended)
            </label>
          </div>
        </section>

        {/* Actions */}
        <div className="flex flex-wrap items-center justify-end gap-3">
          <button
            type="button"
            onClick={() => navigate('/connections')}
            className="rounded-lg border border-slate-300 dark:border-slate-700 px-4 py-2.5 text-sm font-medium hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={testing || saving}
            onClick={handleTest}
            className="inline-flex items-center gap-2 rounded-lg border border-brand-500 text-brand-600 dark:text-brand-400 hover:bg-brand-50 dark:hover:bg-brand-950/40 disabled:opacity-60 px-4 py-2.5 text-sm font-medium"
          >
            {testing ? <Loader2 className="h-4 w-4 animate-spin" /> : <Zap className="h-4 w-4" />}
            Test Connection
          </button>
          <button
            type="submit"
            disabled={saving || testing}
            className="inline-flex items-center gap-2 rounded-lg bg-brand-600 hover:bg-brand-700 disabled:opacity-60 text-white px-5 py-2.5 text-sm font-medium shadow-sm"
          >
            {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <Save className="h-4 w-4" />}
            Save Connection
          </button>
        </div>
      </form>
    </div>
  )
}
