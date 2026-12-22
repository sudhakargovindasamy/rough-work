import React from 'react'
import type { DatabaseType } from '../types'

const META: Record<DatabaseType, { label: string; cls: string }> = {
  POSTGRESQL: { label: 'PostgreSQL', cls: 'bg-sky-100 text-sky-800 dark:bg-sky-950/60 dark:text-sky-300' },
  MYSQL: { label: 'MySQL', cls: 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300' },
  ORACLE: { label: 'Oracle', cls: 'bg-red-100 text-red-800 dark:bg-red-950/60 dark:text-red-300' },
  SQL_SERVER: { label: 'SQL Server', cls: 'bg-indigo-100 text-indigo-800 dark:bg-indigo-950/60 dark:text-indigo-300' },
  MARIADB: { label: 'MariaDB', cls: 'bg-teal-100 text-teal-800 dark:bg-teal-950/60 dark:text-teal-300' },
}

export const DbBadge: React.FC<{ type: DatabaseType }> = ({ type }) => {
  const m = META[type] ?? { label: type, cls: 'bg-slate-100 text-slate-700' }
  return <span className={`inline-flex items-center rounded-md px-2 py-0.5 text-xs font-semibold ${m.cls}`}>{m.label}</span>
}
