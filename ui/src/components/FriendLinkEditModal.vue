<script setup lang="ts">
import { Toast, VButton, VModal, VSpace } from '@halo-dev/components'
import { computed, ref } from 'vue'
import {
  clone,
  createFriendLink,
  emptyFriendLink,
  updateFriendLink,
  type FriendLink,
} from '@/api'

const props = defineProps<{ link?: FriendLink }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', link: FriendLink): void }>()

const modal = ref<InstanceType<typeof VModal> | null>(null)
const form = ref<FriendLink>(props.link ? clone(props.link) : emptyFriendLink())
const saving = ref(false)
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const formRef = ref<any>(null)
const isUpdate = computed(() => !!props.link)

function blankToUndefined(v?: string) {
  return v && v.trim() ? v.trim() : undefined
}

async function submit() {
  saving.value = true
  try {
    const spec = form.value.spec
    spec.logo = blankToUndefined(spec.logo)
    spec.description = blankToUndefined(spec.description)
    spec.linkPageUrl = blankToUndefined(spec.linkPageUrl)
    spec.email = blankToUndefined(spec.email)
    spec.group = blankToUndefined(spec.group)
    const saved = isUpdate.value
      ? await updateFriendLink(form.value)
      : await createFriendLink(form.value)
    Toast.success('已儲存')
    emit('saved', saved)
    modal.value?.close()
  } catch (e) {
    console.error(e)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <VModal
    ref="modal"
    :title="isUpdate ? '編輯友站' : '新增友站'"
    :width="640"
    @close="emit('close')"
  >
    <FormKit
      ref="formRef"
      id="friend-link-form"
      v-model="form.spec"
      type="form"
      name="friend-link-form"
      :config="{ validationVisibility: 'submit' }"
      @submit="submit"
    >
      <FormKit type="text" name="displayName" label="網站名稱" validation="required|length:1,64" />
      <FormKit type="url" name="url" label="網站網址" validation="required|url" />
      <FormKit type="attachment" name="logo" label="頭像 / Logo" :accepts="['image/*']" />
      <FormKit type="textarea" name="description" label="描述" validation="length:0,300" />
      <FormKit
        type="url"
        name="linkPageUrl"
        label="友鏈頁網址"
        help="對方放置本站連結的頁面。留空時會從對方首頁自動探索。"
        validation="url"
      />
      <FormKit type="text" name="group" label="分組" help="例如：技術、生活。留空則不分組。" />
      <FormKit type="number" name="priority" label="排序" help="數字越小越前面" number="integer" />
      <FormKit
        type="select"
        name="state"
        label="狀態"
        :options="[
          { label: '已收錄', value: 'APPROVED' },
          { label: '待審核', value: 'PENDING' },
          { label: '已拒絕', value: 'REJECTED' },
        ]"
      />
      <FormKit type="email" name="email" label="聯絡信箱" help="僅管理員可見" validation="email" />
      <FormKit type="textarea" name="message" label="提交者留言" disabled />
    </FormKit>
    <template #footer>
      <VSpace>
        <VButton type="secondary" :loading="saving" @click="formRef?.node.submit()">
          儲存
        </VButton>
        <VButton @click="modal?.close()">取消</VButton>
      </VSpace>
    </template>
  </VModal>
</template>
