<script setup lang="ts">
import {
  Dialog,
  IconAddCircle,
  IconExternalLinkLine,
  IconLink,
  IconRefreshLine,
  Toast,
  VAvatar,
  VButton,
  VCard,
  VDropdownDivider,
  VDropdownItem,
  VEmpty,
  VEntity,
  VEntityContainer,
  VEntityField,
  VLoading,
  VPageHeader,
  VSpace,
  VStatusDot,
  VTabbar,
  VTag,
} from '@halo-dev/components'
import { computed, onMounted, ref } from 'vue'
import FriendLinkEditModal from '@/components/FriendLinkEditModal.vue'
import {
  BACKLINK_DOT,
  BACKLINK_LABEL,
  checkAll,
  clone,
  checkFriendLink,
  deleteFriendLink,
  listFriendLinks,
  STATE_LABEL,
  updateFriendLink,
  type FriendLink,
  type State,
} from '@/api'

const links = ref<FriendLink[]>([])
const loading = ref(true)
const checking = ref<Record<string, boolean>>({})
const activeTab = ref<State | 'ALL'>('PENDING')
const keyword = ref('')
const editing = ref<FriendLink | undefined>()
const editorVisible = ref(false)

async function load() {
  loading.value = true
  try {
    links.value = (await listFriendLinks()).sort(
      (a, b) =>
        (a.spec.priority ?? 0) - (b.spec.priority ?? 0) ||
        (a.metadata.creationTimestamp ?? '').localeCompare(b.metadata.creationTimestamp ?? ''),
    )
    if (activeTab.value === 'PENDING' && count('PENDING') === 0) {
      activeTab.value = 'APPROVED'
    }
  } finally {
    loading.value = false
  }
}

function count(state: State) {
  return links.value.filter((l) => l.spec.state === state).length
}

const tabs = computed(() => [
  { id: 'PENDING', label: `待審核 (${count('PENDING')})` },
  { id: 'APPROVED', label: `已收錄 (${count('APPROVED')})` },
  { id: 'REJECTED', label: `已拒絕 (${count('REJECTED')})` },
  { id: 'ALL', label: `全部 (${links.value.length})` },
])

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return links.value.filter((l) => {
    if (activeTab.value !== 'ALL' && l.spec.state !== activeTab.value) return false
    if (!kw) return true
    return [l.spec.displayName, l.spec.url, l.spec.description, l.spec.group]
      .filter(Boolean)
      .some((v) => v!.toLowerCase().includes(kw))
  })
})

const stats = computed(() => {
  const approved = links.value.filter((l) => l.spec.state === 'APPROVED')
  return {
    approved: approved.length,
    mutual: approved.filter((l) => l.status?.backlink === 'FOUND').length,
    missing: approved.filter((l) => l.status?.backlink === 'MISSING').length,
    unreachable: approved.filter((l) => l.status?.backlink === 'UNREACHABLE').length,
  }
})

function replace(updated: FriendLink) {
  const i = links.value.findIndex((l) => l.metadata.name === updated.metadata.name)
  if (i >= 0) links.value[i] = updated
  else links.value.push(updated)
}

async function setState(link: FriendLink, state: State) {
  const copy = clone(link)
  copy.spec.state = state
  replace(await updateFriendLink(copy))
  Toast.success(state === 'APPROVED' ? `已收錄「${link.spec.displayName}」` : '已更新狀態')
}

async function check(link: FriendLink) {
  checking.value[link.metadata.name] = true
  try {
    const updated = await checkFriendLink(link.metadata.name)
    replace(updated)
    const s = updated.status?.backlink ?? 'UNKNOWN'
    Toast[s === 'FOUND' ? 'success' : 'warning'](`${link.spec.displayName}：${BACKLINK_LABEL[s]}`)
  } finally {
    checking.value[link.metadata.name] = false
  }
}

async function handleCheckAll() {
  await checkAll()
  Toast.info('已開始在背景檢查所有友站，稍後重新整理即可看到結果')
}

function remove(link: FriendLink) {
  Dialog.warning({
    title: `刪除「${link.spec.displayName}」？`,
    description: '刪除後無法復原。',
    confirmType: 'danger',
    async onConfirm() {
      await deleteFriendLink(link.metadata.name)
      links.value = links.value.filter((l) => l.metadata.name !== link.metadata.name)
      Toast.success('已刪除')
    },
  })
}

function openEditor(link?: FriendLink) {
  editing.value = link
  editorVisible.value = true
}

function formatTime(t?: string) {
  return t ? new Date(t).toLocaleString() : '—'
}

function hostOf(url: string) {
  try {
    return new URL(url).host
  } catch {
    return url
  }
}

function openUniverse() {
  window.open('/friends', '_blank')
}

onMounted(load)
</script>

