<script setup lang="ts">
import { ref, watch } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'

/**
 * 一个「字符串数组」的输入控件：一行一个输入框，可以加、可以删，最少留 minItems 条。
 * <p>
 * 任务的 IP 列表和地图列表都用它。库里这两列存的是 JSON 数组，所以这里的 v-model 就是 string[]，
 * 不再是过去那种「一行一个」的大文本框 —— 分隔符由组件负责，页面拿不到拼错的字符串。
 * </p>
 */
interface Props {
  modelValue: string[]
  placeholder?: string
  /** 单条最长字符数，和后端 requireItemList 的限制保持一致 */
  itemMaxLength?: number
  maxItems?: number
  /** 低于这个条数时删除按钮点不动，用来兜住「至少保留一条」 */
  minItems?: number
}

const props = withDefaults(defineProps<Props>(), {
  placeholder: '',
  itemMaxLength: 200,
  maxItems: 50,
  minItems: 1,
})

const emit = defineEmits<{ 'update:modelValue': [string[]] }>()

/**
 * 行用自增 key 而不是下标做 v-for 的 key：删中间一行时下标会整体前移，
 * 输入框会跟着错位（表现为「删掉的是上面那条」）。
 */
interface Row {
  key: number
  value: string
}

let seed = 0
const rows = ref<Row[]>([])

function toRows(values: string[]): Row[] {
  return values.map((value) => ({ key: ++seed, value }))
}

function sync() {
  emit(
    'update:modelValue',
    rows.value.map((row) => row.value),
  )
}

watch(
  () => props.modelValue,
  (values) => {
    // 自己 emit 出去的值会原样转回来，内容一致时不重建，否则输入框刚打的字会被重新挂载一次
    const current = rows.value.map((row) => row.value)
    if (current.length === values.length && current.every((value, index) => value === values[index])) {
      return
    }
    rows.value = toRows(values)
  },
  { immediate: true },
)

function onInput(key: number, value: string) {
  const row = rows.value.find((item) => item.key === key)
  if (!row) return
  row.value = value
  sync()
}

function removeRow(key: number) {
  if (rows.value.length <= props.minItems) return
  rows.value = rows.value.filter((item) => item.key !== key)
  sync()
}

function addRow() {
  if (rows.value.length >= props.maxItems) return
  rows.value = [...rows.value, { key: ++seed, value: '' }]
  sync()
}
</script>

<template>
  <div class="str-list">
    <div v-for="row in rows" :key="row.key" class="str-list__row">
      <el-input
        :model-value="row.value"
        :placeholder="placeholder"
        :maxlength="itemMaxLength"
        @update:model-value="onInput(row.key, $event)"
      />
      <el-button
        link
        type="danger"
        :icon="Delete"
        :disabled="rows.length <= minItems"
        @click="removeRow(row.key)"
      />
    </div>

    <div class="str-list__foot">
      <el-button link type="primary" :icon="Plus" :disabled="rows.length >= maxItems" @click="addRow">
        添加一条
      </el-button>
      <span class="str-list__count">{{ rows.length }} / {{ maxItems }}</span>
    </div>
  </div>
</template>

<style scoped>
.str-list {
  width: 100%;
}

.str-list__row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.str-list__row:last-child {
  margin-bottom: 0;
}

.str-list__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.str-list__count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
