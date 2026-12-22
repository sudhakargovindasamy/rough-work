import React from 'react'
import type { ConnectionStatus } from '../types'

const STYLES: Record<ConnectionStatus, string> = {
  CONNECTED: 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800',
  DISCONNECTED: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 border-slate-200 dark:border-slate-700',
  FAILED: 'bg-rose-100 text-rose-800 dark:bg-rose-950/60 dark:text-rose-300 border-rose-200 dark:border-rose-800',
  TESTING: 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300 border-amber-200 dark:border-amber-800',
}

const DOT: Record<ConnectionStatus, string> = {
  CONNECTED: 'bg-emerald-500',
  DISCONNECTED: 'bg-slate-400',
  FAILED: 'bg-rose-500',
  TESTING: 'bg-amber-500 animate-pulse',
}

export const StatusBadge: React.FC<{ status: ConnectionStatus }> = ({ status }) => (
  <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-medium ${STYLES[status]}`}>
    <span className={`h-1.5 w-1.5 rounded-full ${DOT[status]}`} />
    {status}
  </span>
)
