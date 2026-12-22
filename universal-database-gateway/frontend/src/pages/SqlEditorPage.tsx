import React, { useEffect, useState } from 'react'
import { useSearchParams, Link } from 'react-router-dom'
import Editor from '@monaco-editor/react'
import {
  Play,
  Trash2,
  Download,
  History,
  Loader2,
  AlertCircle,
  CheckCircle2,
  Clock,
  ShieldAlert,
} from 'lucide-react'
import { api, extractErrorMessage } from '../api'
import { useTheme } from '../context/ThemeContext'
import type { DatabaseConnection, QueryHistoryEntry, QueryResult } from '../types'

const SAMPLE_SQL: Record<string, string> = {
  POSTGRESQL: 'SELECT version();\n',
  MYSQL: 'SELECT VERSION();\n',
  ORACLE: 'SELECT 1 AS status FROM DUAL;\n',
  SQL_SERVER: 'SELECT @@VERSION AS version;\n',
  MARIADB: 'SELECT VERSION();\n',
  COCKROACHDB: 'SELECT version();\n',
  CLICKHOUSE: 'SELECT version();\n',
  DB2: 'SELECT 1 AS status FROM SYSIBM.SYSDUMMY1;\n',
  REDSHIFT: 'SELECT version();\n',
  SQLITE: 'SELECT sqlite_version() AS version;\n',
  DUCKDB: 'SELECT version() AS version;\n',
}