<template>
  <VPageHeader title="友站宇宙">
    <template #icon>
      <IconLink class="mr-2 self-center" />
    </template>
    <template #actions>
      <VSpace>
        <VButton size="sm" @click="openUniverse">
          <template #icon><IconExternalLinkLine class="h-full w-full" /></template>
          查看宇宙頁面
        </VButton>
        <VButton size="sm" @click="handleCheckAll">
          <template #icon><IconRefreshLine class="h-full w-full" /></template>
          全部重新檢查
        </VButton>
        <VButton
          v-permission="['plugin:friend-links-universe:manage']"
          type="secondary"
          @click="openEditor()"
        >
          <template #icon><IconAddCircle class="h-full w-full" /></template>
          新增友站
        </VButton>
      </VSpace>
    </template>
  </VPageHeader>

  <div class="m-0 md:m-4">
    <div class="mb-4 grid grid-cols-2 gap-3 md:grid-cols-4">
      <div class="rounded-base border bg-white p-4">
        <div class="text-xs text-gray-500">已收錄</div>
        <div class="text-2xl font-semibold tabular-nums">{{ stats.approved }}</div>
      </div>
      <div class="rounded-base border bg-white p-4">
        <div class="text-xs text-gray-500">雙向互連</div>
        <div class="text-2xl font-semibold tabular-nums text-green-600">{{ stats.mutual }}</div>
      </div>
      <div class="rounded-base border bg-white p-4">
        <div class="text-xs text-gray-500">沒有回連</div>
        <div class="text-2xl font-semibold tabular-nums text-amber-600">{{ stats.missing }}</div>
      </div>
      <div class="rounded-base border bg-white p-4">
        <div class="text-xs text-gray-500">無法連線</div>
        <div class="text-2xl font-semibold tabular-nums text-red-600">{{ stats.unreachable }}</div>
      </div>
    </div>

    <VCard :body-class="['!p-0']">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2 border-b px-4 py-2">
          <VTabbar v-model:active-id="activeTab" :items="tabs" type="outline" />
          <input
            v-model="keyword"
            class="h-8 text-sm"
            style="
              width: 16rem;
              max-width: 100%;
              padding: 0 0.75rem;
              border: 1px solid #e5e7eb;
              border-radius: 0.375rem;
              outline: none;
            "
            placeholder="搜尋名稱、網址、分組"
          />
        </div>
      </template>

      <VLoading v-if="loading" />
      <VEmpty
        v-else-if="!filtered.length"
        :title="activeTab === 'PENDING' ? '沒有待審核的申請' : '這裡還沒有友站'"
        message="訪客可以在 /friends 頁面自助提交，也可以直接新增。"
      >
        <template #actions>
          <VButton @click="load">重新整理</VButton>
        </template>
      </VEmpty>

      <VEntityContainer v-else>
        <VEntity v-for="link in filtered" :key="link.metadata.name">
          <template #start>
            <VEntityField>
              <template #description>
                <VAvatar :src="link.spec.logo" :alt="link.spec.displayName" size="md" circle />
              </template>
            </VEntityField>
            <VEntityField :title="link.spec.displayName" :description="link.spec.description">
              <template #extra>
                <VSpace>
                  <a
                    :href="link.spec.url"
                    target="_blank"
                    rel="noopener"
                    class="text-xs text-gray-500 hover:text-gray-900"
                  >
                    {{ hostOf(link.spec.url) }}
                  </a>
                  <VTag v-if="link.spec.group">{{ link.spec.group }}</VTag>
                  <VTag v-if="link.spec.source === 'SUBMISSION'" theme="secondary">訪客提交</VTag>
                </VSpace>
              </template>
            </VEntityField>
          </template>
          <template #end>
            <VEntityField v-if="link.spec.message" :description="`留言：${link.spec.message}`" />
            <VEntityField>
              <template #description>
                <div
                  class="flex flex-col items-end gap-0.5 text-right"
                  style="max-width: 16rem"
                >
                  <VStatusDot
                    :state="BACKLINK_DOT[link.status?.backlink ?? 'UNKNOWN']"
                    :text="BACKLINK_LABEL[link.status?.backlink ?? 'UNKNOWN']"
                    :animate="checking[link.metadata.name]"
                  />
                  <a
                    v-if="link.status?.checkedPage"
                    :href="link.status.checkedPage"
                    target="_blank"
                    rel="noopener"
                    class="text-xs text-gray-400 hover:text-gray-700"
                    style="
                      display: block;
                      max-width: 16rem;
                      overflow: hidden;
                      white-space: nowrap;
                      text-overflow: ellipsis;
                    "
                    :title="link.status.message || link.status.checkedPage"
                  >
                    {{ link.status.message || link.status.checkedPage }}
                  </a>
                </div>
              </template>
            </VEntityField>
            <VEntityField
              :description="`上次檢查 ${formatTime(link.status?.lastCheckedAt)}`"
              width="11rem"
            />
            <VEntityField>
              <template #description>
                <VTag
                  :theme="
                    link.spec.state === 'APPROVED'
                      ? 'primary'
                      : link.spec.state === 'PENDING'
                        ? 'secondary'
                        : 'default'
                  "
                >
                  {{ STATE_LABEL[link.spec.state] }}
                </VTag>
              </template>
            </VEntityField>
            <VEntityField v-if="link.spec.state === 'PENDING'">
              <template #description>
                <VSpace v-permission="['plugin:friend-links-universe:manage']">
                  <VButton size="xs" type="primary" @click="setState(link, 'APPROVED')">收錄</VButton>
                  <VButton size="xs" type="danger" @click="setState(link, 'REJECTED')">拒絕</VButton>
                </VSpace>
              </template>
            </VEntityField>
          </template>
          <template #dropdownItems>
            <VDropdownItem @click="check(link)">立即檢查反向連結</VDropdownItem>
            <VDropdownItem @click="openEditor(link)">編輯</VDropdownItem>
            <VDropdownItem v-if="link.spec.state !== 'APPROVED'" @click="setState(link, 'APPROVED')">
              收錄
            </VDropdownItem>
            <VDropdownItem v-if="link.spec.state !== 'REJECTED'" @click="setState(link, 'REJECTED')">
              拒絕
            </VDropdownItem>
            <VDropdownDivider />
            <VDropdownItem type="danger" @click="remove(link)">刪除</VDropdownItem>
          </template>
        </VEntity>
      </VEntityContainer>
    </VCard>
  </div>

  <FriendLinkEditModal
    v-if="editorVisible"
    :link="editing"
    @close="editorVisible = false"
    @saved="replace"
  />
</template>
