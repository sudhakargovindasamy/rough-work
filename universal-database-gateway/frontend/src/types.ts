export type DatabaseType =
  | 'POSTGRESQL'
  | 'MYSQL'
  | 'ORACLE'
  | 'SQL_SERVER'
  | 'MARIADB'
  | 'COCKROACHDB'
  | 'CLICKHOUSE'
  | 'DB2'
  | 'REDSHIFT'
  | 'SQLITE'
  | 'DUCKDB'
export type OracleConnectionMode = 'SERVICE_NAME' | 'SID'
export type ConnectionStatus = 'CONNECTED' | 'DISCONNECTED' | 'FAILED' | 'TESTING'

export interface UserProfile {
  id: string
  tenantId: string
  tenantName: string
  username: string
  email: string
  fullName: string | null
  roles: string[]
}

export interface LoginResponse {
  token: string
  expiresAt: string
  user: UserProfile
}

export interface DatabaseTypeInfo {
  type: DatabaseType
  displayName: string
  defaultPort: number
  monacoLanguage: string
  supportedSslModes: string[]
  driverAvailable: boolean
}

export interface DatabaseConnection {
  id: string
  name: string
  description: string | null
  dbType: DatabaseType
  host: string
  port: number
  databaseName: string
  oracleConnectionMode: OracleConnectionMode | null
  username: string
  hasPassword: boolean
  sslEnabled: boolean
  sslMode: string | null
  sslTrustServerCert: boolean
  connectionTimeoutMs: number
  queryTimeoutSeconds: number
  maxPoolSize: number
  readOnly: boolean
  status: ConnectionStatus
  poolActive: boolean
  lastConnectedAt: string | null
  lastTestedAt: string | null
  lastErrorMessage: string | null
  createdAt: string
  updatedAt: string
}

export interface ConnectionRequest {
  name: string
  description?: string
  dbType: DatabaseType
  host: string
  port: number
  databaseName: string
  oracleConnectionMode?: OracleConnectionMode | null
  username: string
  password?: string
  sslEnabled: boolean
  sslMode?: string | null
  sslTrustServerCert: boolean
  connectionTimeoutMs: number
  queryTimeoutSeconds: number
  maxPoolSize: number
  readOnly: boolean
}

export interface TestConnectionResponse {
  success: boolean
  databaseProduct: string
  databaseVersion: string
  latencyMs: number
  message: string
}

export interface AuditLogEntry {
  id: string
  username: string | null
  action: string
  resourceType: string | null
  resourceId: string | null
  status: 'SUCCESS' | 'FAILURE' | 'DENIED'
  ipAddress: string | null
  details: string | null
  createdAt: string
}

export interface DashboardSummary {
  totalConnections: number
  activeConnections: number
  failedConnections: number
  supportedDatabaseCount: number
  supportedDatabases: DatabaseTypeInfo[]
  recentConnections: DatabaseConnection[]
  recentActivity: AuditLogEntry[]
}

export interface TableSummary {
  catalog: string | null
  schema: string | null
  name: string
  type: string
  remarks: string | null
}

export interface ColumnMetadata {
  name: string
  dataType: string
  size: number
  decimalDigits: number
  nullable: boolean
  primaryKey: boolean
  defaultValue: string | null
  remarks: string | null
}

export interface ForeignKey {
  name: string | null
  columnName: string
  referencedSchema: string | null
  referencedTable: string
  referencedColumn: string
}

export interface IndexInfo {
  name: string
  columnName: string
  unique: boolean
  ordinalPosition: number
}

export interface TableMetadata {
  catalog: string | null
  schema: string | null
  tableName: string
  columns: ColumnMetadata[]
  primaryKeys: string[]
  foreignKeys: ForeignKey[]
  indexes: IndexInfo[]
}

export interface TableDataPage {
  tableName: string
  columns: string[]
  columnTypes: string[]
  rows: (string | number | boolean | null)[][]
  page: number
  size: number
  totalRows: number
  executionTimeMs: number
}

export interface QueryResult {
  statementType: string
  columns: string[]
  columnTypes: string[]
  rows: (string | number | boolean | null)[][]
  rowCount: number
  affectedRows: number
  truncated: boolean
  executionTimeMs: number
  message: string
}

export interface QueryHistoryEntry {
  id: string
  connectionId: string
  sqlText: string
  statementType: string
  status: 'SUCCESS' | 'FAILED' | 'BLOCKED' | 'TIMEOUT'
  rowCount: number
  executionTimeMs: number
  errorMessage: string | null
  executedAt: string
}

export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}