export const SqlEditorPage: React.FC = () => {
  const { theme } = useTheme()
  const [searchParams, setSearchParams] = useSearchParams()
  const [connections, setConnections] = useState<DatabaseConnection[]>([])
  const [selectedConnId, setSelectedConnId] = useState(searchParams.get('connectionId') || '')
  const [sql, setSql] = useState('SELECT 1;\n')
  const [maxRows, setMaxRows] = useState(500)
  const [timeoutSec, setTimeoutSec] = useState(30)

  const [running, setRunning] = useState(false)
  const [exporting, setExporting] = useState(false)
  const [result, setResult] = useState<QueryResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [history, setHistory] = useState<QueryHistoryEntry[]>([])
  const [showHistory, setShowHistory] = useState(false)

  const activeConn = connections.find((c) => c.id === selectedConnId)

  useEffect(() => {
    api.listConnections().then((list) => {
      setConnections(list)
      if (!selectedConnId) {
        const active = list.find((c) => c.status === 'CONNECTED' && c.poolActive)
        if (active) setSelectedConnId(active.id)
      }
    })
  }, [])

  useEffect(() => {
    if (!selectedConnId) return
    setSearchParams({ connectionId: selectedConnId })
    const conn = connections.find((c) => c.id === selectedConnId)
    if (conn) {
      setSql(SAMPLE_SQL[conn.dbType] || 'SELECT 1;\n')
    }
    loadHistory(selectedConnId)
  }, [selectedConnId, connections.length])

  const loadHistory = (connId: string) => {
    api
      .getQueryHistory(connId, 0, 25)
      .then((p) => setHistory(p.content))
      .catch(() => {})
  }

  const runQuery = async (confirmWrite = false) => {
    if (!selectedConnId || !sql.trim()) return
    setRunning(true)
    setError(null)
    setResult(null)
    try {
      const res = await api.executeQuery(selectedConnId, {
        sql,
        maxRows,
        timeoutSeconds: timeoutSec,
        confirmWrite,
      })
      setResult(res)
      loadHistory(selectedConnId)
    } catch (err) {
      const msg = extractErrorMessage(err)
      if (msg.toLowerCase().includes('confirm execution')) {
        if (window.confirm(`${msg}\n\nDo you want to execute this write query?`)) {
          setRunning(false)
          return runQuery(true)
        }
      }
      setError(msg)
      loadHistory(selectedConnId)
    } finally {
      setRunning(false)
    }
  }

  const handleExportCsv = async () => {
    if (!selectedConnId || !sql.trim()) return
    setExporting(true)
    setError(null)
    try {
      const blob = await api.exportQueryCsv(selectedConnId, { sql, maxRows, timeoutSeconds: timeoutSec })
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `query-results-${Date.now()}.csv`
      a.click()
      URL.revokeObjectURL(url)
    } catch (err) {
      setError(extractErrorMessage(err))
    } finally {
      setExporting(false)
    }
  }

  const monacoLang =
    activeConn?.dbType === 'POSTGRESQL'
      ? 'pgsql'
      : activeConn?.dbType === 'MYSQL' || activeConn?.dbType === 'MARIADB'
        ? 'mysql'
        : 'sql'

  return (
    <div className="space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">SQL Query Editor</h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Execute authorized queries with timeout protection, row limits, and CSV export.
          </p>
        </div>
        <select
          value={selectedConnId}
          onChange={(e) => setSelectedConnId(e.target.value)}
          className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm min-w-[260px]"
        >
          <option value="">Select connected database...</option>
          {connections.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name} ({c.dbType}) — {c.readOnly ? 'RO' : 'RW'}
            </option>
          ))}
        </select>
      </div>

      {activeConn?.readOnly && (
        <div className="flex items-center gap-2 rounded-lg border border-sky-200 dark:border-sky-900 bg-sky-50 dark:bg-sky-950/30 px-3.5 py-2 text-xs text-sky-700 dark:text-sky-300">
          <ShieldAlert className="h-4 w-4 shrink-0" />
          <span>Read-only mode active on this connection. Write &amp; DDL statements are blocked by gateway policy.</span>
        </div>
      )}

      {/* Toolbar */}
      <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/40">
          <div className="flex flex-wrap items-center gap-2">
            <button
              disabled={running || !selectedConnId}
              onClick={() => runQuery(false)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 disabled:opacity-50 text-white px-3.5 py-1.5 text-xs font-semibold shadow-sm"
            >
              {running ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
              Run Query
            </button>
            <button
              onClick={() => setSql('')}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 dark:border-slate-700 px-3 py-1.5 text-xs font-medium hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              <Trash2 className="h-3.5 w-3.5" />
              Clear
            </button>
            <button
              disabled={exporting || !selectedConnId}
              onClick={handleExportCsv}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 dark:border-slate-700 px-3 py-1.5 text-xs font-medium hover:bg-slate-100 dark:hover:bg-slate-800 disabled:opacity-50"
            >
              {exporting ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Download className="h-3.5 w-3.5" />}
              Export CSV
            </button>
            <button
              onClick={() => setShowHistory((h) => !h)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 dark:border-slate-700 px-3 py-1.5 text-xs font-medium hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              <History className="h-3.5 w-3.5" />
              History ({history.length})
            </button>
          </div>
          <div className="flex items-center gap-3 text-xs text-slate-500">
            <label className="flex items-center gap-1.5">
              Max rows:
              <input
                type="number"
                min={1}
                max={5000}
                value={maxRows}
                onChange={(e) => setMaxRows(Number(e.target.value))}
                className="w-20 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2 py-1 font-mono"
              />
            </label>
            <label className="flex items-center gap-1.5">
              Timeout (s):
              <input
                type="number"
                min={1}
                max={120}
                value={timeoutSec}
                onChange={(e) => setTimeoutSec(Number(e.target.value))}
                className="w-16 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2 py-1 font-mono"
              />
            </label>
          </div>
        </div>

        {/* Monaco Editor */}
        <div className="h-[260px]">
          <Editor
            height="100%"
            language={monacoLang}
            theme={theme === 'dark' ? 'vs-dark' : 'vs'}
            value={sql}
            onChange={(v) => setSql(v || '')}
            options={{
              minimap: { enabled: false },
              fontSize: 13,
              fontFamily: 'JetBrains Mono, Fira Code, Consolas, monospace',
              automaticLayout: true,
              scrollBeyondLastLine: false,
              wordWrap: 'on',
              padding: { top: 12 },
            }}
          />
        </div>
      </div>

      {/* History Drawer */}
      {showHistory && (
        <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
          <div className="px-4 py-3 border-b border-slate-200 dark:border-slate-800 text-sm font-semibold">
            Recent Query History
          </div>
          {history.length === 0 ? (
            <div className="p-6 text-center text-xs text-slate-500">No queries executed yet.</div>
          ) : (
            <div className="divide-y divide-slate-200 dark:divide-slate-800 max-h-60 overflow-y-auto scrollbar-thin">
              {history.map((h) => (
                <button
                  key={h.id}
                  onClick={() => setSql(h.sqlText)}
                  className="w-full text-left px-4 py-2.5 hover:bg-slate-50 dark:hover:bg-slate-800/40 flex items-start justify-between gap-4"
                >
                  <code className="text-xs font-mono truncate flex-1">{h.sqlText}</code>
                  <span className="text-[11px] text-slate-500 whitespace-nowrap">
                    {h.status} &bull; {h.rowCount} rows &bull; {h.executionTimeMs}ms
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Error */}
      {error && (
        <div className="flex items-start gap-2.5 rounded-xl border border-rose-200 dark:border-rose-900 bg-rose-50 dark:bg-rose-950/40 p-4 text-sm text-rose-700 dark:text-rose-300">
          <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
          <span className="font-mono text-xs">{error}</span>
        </div>
      )}

      {/* Results */}
      {result && (
        <div className="min-w-0 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
          <div className="px-4 py-2.5 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2 text-xs">
            <div className="flex items-center gap-2 text-emerald-700 dark:text-emerald-400 font-medium">
              <CheckCircle2 className="h-4 w-4" />
              <span>{result.message}</span>
            </div>
            <div className="flex items-center gap-3 text-slate-500">
              <span>{result.rowCount} row(s)</span>
              <span className="inline-flex items-center gap-1">
                <Clock className="h-3.5 w-3.5" /> {result.executionTimeMs} ms
              </span>
            </div>
          </div>

          <div className="w-full overflow-x-auto overflow-y-auto max-h-[420px] scrollbar-thin">
            <table className="min-w-max w-full text-xs">
              <thead className="bg-slate-50 dark:bg-slate-800/70 sticky top-0 text-left">
                <tr>
                  {result.columns.map((col, idx) => (
                    <th key={idx} className="px-3 py-2 border-b border-slate-200 dark:border-slate-700 whitespace-nowrap">
                      <div className="font-semibold">{col}</div>
                      <div className="text-[10px] font-normal text-slate-400 font-mono">
                        {result.columnTypes[idx]}
                      </div>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                {result.rows.map((row, rIdx) => (
                  <tr key={rIdx} className="hover:bg-slate-50 dark:hover:bg-slate-800/40">
                    {row.map((cell, cIdx) => (
                      <td key={cIdx} className="px-3 py-2 whitespace-nowrap max-w-[300px] truncate">
                        {cell === null ? <span className="italic text-slate-400">NULL</span> : String(cell)}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {!selectedConnId && (
        <div className="text-center text-xs text-slate-500 pt-2">
          Need to connect a database first? Visit{' '}
          <Link to="/connections" className="text-brand-600 dark:text-brand-400 underline">
            Saved Connections
          </Link>
          .
        </div>
      )}
    </div>
  )
}
