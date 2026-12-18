<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'

/**
 * corn 生成器：把"手写六段表达式"换成"先挑频率，再选时间点"。
 *
 * 只负责生成字符串，真正的可解析性仍然由后端 Spring 的 CronExpression 判（它会先把 "?" 归一成 "*"）；
 * 这里能保证的是：段数永远对、"日/周"永远只指定一个、字符数不超过 task.corn 的列宽。
 * 编辑已有任务时会尝试把表达式反解回对应的选项，反解不回去就落到"自定义"，原值照常可改。
 */
const props = withDefaults(
  defineProps<{
    /** 六段 corn 表达式，和父表单双向绑定 */
    modelValue: string
    /** 表达式长度上限，默认对齐 task.corn 的 varchar(20) */
    maxLength?: number
  }>(),
  { maxLength: 20 },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

type CornMode = 'second' | 'minute' | 'hour' | 'day' | 'week' | 'month' | 'custom'

const MODES: { value: CornMode; label: string }[] = [
  { value: 'second', label: '每 N 秒' },
  { value: 'minute', label: '每 N 分钟' },
  { value: 'hour', label: '每小时' },
  { value: 'day', label: '每天' },
  { value: 'week', label: '每周' },
  { value: 'month', label: '每月' },
  { value: 'custom', label: '自定义' },
]

/** 用 Quartz/Spring 都认的三字母写法，比数字好读；日/周里"不指定"统一写 "?" */
const WEEK_DAYS: { value: string; label: string }[] = [
  { value: 'MON', label: '周一' },
  { value: 'TUE', label: '周二' },
  { value: 'WED', label: '周三' },
  { value: 'THU', label: '周四' },
  { value: 'FRI', label: '周五' },
  { value: 'SAT', label: '周六' },
  { value: 'SUN', label: '周日' },
]

const EVERY_N_SECONDS = [1, 5, 10, 15, 20, 30]
const EVERY_N_MINUTES = [1, 2, 5, 10, 15, 20, 30]
const MINUTES = range(0, 59)
const HOURS = range(0, 23)
const MONTH_DAYS = range(1, 31)

function range(from: number, to: number): number[] {
  return Array.from({ length: to - from + 1 }, (_, i) => from + i)
}

const mode = ref<CornMode>('minute')

interface CornState {
  /** 每 N 秒 */
  secondInterval: number
  /** 每 N 分钟 */
  interval: number
  /** 分 */
  minute: number
  /** 时 */
  hour: number
  /** 周几，多选 */
  weekDays: string[]
  /** 几号 */
  monthDay: number
  /** 自定义模式下直接编辑的原始表达式 */
  raw: string
}

const state = reactive<CornState>({
  secondInterval: 30,
  interval: 10,
  minute: 0,
  hour: 9,
  weekDays: ['MON'],
  monthDay: 1,
  raw: '',
})

/** 六段的形状：五个空格分隔的段，或 @hourly 这类宏 */
const SIX_FIELD = /^(@\w+|\S+(\s+\S+){5})$/

/** 日 / 周字段里"不指定"的两种写法 */
function unnamed(field: string): boolean {
  return field === '?' || field === '*'
}

function digits(value: string): number | null {
  return /^\d+$/.test(value) ? Number(value) : null
}

/** allow-create 让用户敲进来的间隔是字符串，统一收成 1~59 的整数；不合法就不生成 */
function toStep(value: number | string): number | null {
  const n = Number(value)
  return Number.isInteger(n) && n >= 1 && n <= 59 ? n : null
}

const secondStep = computed<number | null>(() => toStep(state.secondInterval))
const step = computed<number | null>(() => toStep(state.interval))

const expression = computed((): string => {
  const { minute, hour, weekDays, monthDay } = state
  switch (mode.value) {
    case 'second':
      return secondStep.value === null ? '' : `0/${secondStep.value} * * * * ?`
    case 'minute':
      return step.value === null ? '' : `0 0/${step.value} * * * ?`
    case 'hour':
      return `0 ${minute} * * * ?`
    case 'day':
      return `0 ${minute} ${hour} * * ?`
    case 'week':
      // 一天都没选时宁可不生成，也不偷偷替他选周一
      return weekDays.length > 0 ? `0 ${minute} ${hour} ? * ${weekDays.join(',')}` : ''
    case 'month':
      return `0 ${minute} ${hour} ${monthDay} * ?`
    default:
      return state.raw.trim()
  }
})

/** 界面下方那句人话，省得用户去脑补六段分别是什么 */
const description = computed((): string => {
  const at = `${String(state.hour).padStart(2, '0')}:${String(state.minute).padStart(2, '0')}`
  switch (mode.value) {
    case 'second':
      return secondStep.value === null
        ? '每隔要填 1~59 的整数秒'
        : `每 ${secondStep.value} 秒跑一次`
    case 'minute':
      return step.value === null ? '每隔要填 1~59 的整数分钟' : `每 ${step.value} 分钟跑一次`
    case 'hour':
      return `每小时的第 ${state.minute} 分跑一次`
    case 'day':
      return `每天 ${at} 跑一次`
    case 'week': {
      const names = WEEK_DAYS.filter((d) => state.weekDays.includes(d.value)).map((d) => d.label)
      return names.length > 0 ? `每周${names.join('、')}的 ${at} 跑一次` : '星期至少要选一天'
    }
    case 'month':
      return `每月 ${state.monthDay} 号的 ${at} 跑一次`
    default:
      return SIX_FIELD.test(expression.value)
        ? '自定义表达式，六段依次为 秒 分 时 日 月 周'
        : '需要六段（秒 分 时 日 月 周），空格分隔'
  }
})

/** 超列宽 / 段数不对 / 周没选日子 / 间隔不合法，都摆在提示里，提交时表单规则会再拦一次 */
const overflow = computed(() => expression.value.length > props.maxLength)
const shapeInvalid = computed(() => mode.value === 'custom' && !SIX_FIELD.test(expression.value))
const noWeekDay = computed(() => mode.value === 'week' && state.weekDays.length === 0)
const badStep = computed(
  () =>
    (mode.value === 'minute' && step.value === null) ||
    (mode.value === 'second' && secondStep.value === null),
)
const showWarn = computed(
  () => overflow.value || shapeInvalid.value || noWeekDay.value || badStep.value,
)

/**
 * 把外部（父表单回填）的表达式反解成界面选项；认不出来就整体交给"自定义"。
 * 只认"秒位是 0 或 0/N、其余段都是我们生成得出来的写法"这类值，其余表达式原样保留，避免改写用户从别处拷来的值。
 */
function applyExternal(value: string) {
  const raw = value.trim()
  state.raw = raw
  // 空值（刚点"新增"）不是"解析失败"，回到默认的"每 N 分钟"，别把空串当自定义
  if (!raw) {
    mode.value = 'minute'
    return
  }
  // 段数不对或者是 @daily 这类宏：原样交给"自定义"，不改写用户从别处拷来的值
  if (!SIX_FIELD.test(raw) || raw.startsWith('@')) {
    mode.value = 'custom'
    return
  }

  const [sec, min, hour, dom, month, dow] = raw.split(/\s+/)

  // 秒位带增量（每 N 秒）且后面全是通配，才认成"每 N 秒"
  const everySecond = /^(\*|0)\/(\d{1,2})$/.exec(sec)
  if (everySecond && min === '*' && hour === '*' && unnamed(dom) && month === '*' && unnamed(dow)) {
    const seconds = Number(everySecond[2])
    if (seconds >= 1 && seconds <= 59) {
      state.secondInterval = seconds
      mode.value = 'second'
      return
    }
  }

  if (sec !== '0' || month !== '*') {
    mode.value = 'custom'
    return
  }

  const everyMinute = /^(\*|0)\/(\d{1,2})$/.exec(min)
  if (everyMinute && hour === '*' && unnamed(dom) && unnamed(dow)) {
    const step = Number(everyMinute[2])
    if (step >= 1 && step <= 59) {
      state.interval = step
      mode.value = 'minute'
      return
    }
  }

  const minute = digits(min)
  if (minute === null) {
    mode.value = 'custom'
    return
  }
  state.minute = minute

  if (hour === '*' && unnamed(dom) && unnamed(dow)) {
    mode.value = 'hour'
    return
  }
  const dayOfHour = digits(hour)
  if (dayOfHour === null) {
    mode.value = 'custom'
    return
  }
  state.hour = dayOfHour

  if (!unnamed(dow)) {
    const days = dow.split(',').map((d) => d.trim().toUpperCase())
    const known = WEEK_DAYS.map((d) => d.value)
    if (unnamed(dom) && days.every((d) => known.includes(d))) {
      state.weekDays = days
      mode.value = 'week'
      return
    }
  }
  if (unnamed(dom) && unnamed(dow)) {
    mode.value = 'day'
    return
  }
  const dayOfMonth = digits(dom)
  if (dayOfMonth !== null && dayOfMonth >= 1 && dayOfMonth <= 31 && unnamed(dow)) {
    state.monthDay = dayOfMonth
    mode.value = 'month'
    return
  }
  mode.value = 'custom'
}

/** 自己发出去的值：父组件回填时先比一下，避免把自己的 emit 当成外部改动再解析一遍 */
let lastEmitted = props.modelValue.trim()

function emitValue(value: string) {
  lastEmitted = value
  emit('update:modelValue', value)
}

// 首屏就按父组件的值把选项还原出来，放到 onMounted 会先闪一下默认状态
applyExternal(props.modelValue)

/** 上一种"选频率"模式刚生成出来的表达式，切去"自定义"时带过去，省得用户从头敲 */
const lastGenerated = ref(expression.value)

watch(expression, (value) => {
  if (mode.value !== 'custom' && value) {
    lastGenerated.value = value
  }
  if (value && value !== props.modelValue) {
    emitValue(value)
  }
})

/**
 * 只有用户自己点"自定义"才把上一个生成的表达式带进输入框；
 * 反解失败时组件内部也会切到自定义，那种情况必须保留外部原值，所以用 change 事件而不是 watch(mode)。
 */
function onModeChange(next: string | number | boolean | undefined) {
  if (next === 'custom') {
    state.raw = lastGenerated.value
  }
}

watch(
  () => props.modelValue,
  (value) => {
    if (value === lastEmitted) return
    applyExternal(value)
    // 父表单被清空（例如点"新增"）时，界面显示的默认值要同步回去，不然显示的和提交的不是同一个
    if (expression.value !== value) {
      emitValue(expression.value)
    }
  },
)

onMounted(() => {
  if (!props.modelValue) {
    emitValue(expression.value)
  }
})
</script>

<template>
  <div class="corn">
    <el-radio-group v-model="mode" size="small" class="corn__modes" @change="onModeChange">
      <el-radio-button v-for="item in MODES" :key="item.value" :value="item.value">
        {{ item.label }}
      </el-radio-button>
    </el-radio-group>

    <div class="corn__params">
      <template v-if="mode === 'second'">
        <span class="corn__text">每隔</span>
        <el-select
          v-model="state.secondInterval"
          class="corn__field--sm"
          filterable
          allow-create
          default-first-option
        >
          <el-option
            v-for="n in EVERY_N_SECONDS"
            :key="n"
            :label="`${n} 秒`"
            :value="n"
          />
        </el-select>
        <span class="corn__text">跑一次</span>
      </template>

      <template v-else-if="mode === 'minute'">
        <span class="corn__text">每隔</span>
        <el-select
          v-model="state.interval"
          class="corn__field--sm"
          filterable
          allow-create
          default-first-option
        >
          <el-option
            v-for="n in EVERY_N_MINUTES"
            :key="n"
            :label="`${n} 分钟`"
            :value="n"
          />
        </el-select>
        <span class="corn__text">跑一次</span>
      </template>

      <template v-else-if="mode === 'hour'">
        <span class="corn__text">每小时的第</span>
        <el-select v-model="state.minute" class="corn__field--sm">
          <el-option v-for="m in MINUTES" :key="m" :label="`${m} 分`" :value="m" />
        </el-select>
        <span class="corn__text">跑一次</span>
      </template>

      <template v-else-if="mode === 'week'">
        <el-select
          v-model="state.weekDays"
          multiple
          collapse-tags
          collapse-tags-tooltip
          :max-collapse-tags="2"
          class="corn__field--week"
          placeholder="选星期"
        >
          <el-option v-for="d in WEEK_DAYS" :key="d.value" :label="d.label" :value="d.value" />
        </el-select>
      </template>

      <template v-else-if="mode === 'custom'">
        <el-input
          v-model="state.raw"
          :maxlength="maxLength"
          placeholder="0 0/10 * * * ?"
          class="corn__field--raw"
        />
      </template>

      <template v-if="mode === 'day' || mode === 'week' || mode === 'month'">
        <span v-if="mode === 'month'" class="corn__text">每月</span>
        <el-select v-if="mode === 'month'" v-model="state.monthDay" class="corn__field--sm">
          <el-option v-for="d in MONTH_DAYS" :key="d" :label="`${d} 号`" :value="d" />
        </el-select>
        <el-select v-model="state.hour" class="corn__field--sm">
          <el-option
            v-for="h in HOURS"
            :key="h"
            :label="`${String(h).padStart(2, '0')} 时`"
            :value="h"
          />
        </el-select>
        <el-select v-model="state.minute" class="corn__field--sm">
          <el-option v-for="m in MINUTES" :key="m" :label="`${m} 分`" :value="m" />
        </el-select>
      </template>
    </div>

    <div class="corn__out">
      <code class="corn__expr">{{ expression || '（还没选出来）' }}</code>
      <span class="corn__desc">{{ description }}</span>
      <span :class="['corn__count', { 'corn__count--over': overflow }]">
        {{ expression.length }}/{{ maxLength }} 字
      </span>
    </div>

    <div v-if="showWarn" class="corn__warn">
      <span v-if="overflow">
        超过 {{ maxLength }} 个字符就存不进 task.corn 这列，多选几天可以改成范围写法（例如 MON-FRI），或者换成"每天"。
      </span>
      <span v-else-if="noWeekDay">星期至少要选一天，否则生不出表达式。</span>
      <span v-else-if="badStep">
        每隔的{{ mode === 'second' ? '秒' : '分' }}数要填 1~59 的整数。
      </span>
      <span v-else>自定义表达式要六段、空格分隔。</span>
    </div>
  </div>
</template>

<style scoped>
.corn {
  width: 100%;
}

.corn__modes {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

/* radio-button 自带的左边框在换行时会少一格，这里统一用圆角块显示 */
.corn__modes :deep(.el-radio-button__inner) {
  border-radius: 6px;
  border-left: 1px solid var(--el-border-color);
}

.corn__params {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.corn__text {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.corn__field--sm {
  width: 92px;
}

.corn__field--week {
  width: 220px;
}

.corn__field--raw {
  flex: 1;
  min-width: 200px;
}

.corn__out {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  margin-top: 10px;
  font-size: 12px;
  background-color: var(--el-fill-color-light);
  border-radius: 6px;
}

.corn__expr {
  font-family: var(--el-font-family, monospace);
  font-weight: 600;
  color: var(--el-color-primary);
}

.corn__desc {
  color: var(--el-text-color-regular);
}

.corn__count {
  margin-left: auto;
  color: var(--el-text-color-secondary);
}

.corn__count--over {
  font-weight: 600;
  color: var(--el-color-danger);
}

.corn__warn {
  padding: 6px 10px;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-color-danger);
  background-color: var(--el-color-danger-light-9);
  border-radius: 6px;
}
</style>
