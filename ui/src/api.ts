import { axiosInstance } from '@halo-dev/api-client'

export const GROUP = 'universe.friendlink.run'
export const VERSION = 'v1alpha1'
const CORE = `/apis/${GROUP}/${VERSION}/friendlinks`
const CONSOLE = `/apis/console.api.${GROUP}/${VERSION}`

export type State = 'PENDING' | 'APPROVED' | 'REJECTED'
export type BacklinkState = 'UNKNOWN' | 'FOUND' | 'MISSING' | 'UNREACHABLE'

export interface FriendLink {
  apiVersion: string
  kind: 'FriendLink'
  metadata: {
    name: string
    generateName?: string
    version?: number
    creationTimestamp?: string
    deletionTimestamp?: string
  }
  spec: {
    displayName: string
    url: string
    logo?: string
    description?: string
    linkPageUrl?: string
    email?: string
    group?: string
    priority?: number
    state: State
    source: 'ADMIN' | 'SUBMISSION'
    message?: string
  }
  status?: {
    backlink?: BacklinkState
    backlinkHref?: string
    checkedPage?: string
    httpStatus?: number
    message?: string
    siteTitle?: string
    lastCheckedAt?: string
    outboundHosts?: string[]
  }
}

interface ListResult<T> {
  items: T[]
  total: number
}

export function emptyFriendLink(): FriendLink {
  return {
    apiVersion: `${GROUP}/${VERSION}`,
    kind: 'FriendLink',
    metadata: { name: '', generateName: 'friendlink-' },
    spec: {
      displayName: '',
      url: '',
      logo: '',
      description: '',
      linkPageUrl: '',
      email: '',
      group: '',
      priority: 0,
      state: 'APPROVED',
      source: 'ADMIN',
    },
  }
}

export async function listFriendLinks(): Promise<FriendLink[]> {
  const { data } = await axiosInstance.get<ListResult<FriendLink>>(CORE, {
    params: { page: 0, size: 0 },
  })
  return data.items
}

export async function createFriendLink(link: FriendLink): Promise<FriendLink> {
  const { data } = await axiosInstance.post<FriendLink>(CORE, link)
  return data
}

export async function updateFriendLink(link: FriendLink): Promise<FriendLink> {
  const { data } = await axiosInstance.put<FriendLink>(`${CORE}/${link.metadata.name}`, link)
  return data
}

export async function deleteFriendLink(name: string): Promise<void> {
  await axiosInstance.delete(`${CORE}/${name}`)
}

export async function checkFriendLink(name: string): Promise<FriendLink> {
  const { data } = await axiosInstance.post<FriendLink>(`${CONSOLE}/friendlinks/${name}/check`)
  return data
}

export async function checkAll(): Promise<void> {
  await axiosInstance.post(`${CONSOLE}/checks`)
}

export const STATE_LABEL: Record<State, string> = {
  PENDING: '待審核',
  APPROVED: '已收錄',
  REJECTED: '已拒絕',
}

export const BACKLINK_LABEL: Record<BacklinkState, string> = {
  UNKNOWN: '尚未檢查',
  FOUND: '雙向互連',
  MISSING: '沒有回連',
  UNREACHABLE: '無法連線',
}

export const BACKLINK_DOT: Record<BacklinkState, 'default' | 'success' | 'warning' | 'error'> = {
  UNKNOWN: 'default',
  FOUND: 'success',
  MISSING: 'warning',
  UNREACHABLE: 'error',
}

/** Vue 的 reactive proxy 不能直接 structuredClone，用 JSON 深拷貝。 */
export function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}
