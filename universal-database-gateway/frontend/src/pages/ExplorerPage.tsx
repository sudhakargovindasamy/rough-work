import React, { useEffect, useState } from 'react'
import { useSearchParams, Link } from 'react-router-dom'
import {
  Table2,
  Eye,
  Columns3,
  KeyRound,
  Link2,
  ListTree,
  Search,
  ChevronLeft,
  ChevronRight,
  Loader2,
  AlertCircle,
  ArrowUpDown,
  TerminalSquare,
} from 'lucide-react'
import { api, extractErrorMessage } from '../api'
import type { DatabaseConnection, TableDataPage, TableMetadata, TableSummary } from '../types'
import { DbBadge } from '../components/DbBadge'

export const ExplorerPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams()
  const [connections, setConnections] = useState<DatabaseConnection[]>([])
  const [selectedConnId, setSelectedConnId] = useState<string>(searchParams.get('connectionId') || '')

  const [catalogs, setCatalogs] = useState<string[]>([])
  const [selectedCatalog, setSelectedCatalog] = useState<string>('')
  const [schemas, setSchemas] = useState<string[]>([])
  const [selectedSchema, setSelectedSchema] = useState<string>('')
  const [tables, setTables] = useState<TableSummary[]>([])
  const [selectedTable, setSelectedTable] = useState<TableSummary | null>(null)
  const [tableMeta, setTableMeta] = useState<TableMetadata | null>(null)
  const [tableData, setTableData] = useState<TableDataPage | null>(null)

  const [tab, setTab] = useState<'data' | 'schema'>('data')
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(50)
  const [sortBy, setSortBy] = useState<string>('')
  const [sortDir, setSortDir] = useState<'ASC' | 'DESC'>('ASC')
  const [searchInput, setSearchInput] = useState('')
  const [searchTerm, setSearchTerm] = useState('')

  const [loading, setLoading] = useState(false)
  const [dataLoading, setDataLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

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
    setError(null)
    setCatalogs([])
    setSchemas([])
    setTables([])
    setSelectedTable(null)
    setTableMeta(null)
    setTableData(null)
    setLoading(true)

    Promise.all([api.getCatalogs(selectedConnId), api.getSchemas(selectedConnId)])
      .then(([cats, schs]) => {
        setCatalogs(cats)
        const defaultCat = cats[0] || ''
        setSelectedCatalog(defaultCat)
        setSchemas(schs)
        const defaultSch = schs.includes('public') ? 'public' : schs[0] || ''
        setSelectedSchema(defaultSch)
        return api.getTables(selectedConnId, defaultCat || undefined, defaultSch || undefined)
      })
      .then(setTables)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false))
  }, [selectedConnId])

  const reloadTables = (cat: string, sch: string) => {
    if (!selectedConnId) return
    setLoading(true)
    setSelectedTable(null)
    setTableMeta(null)
    setTableData(null)
    api
      .getTables(selectedConnId, cat || undefined, sch || undefined)
      .then(setTables)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false))
  }

  const selectTable = (t: TableSummary) => {
    setSelectedTable(t)
    setPage(0)
    setSortBy('')
    setSortDir('ASC')
    setSearchInput('')
    setSearchTerm('')
    setError(null)
    api
      .getTableColumns(selectedConnId, t.name, t.catalog || undefined, t.schema || undefined)
      .then(setTableMeta)
      .catch((err) => setError(extractErrorMessage(err)))
  }

  useEffect(() => {
    if (!selectedConnId || !selectedTable) return
    setDataLoading(true)
    api
      .getTableData(selectedConnId, selectedTable.name, {
        catalog: selectedTable.catalog || undefined,
        schema: selectedTable.schema || undefined,
        page,
        size,
        sortBy: sortBy || undefined,
        sortDir,
        search: searchTerm || undefined,
      })
      .then(setTableData)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setDataLoading(false))
  }, [selectedConnId, selectedTable, page, size, sortBy, sortDir, searchTerm])

  const toggleSort = (col: string) => {
    if (sortBy === col) {
      setSortDir((d) => (d === 'ASC' ? 'DESC' : 'ASC'))
    } else {
      setSortBy(col)
      setSortDir('ASC')
    }
    setPage(0)
  }

  const activeConn = connections.find((c) => c.id === selectedConnId)

  return (
    <div className="space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Database Explorer</h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Browse catalogs, schemas, tables, views, keys, indexes, and paginated records.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <select
            value={selectedConnId}
            onChange={(e) => setSelectedConnId(e.target.value)}
            className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm min-w-[240px]"
          >
            <option value="">Select connected database...</option>
            {connections.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name} ({c.dbType}) — {c.status}
              </option>
            ))}
          </select>
          {selectedConnId && (
            <Link
              to={`/query?connectionId=${selectedConnId}`}
              className="inline-flex items-center gap-1.5 rounded-lg bg-brand-600 hover:bg-brand-700 text-white px-3 py-2 text-sm font-medium"
            >
              <TerminalSquare className="h-4 w-4" />
              SQL
            </Link>
          )}
        </div>
      </div>

      {error && (
        <div className="flex items-start gap-2 rounded-lg border border-rose-200 dark:border-rose-900 bg-rose-50 dark:bg-rose-950/40 px-4 py-3 text-sm text-rose-700 dark:text-rose-300">
          <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {!selectedConnId ? (
        <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-12 text-center text-sm text-slate-500">
          Select an active database connection above, or go to{' '}
          <Link to="/connections" className="text-brand-600 dark:text-brand-400 underline">
            Saved Connections
          </Link>{' '}
          and click Connect.
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 min-h-[620px]">
          {/* Left Tree */}
          <div className="lg:col-span-3 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 flex flex-col overflow-hidden">
            <div className="p-3 border-b border-slate-200 dark:border-slate-800 space-y-2">
              {activeConn && (
                <div className="flex items-center justify-between">
                  <DbBadge type={activeConn.dbType} />
                  <span className="text-xs text-slate-500 font-mono truncate ml-2">{activeConn.databaseName}</span>
                </div>
              )}
              {catalogs.length > 0 && (
                <select
                  value={selectedCatalog}
                  onChange={(e) => {
                    setSelectedCatalog(e.target.value)
                    reloadTables(e.target.value, selectedSchema)
                  }}
                  className="w-full rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2.5 py-1.5 text-xs"
                >
                  {catalogs.map((c) => (
                    <option key={c} value={c}>Catalog: {c}</option>
                  ))}
                </select>
              )}
              {schemas.length > 0 && (
                <select
                  value={selectedSchema}
                  onChange={(e) => {
                    setSelectedSchema(e.target.value)
                    reloadTables(selectedCatalog, e.target.value)
                  }}
                  className="w-full rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2.5 py-1.5 text-xs"
                >
                  <option value="">All Schemas</option>
                  {schemas.map((s) => (
                    <option key={s} value={s}>Schema: {s}</option>
                  ))}
                </select>
              )}
            </div>

            <div className="flex-1 overflow-y-auto scrollbar-thin p-2 space-y-0.5 max-h-[560px]">
              {loading ? (
                <div className="p-6 text-center text-xs text-slate-500">
                  <Loader2 className="h-4 w-4 animate-spin mx-auto mb-1" /> Loading objects...
                </div>
              ) : tables.length === 0 ? (
                <div className="p-6 text-center text-xs text-slate-500">No tables or views found.</div>
              ) : (
                tables.map((t) => {
                  const key = `${t.schema || ''}.${t.name}`
                  const isSel = selectedTable?.name === t.name && selectedTable?.schema === t.schema
                  return (
                    <button
                      key={key}
                      onClick={() => selectTable(t)}
                      className={`w-full flex items-center gap-2 rounded-lg px-2.5 py-2 text-left text-xs transition-colors ${
                        isSel
                          ? 'bg-brand-50 text-brand-700 dark:bg-brand-950/60 dark:text-brand-300 font-semibold'
                          : 'text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800'
                      }`}
                    >
                      {t.type?.toUpperCase().includes('VIEW') ? (
                        <Eye className="h-3.5 w-3.5 shrink-0 text-violet-500" />
                      ) : (
                        <Table2 className="h-3.5 w-3.5 shrink-0 text-sky-500" />
                      )}
                      <span className="truncate flex-1">{t.name}</span>
                    </button>
                  )
                })
              )}
            </div>
          </div>

          {/* Right Pane */}
          <div className="lg:col-span-9 min-w-0 rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 flex flex-col overflow-hidden">
            {!selectedTable ? (
              <div className="flex-1 flex items-center justify-center p-12 text-sm text-slate-500">
                Select a table or view from the left sidebar to inspect its columns and records.
              </div>
            ) : (
              <>
                <div className="px-4 py-3 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="font-semibold text-sm font-mono">
                      {selectedTable.schema ? `${selectedTable.schema}.` : ''}
                      {selectedTable.name}
                    </h2>
                    <p className="text-xs text-slate-500">{selectedTable.type}</p>
                  </div>
                  <div className="flex items-center gap-1 rounded-lg bg-slate-100 dark:bg-slate-800 p-1">
                    <button
                      onClick={() => setTab('data')}
                      className={`px-3 py-1.5 rounded-md text-xs font-medium ${
                        tab === 'data' ? 'bg-white dark:bg-slate-900 shadow-sm' : 'text-slate-500'
                      }`}
                    >
                      Data Records
                    </button>
                    <button
                      onClick={() => setTab('schema')}
                      className={`px-3 py-1.5 rounded-md text-xs font-medium ${
                        tab === 'schema' ? 'bg-white dark:bg-slate-900 shadow-sm' : 'text-slate-500'
                      }`}
                    >
                      Structure &amp; Keys
                    </button>
                  </div>
                </div>

                {tab === 'data' ? (
                  <div className="flex-1 min-w-0 flex flex-col overflow-hidden">
                    <form
                      onSubmit={(e) => {
                        e.preventDefault()
                        setPage(0)
                        setSearchTerm(searchInput)
                      }}
                      className="px-4 py-2.5 border-b border-slate-200 dark:border-slate-800 flex flex-wrap items-center gap-2"
                    >
                      <div className="relative flex-1 min-w-[200px]">
                        <Search className="h-3.5 w-3.5 absolute left-3 top-2.5 text-slate-400" />
                        <input
                          value={searchInput}
                          onChange={(e) => setSearchInput(e.target.value)}
                          placeholder="Search text columns..."
                          className="w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 pl-8 pr-3 py-1.5 text-xs"
                        />
                      </div>
                      <button
                        type="submit"
                        className="rounded-lg bg-slate-900 dark:bg-slate-100 text-white dark:text-slate-900 px-3 py-1.5 text-xs font-medium"
                      >
                        Search
                      </button>
                      <select
                        value={size}
                        onChange={(e) => {
                          setPage(0)
                          setSize(Number(e.target.value))
                        }}
                        className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 px-2.5 py-1.5 text-xs"
                      >
                        {[25, 50, 100, 200].map((n) => (
                          <option key={n} value={n}>{n} rows/page</option>
                        ))}
                      </select>
                    </form>

                    <div className="flex-1 min-w-0 w-full max-h-[520px] overflow-x-auto overflow-y-auto scrollbar-thin">
                      {dataLoading ? (
                        <div className="p-12 text-center text-sm text-slate-500">
                          <Loader2 className="h-5 w-5 animate-spin mx-auto mb-2" /> Loading page...
                        </div>
                      ) : !tableData || tableData.rows.length === 0 ? (
                        <div className="p-12 text-center text-sm text-slate-500">No matching rows found.</div>
                      ) : (
                        <table className="min-w-max w-full text-xs">
                          <thead className="bg-slate-50 dark:bg-slate-800/70 sticky top-0 text-left">
                            <tr>
                              {tableData.columns.map((col, idx) => (
                                <th
                                  key={col}
                                  onClick={() => toggleSort(col)}
                                  className="px-3 py-2.5 border-b border-slate-200 dark:border-slate-700 cursor-pointer hover:bg-slate-100 dark:hover:bg-slate-800 whitespace-nowrap"
                                >
                                  <div className="flex items-center gap-1">
                                    <span className="font-semibold">{col}</span>
                                    <ArrowUpDown className="h-3 w-3 text-slate-400" />
                                  </div>
                                  <div className="text-[10px] font-normal text-slate-400 font-mono">
                                    {tableData.columnTypes[idx]}
                                  </div>
                                </th>
                              ))}
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                            {tableData.rows.map((row, rIdx) => (
                              <tr key={rIdx} className="hover:bg-slate-50 dark:hover:bg-slate-800/40">
                                {row.map((cell, cIdx) => (
                                  <td
                                    key={cIdx}
                                    className="px-3 py-2 whitespace-nowrap max-w-[280px] truncate"
                                    title={cell === null ? 'NULL' : String(cell)}
                                  >
                                    {cell === null ? (
                                      <span className="italic text-slate-400">NULL</span>
                                    ) : (
                                      String(cell)
                                    )}
                                  </td>
                                ))}
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      )}
                    </div>

                    {tableData && (
                      <div className="px-4 py-2.5 border-t border-slate-200 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
                        <span>
                          Page {tableData.page + 1}
                          {tableData.totalRows >= 0 ? ` • ${tableData.totalRows.toLocaleString()} total rows` : ''}
                          {` • ${tableData.executionTimeMs} ms`}
                        </span>
                        <div className="flex items-center gap-2">
                          <button
                            disabled={page === 0}
                            onClick={() => setPage((p) => Math.max(0, p - 1))}
                            className="inline-flex items-center gap-1 rounded-md border border-slate-300 dark:border-slate-700 px-2.5 py-1 disabled:opacity-40"
                          >
                            <ChevronLeft className="h-3.5 w-3.5" /> Prev
                          </button>
                          <button
                            disabled={tableData.rows.length < size}
                            onClick={() => setPage((p) => p + 1)}
                            className="inline-flex items-center gap-1 rounded-md border border-slate-300 dark:border-slate-700 px-2.5 py-1 disabled:opacity-40"
                          >
                            Next <ChevronRight className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="flex-1 overflow-auto scrollbar-thin p-4 space-y-6">
                    {/* Columns */}
                    <div>
                      <h3 className="flex items-center gap-1.5 text-xs font-semibold uppercase text-slate-500 mb-2">
                        <Columns3 className="h-3.5 w-3.5" /> Columns
                      </h3>
                      <div className="border border-slate-200 dark:border-slate-800 rounded-lg overflow-x-auto">
                        <table className="w-full text-xs">
                          <thead className="bg-slate-50 dark:bg-slate-800/60 text-left">
                            <tr>
                              <th className="px-3 py-2">Column</th>
                              <th className="px-3 py-2">Data Type</th>
                              <th className="px-3 py-2">Nullable</th>
                              <th className="px-3 py-2">PK</th>
                              <th className="px-3 py-2">Default</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                            {tableMeta?.columns.map((c) => (
                              <tr key={c.name}>
                                <td className="px-3 py-2 font-semibold">{c.name}</td>
                                <td className="px-3 py-2">
                                  {c.dataType}
                                  {c.size > 0 ? `(${c.size}${c.decimalDigits > 0 ? `,${c.decimalDigits}` : ''})` : ''}
                                </td>
                                <td className="px-3 py-2">{c.nullable ? 'YES' : 'NO'}</td>
                                <td className="px-3 py-2">
                                  {c.primaryKey && <KeyRound className="h-3.5 w-3.5 text-amber-500 inline" />}
                                </td>
                                <td className="px-3 py-2 text-slate-500">{c.defaultValue || '—'}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </div>

                    {/* Foreign Keys */}
                    {tableMeta && tableMeta.foreignKeys.length > 0 && (
                      <div>
                        <h3 className="flex items-center gap-1.5 text-xs font-semibold uppercase text-slate-500 mb-2">
                          <Link2 className="h-3.5 w-3.5" /> Foreign Keys
                        </h3>
                        <div className="border border-slate-200 dark:border-slate-800 rounded-lg overflow-x-auto">
                          <table className="w-full text-xs">
                            <thead className="bg-slate-50 dark:bg-slate-800/60 text-left">
                              <tr>
                                <th className="px-3 py-2">Name</th>
                                <th className="px-3 py-2">Column</th>
                                <th className="px-3 py-2">References</th>
                              </tr>
                            </thead>
                            <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                              {tableMeta.foreignKeys.map((fk, i) => (
                                <tr key={i}>
                                  <td className="px-3 py-2">{fk.name || '—'}</td>
                                  <td className="px-3 py-2">{fk.columnName}</td>
                                  <td className="px-3 py-2">
                                    {fk.referencedSchema ? `${fk.referencedSchema}.` : ''}
                                    {fk.referencedTable}.{fk.referencedColumn}
                                  </td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      </div>
                    )}

                    {/* Indexes */}
                    {tableMeta && tableMeta.indexes.length > 0 && (
                      <div>
                        <h3 className="flex items-center gap-1.5 text-xs font-semibold uppercase text-slate-500 mb-2">
                          <ListTree className="h-3.5 w-3.5" /> Indexes
                        </h3>
                        <div className="border border-slate-200 dark:border-slate-800 rounded-lg overflow-x-auto">
                          <table className="w-full text-xs">
                            <thead className="bg-slate-50 dark:bg-slate-800/60 text-left">
                              <tr>
                                <th className="px-3 py-2">Index</th>
                                <th className="px-3 py-2">Column</th>
                                <th className="px-3 py-2">Unique</th>
                              </tr>
                            </thead>
                            <tbody className="divide-y divide-slate-200 dark:divide-slate-800 font-mono">
                              {tableMeta.indexes.map((ix, i) => (
                                <tr key={i}>
                                  <td className="px-3 py-2">{ix.name}</td>
                                  <td className="px-3 py-2">{ix.columnName}</td>
                                  <td className="px-3 py-2">{ix.unique ? 'UNIQUE' : 'NO'}</td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      </div>
                    )}
                  </div>
                )}
              </>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
