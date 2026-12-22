import React, { createContext, useContext, useEffect, useState } from 'react'
import { api, tokenStore } from '../api'
import type { UserProfile } from '../types'

interface AuthContextValue {
  user: UserProfile | null
  loading: boolean
  login: (usernameOrEmail: string, password: string) => Promise<void>
  logout: () => Promise<void>
  isAdmin: boolean
}

const AuthContext = createContext<AuthContextValue | null>(null)

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<UserProfile | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    const token = tokenStore.get()
    if (!token) {
      setLoading(false)
      return
    }
    api
      .me()
      .then((profile) => setUser(profile))
      .catch(() => {
        tokenStore.clear()
        setUser(null)
      })
      .finally(() => setLoading(false))
  }, [])

  const login = async (usernameOrEmail: string, password: string) => {
    const res = await api.login(usernameOrEmail, password)
    tokenStore.set(res.token)
    setUser(res.user)
  }

  const logout = async () => {
    try {
      await api.logout()
    } catch {
      // Clear local session even if server request fails
    }
    tokenStore.clear()
    setUser(null)
  }

  const isAdmin = Boolean(user?.roles?.includes('ROLE_ADMIN'))

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, isAdmin }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
