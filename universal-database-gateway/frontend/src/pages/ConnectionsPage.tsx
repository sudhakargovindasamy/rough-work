import React, { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  PlusCircle,
  Plug,
  Unplug,
  Pencil,
  Trash2,
  FolderTree,
  TerminalSquare,
  Loader2,
  AlertCircle,
  RefreshCw,
} from 'lucide-react'
import { api, extractErrorMessage } from '../api'
import type { DatabaseConnection } from '../types'
import { DbBadge } from '../components/DbBadge'
import { StatusBadge } from '../components/StatusBadge'

export const ConnectionsPage: React.FC = () => {
  const [connections, setConnections] = useState<DatabaseConnection[]>([])
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [message, setMessage] = useState<{ type: 'success' | 'error'; text: string } | null>(null)

  const load = () => {
    setLoading(true)
    api
      .listConnections()
      .then(setConnections)
      .catch((err) => setMessage({ type: 'error', text: extractErrorMessage(err) }))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const handleConnect = async (c: DatabaseConnection) => {
    setBusyId(c.id)
    setMessage(null)
    try {
      await api.connect(c.id)
      setMessage({ type: 'success', text: `Connected to "${c.name}".` })
      load()
    } catch (err) {
      setMessage({ type: 'error', text: extractErrorMessage(err) })
      load()
    } finally {
      setBusyId(null)
    }
  }

  const handleDisconnect = async (c: DatabaseConnection) => {
    setBusyId(c.id)
    setMessage(null)
    try {
      await api.disconnect(c.id)
      setMessage({ type: 'success', text: `Disconnected from "${c.name}".` })
      load()
    } catch (err) {
      setMessage({ type: 'error', text: extractErrorMessage(err) })
    } finally {
      setBusyId(null)
    }
  }

  const handleDelete = async (c: DatabaseConnection) => {
    if (!window.confirm(`Delete connection "${c.name}"? This cannot be undone.`)) return
    setBusyId(c.id)
    setMessage(null)
    try {
      await api.deleteConnection(c.id)
      setMessage({ type: 'success', text: `Deleted "${c.name}".` })
      load()
    } catch (err) {
      setMessage({ type: 'error', text: extractErrorMessage(err) })
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Saved Connections</h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Manage encrypted database server configurations. Saved passwords are never displayed.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={load}
            className="inline-flex items-center gap-2 rounded-lg border border-slate-300 dark:border-slate-700 px-3 py-2 text-sm font-medium hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <RefreshCw className="h-4 w-4" />
            Refresh
          </button>
          <Link
            to="/connections/new"
            className="inline-flex items-center gap-2 rounded-lg bg-brand-600 hover:bg-brand-700 text-white px-4 py-2 text-sm font-medium shadow-sm"
          >
            <PlusCircle className="h-4 w-4" />
            New Connection
          </Link>
        </div>
      </div>

      {message && (
        <div
          className={`flex items-start gap-2 rounded-lg border px-4 py-3 text-sm ${
            message.type === 'success'
              ? 'border-emerald-200 dark:border-emerald-900 bg-emerald-50 dark:bg-emerald-950/40 text-emerald-700 dark:text-emerald-300'
              : 'border-rose-200 dark:border-rose-900 bg-rose-50 dark:bg-rose-950/40 text-rose-700 dark:text-rose-300'
          }`}
        >
          <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
          <span>{message.text}</span>
        </div>
      )}

      <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
        {loading ? (
          <div className="py-16 flex items-center justify-center text-slate-500">
            <Loader2 className="h-5 w-5 animate-spin mr-2" />
            Loading connections...
          </div>
        ) : connections.length === 0 ? (
          <div className="py-16 px-6 text-center space-y-3">
            <p className="text-base font-medium">No saved database connections yet</p>
            <p className="text-sm text-slate-500 dark:text-slate-400">
              Connect PostgreSQL, MySQL, Oracle, SQL Server, or MariaDB to start browsing schemas and running SQL.
            </p>
            <Link
              to="/connections/new"
              className="inline-flex items-center gap-2 rounded-lg bg-brand-600 hover:bg-brand-700 text-white px-4 py-2 text-sm font-medium"
            >
              <PlusCircle className="h-4 w-4" />
              Add First Connection
            </Link>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-slate-50 dark:bg-slate-800/50 text-left text-xs uppercase text-slate-500 dark:text-slate-400">
                <tr>
                  <th className="px-5 py-3">Connection Name</th>
                  <th className="px-5 py-3">Database Type</th>
                  <th className="px-5 py-3">Host</th>
                  <th className="px-5 py-3">Port</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3">Last Connected</th>
                  <th className="px-5 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {connections.map((c) => {
                  const busy = busyId === c.id
                  const active = c.status === 'CONNECTED' && c.poolActive
                  return (
                    <tr key={c.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/40">
                      <td className="px-5 py-3.5">
                        <p className="font-semibold">{c.name}</p>
                        <p className="text-xs text-slate-500 dark:text-slate-400">
                          {c.databaseName} &bull; {c.readOnly ? 'Read-only' : 'Read/Write'}
                        </p>
                        {c.lastErrorMessage && (
                          <p className="text-xs text-rose-600 dark:text-rose-400 mt-0.5 max-w-xs truncate" title={c.lastErrorMessage}>
                            {c.lastErrorMessage}
                          </p>
                        )}
                      </td>
                      <td className="px-5 py-3.5">
                        <DbBadge type={c.dbType} />
                      </td>
                      <td className="px-5 py-3.5 font-mono text-xs">{c.host}</td>
                      <td className="px-5 py-3.5 font-mono text-xs">{c.port}</td>
                      <td className="px-5 py-3.5">
                        <StatusBadge status={c.status} />
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-500 whitespace-nowrap">
                        {c.lastConnectedAt ? new Date(c.lastConnectedAt).toLocaleString() : 'Never'}
                      </td>
                      <td className="px-5 py-3.5">
                        <div className="flex items-center justify-end gap-1.5">
                          {active ? (
                            <>
                              <Link
                                to={`/explorer?connectionId=${c.id}`}
                                className="rounded-lg p-2 text-brand-600 dark:text-brand-400 hover:bg-brand-50 dark:hover:bg-brand-950/50"
                                title="Browse schemas & tables"
                              >
                                <FolderTree className="h-4 w-4" />
                              </Link>
                              <Link
                                to={`/query?connectionId=${c.id}`}
                                className="rounded-lg p-2 text-violet-600 dark:text-violet-400 hover:bg-violet-50 dark:hover:bg-violet-950/50"
                                title="Open SQL Editor"
                              >
                                <TerminalSquare className="h-4 w-4" />
                              </Link>
                              <button
                                disabled={busy}
                                onClick={() => handleDisconnect(c)}
                                className="rounded-lg p-2 text-amber-600 dark:text-amber-400 hover:bg-amber-50 dark:hover:bg-amber-950/50"
                                title="Disconnect"
                              >
                                {busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Unplug className="h-4 w-4" />}
                              </button>
                            </>
                          ) : (
                            <button
                              disabled={busy}
                              onClick={() => handleConnect(c)}
                              className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 hover:bg-emerald-700 disabled:opacity-60 text-white px-2.5 py-1.5 text-xs font-medium"
                              title="Connect"
                            >
                              {busy ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Plug className="h-3.5 w-3.5" />}
                              Connect
                            </button>
                          )}
                          <Link
                            to={`/connections/${c.id}/edit`}
                            className="rounded-lg p-2 text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800"
                            title="Edit"
                          >
                            <Pencil className="h-4 w-4" />
                          </Link>
                          <button
                            disabled={busy}
                            onClick={() => handleDelete(c)}
                            className="rounded-lg p-2 text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/50"
                            title="Delete"
                          >
                            <Trash2 className="h-4 w-4" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )
}
