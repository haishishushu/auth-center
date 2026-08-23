import { http } from './client'
import type { SessionUser } from '../types/models'

export async function getCsrf() { return (await http.get<{ status: 'required' }>('/bff/session/csrf')).data }
export interface CaptchaResponse { enabled: boolean; captchaId: string | null; imageData: string | null; expiresIn: number }
export async function getCaptcha() { return (await http.get<CaptchaResponse>('/bff/session/captcha')).data }
export interface LoginResponse { status: string; user?: SessionUser }
export async function login(payload: { username: string; password: string; captchaId?: string; captchaCode?: string }) { return (await http.post<LoginResponse>('/bff/session/login', payload)).data }
export async function getSession() { return (await http.get<SessionUser>('/bff/session/me', { skipErrorNotification: true })).data }
export async function updateSessionProfile(payload: { displayName?: string; avatarBase64?: string; email?: string; gender?: 0 | 1 | 2 }) { await http.put('/bff/session/me', payload) }
export async function changeSessionPassword(payload: { oldPassword: string; newPassword: string }) { await http.put('/bff/session/password', payload) }
export async function logout() { await http.post('/bff/session/logout') }
