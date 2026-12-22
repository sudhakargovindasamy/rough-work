import React, { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  Server,
  CheckCircle2,
  AlertTriangle,
  Database,
  PlusCircle,
  Loader2,
  ArrowRight,
  Clock,
} from 'lucide-react'
import { api, extractErrorMessage } from '../api'
import type { DashboardSummary } from '../types'
import { StatusBadge } from '../components/StatusBadge'
import { DbBadge } from '../components/DbBadge'

export const DashboardPage: React.FC = () => {
  const [data, setData] = useState<DashboardSummary | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api
      .getDashboard()
      .then(setData)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false))
  }, [])

  if (loading) {
    return (
      <div className="flex items-center justify-center py-24 text-slate-500">
        <Loader2 className="h-6 w-6 animate-spin mr-2" />
        Loading dashboard...
      </div>
    )
  }

  if (error || !data) {
    return (
      <div className="rounded-xl border border-rose-200 dark:border-rose-900 bg-rose-50 dark:bg-rose-950/30 p-6 text-rose-700 dark:text-rose-300">
        {error || 'Unable to load dashboard summary.'}
      </div>
    )
  }

  const cards = [
    { label: 'Saved Connections', value: data.totalConnections, icon: Server, color: 'text-brand-600 dark:text-brand-400' },
    { label: 'Active Connections', value: data.activeConnections, icon: CheckCircle2, color: 'text-emerald-600 dark:text-emerald-400' },
    { label: 'Failed Connections', value: data.failedConnections, icon: AlertTriangle, color: 'text-rose-600 dark:text-rose-400' },
    { label: 'Supported Engines', value: data.supportedDatabaseCount, icon: Database, color: 'text-violet-600 dark:text-violet-400' },
  ]

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Dashboard</h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Monitor database connectivity, active pools, and recent gateway activity.
          </p>
        </div>
        <Link
          to="/connections/new"
          className="inline-flex items-center justify-center gap-2 rounded-lg bg-brand-600 hover:bg-brand-700 text-white px-4 py-2.5 text-sm font-medium transition-colors shadow-sm"
        >
          <PlusCircle className="h-4 w-4" />
          New Connection
        </Link>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        {cards.map(({ label, value, icon: Icon, color }) => (
          <div
            key={label}
            className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-5 flex items-center justify-between"
          >
            <div>
              <p className="text-xs font-medium uppercase tracking-wider text-slate-500 dark:text-slate-400">
                {label}
              </p>
              <p className="mt-2 text-3xl font-bold tabular-nums">{value}</p>
            </div>
            <div className={`rounded-xl bg-slate-100 dark:bg-slate-800 p-3 ${color}`}>
              <Icon className="h-6 w-6" />
            </div>
          </div>
        ))}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
          <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
            <h2 className="font-semibold">Recently Accessed Databases</h2>
            <Link to="/connections" className="text-xs font-medium text-brand-600 dark:text-brand-400 hover:underline inline-flex items-center gap-1">
              View all <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </div>
          {data.recentConnections.length === 0 ? (
            <div className="p-10 text-center text-sm text-slate-500 dark:text-slate-400">
              No databases have been connected yet. Add and connect your first database server.
            </div>
          ) : (
            <div className="divide-y divide-slate-200 dark:divide-slate-800">
              {data.recentConnections.map((c) => (
                <div key={c.id} className="px-5 py-3.5 flex flex-wrap items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="font-medium text-sm truncate">{c.name}</span>
                      <DbBadge type={c.dbType} />
                    </div>
                    <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5 font-mono">
                      {c.host}:{c.port}/{c.databaseName}
                    </p>
                  </div>
                  <div className="flex items-center gap-3">
                    <StatusBadge status={c.status} />
                    <Link
                      to={`/explorer?connectionId=${c.id}`}
                      className="text-xs font-medium text-brand-600 dark:text-brand-400 hover:underline"
                    >
                      Explore
                    </Link>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
          <div className="px-5 py-4 border-b border-slate-200 dark:border-slate-800">
            <h2 className="font-semibold">Supported Drivers</h2>
          </div>
          <div className="p-4 space-y-2.5">
            {data.supportedDatabases.map((db) => (
              <div
                key={db.type}
                className="flex items-center justify-between rounded-lg border border-slate-200 dark:border-slate-800 px-3.5 py-2.5"
              >
                <div>
                  <p className="text-sm font-medium">{db.displayName}</p>
                  <p className="text-xs text-slate-500 dark:text-slate-400">Default port: {db.defaultPort}</p>
                </div>
                <span
                  className={`text-xs font-semibold px-2 py-0.5 rounded-full ${
                    db.driverAvailable
                      ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                      : 'bg-amber-100 text-amber-700 dark:bg-amber-950/60 dark:text-amber-300'
                  }`}
                >
                  {db.driverAvailable ? 'Ready' : 'Missing'}
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden">
        <div className="flex items-center gap-2 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <Clock className="h-4 w-4 text-slate-400" />
          <h2 className="font-semibold">Recent Activity</h2>
        </div>
        {data.recentActivity.length === 0 ? (
          <div className="p-8 text-center text-sm text-slate-500 dark:text-slate-400">No activity recorded yet.</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-slate-50 dark:bg-slate-800/50 text-left text-xs uppercase text-slate-500 dark:text-slate-400">
                <tr>
                  <th className="px-5 py-3">Time</th>
                  <th className="px-5 py-3">User</th>
                  <th className="px-5 py-3">Action</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {data.recentActivity.map((a) => (
                  <tr key={a.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/40">
                    <td className="px-5 py-3 whitespace-nowrap text-xs text-slate-500">
                      {new Date(a.createdAt).toLocaleString()}
                    </td>
                    <td className="px-5 py-3 font-medium">{a.username || 'system'}</td>
                    <td className="px-5 py-3 font-mono text-xs">{a.action}</td>
                    <td className="px-5 py-3">
                      <span
                        className={`text-xs font-semibold px-2 py-0.5 rounded-full ${
                          a.status === 'SUCCESS'
                            ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                            : a.status === 'DENIED'
                              ? 'bg-amber-100 text-amber-700 dark:bg-amber-950/60 dark:text-amber-300'
                              : 'bg-rose-100 text-rose-700 dark:bg-rose-950/60 dark:text-rose-300'
                        }`}
                      >
                        {a.status}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-xs text-slate-500 max-w-md truncate">{a.details || '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )
}
