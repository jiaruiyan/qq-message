<script setup lang="ts">
import { ref, watch } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'
import {
  normalizeQueryMode,
  SERVER_QUERY_MODE_OPTIONS,
  type ServerQueryMode,
  type ServerTargetItem,
} from '@/util/addr'

/**
 * 服务器地址（ip:port）+ 查询模式（三选一，默认「优先 Steam API → A2S_INFO」）逐行输入组件
 */
interface Props {
  modelValue: ServerTargetItem[]
  placeholder?: string
  itemMaxLength?: number
  maxItems?: number
  minItems?: number
}

const props = withDefaults(defineProps<Props>(), {
  placeholder: '格式 ip:port，如 202.189.10.196:27002',
  itemMaxLength: 200,
  maxItems: 50,
  minItems: 1,
})

const emit = defineEmits<{ 'update:modelValue': [ServerTargetItem[]] }>()

interface Row {
  key: number
  addr: string
  queryMode: ServerQueryMode
}

let seed = 0
const rows = ref<Row[]>([])

function toRows(values: ServerTargetItem[]): Row[] {
  return values.map((item) => ({
    key: ++seed,
    addr: item.addr ?? '',
    queryMode: normalizeQueryMode(item.queryMode),
  }))
}

function sync() {
  emit(
    'update:modelValue',
    rows.value.map((row) => ({
      addr: row.addr,
      queryMode: row.queryMode,
    })),
  )
}

watch(
  () => props.modelValue,
  (values) => {
    const list = values ?? []
    if (
      rows.value.length === list.length &&
      rows.value.every(
        (row, idx) =>
          row.addr === (list[idx]?.addr ?? '') &&
          row.queryMode === normalizeQueryMode(list[idx]?.queryMode),
      )
    ) {
      return
    }
    rows.value = toRows(list)
  },
  { immediate: true, deep: true },
)

function onAddrInput(key: number, value: string) {
  const row = rows.value.find((item) => item.key === key)
  if (!row) return
  row.addr = value
  sync()
}

function onModeChange(key: number, mode: ServerQueryMode) {
  const row = rows.value.find((item) => item.key === key)
  if (!row) return
  row.queryMode = mode
  sync()
}

function removeRow(key: number) {
  if (rows.value.length <= props.minItems) return
  rows.value = rows.value.filter((item) => item.key !== key)
  sync()
}

function addRow() {
  if (rows.value.length >= props.maxItems) return
  rows.value = [...rows.value, { key: ++seed, addr: '', queryMode: 'STEAM_THEN_A2S' }]
  sync()
}
</script>

<template>
  <div class="addr-list">
    <div v-for="row in rows" :key="row.key" class="addr-list__row">
      <el-input
        class="addr-list__input"
        :model-value="row.addr"
        :placeholder="placeholder"
        :maxlength="itemMaxLength"
        @update:model-value="onAddrInput(row.key, $event)"
      />
      <el-select
        class="addr-list__mode"
        :model-value="row.queryMode"
        @update:model-value="onModeChange(row.key, $event as ServerQueryMode)"
      >
        <el-option
          v-for="opt in SERVER_QUERY_MODE_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-button
        link
        type="danger"
        :icon="Delete"
        :disabled="rows.length <= minItems"
        @click="removeRow(row.key)"
      />
    </div>

    <div class="addr-list__foot">
      <el-button link type="primary" :icon="Plus" :disabled="rows.length >= maxItems" @click="addRow">
        添加一条
      </el-button>
      <span class="addr-list__count">{{ rows.length }} / {{ maxItems }}</span>
    </div>
  </div>
</template>

<style scoped>
.addr-list {
  width: 100%;
}

.addr-list__row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.addr-list__row:last-child {
  margin-bottom: 0;
}

.addr-list__input {
  flex: 1;
  min-width: 0;
}

.addr-list__mode {
  width: 205px;
  flex-shrink: 0;
}

.addr-list__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.addr-list__count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
