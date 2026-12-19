<script setup lang="ts">
import { ref, watch } from 'vue'
// ElMessage 由 unplugin-auto-import 注入（含样式）；ElMessageBox 不在注入清单里，只能显式引入并自带样式
import { ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
import { Delete, Plus, Promotion, Refresh } from '@element-plus/icons-vue'
import {
  emptyNotificationTarget,
  taskApi,
  type NotificationTarget,
  type QqGroupItem,
  type QqMemberItem,
} from '@/api/task'
import { botGroupApi } from '@/api/bot-group'

/**
 * 通知配置：一个群一行，选群 -> 拉群成员 -> 挑要 @ 的人 -> 可以先试发一条。
 *
 * 只在弹窗里选了机器人之后才出现（QQ 的群和成员都要用这个机器人的凭证去问，没机器人无从谈起）。
 * 群候选的两个来源：
 * 1. `bot_group`（`/bot-group/list`）—— 这台机器人**现在还在**的群，由 QQ 网关下行的群事件
 *    （GROUP_ADD_ROBOT 等）在服务端自动累积，不用人工登记；排在前面。
 * 2. 这台机器人已保存任务里配过的群（`/task/groups`）—— 兜住群事件接入之前的历史配置，
 *    以及群事件权限没开通、`bot_group` 还是空表的情况。
 * 两者按 group_openid 去重合并。要记住的仍然是：**QQ 没有「获取机器人所在群列表」接口**，
 * 所以新群里第一次配置还是得把 group_openid 粘进下拉，回车后调群信息接口校验并补群名。
 * 群成员接口（获取群成员列表）官方标注还在内邀阶段，拉不到时不拦配置：可以手输 member_openid。
 */
const props = withDefaults(
  defineProps<{
    /** 通知目标数组，和父表单双向绑定 */
    modelValue: NotificationTarget[]
    /** 当前选中的机器人，群和成员都用它的凭证去取 */
    botId?: number
    /** 编辑中的任务 id（新建未保存时为 null），用于测试推送失败日志关联任务 */
    taskId?: number | null
  }>(),
  { botId: undefined, taskId: null },
)

const emit = defineEmits<{ 'update:modelValue': [value: NotificationTarget[]] }>()

/** 单个群最多 @ 多少人，和后端 USER_MAX_ITEMS 一致 */
const USER_MAX = 50
/** 最多配几个群，和后端 NOTIFICATION_MAX_GROUPS 一致 */
const GROUP_MAX = 20

const groupOptions = ref<QqGroupItem[]>([])
const groupsLoading = ref(false)
/** bot_group 里一行都没有（表空的、群事件还没接上、或接口报错），提示文案要换成"只能手粘" */
const eventsEmpty = ref(true)
/** 按群 openid 缓存的成员，切机器人时整体清掉 */
const membersByGroup = ref<Record<string, QqMemberItem[]>>({})
const membersLoading = ref<Record<string, boolean>>({})
const membersNotice = ref<Record<string, string>>({})
/** 群校验：进行中的、以及已有结论的（成功带群名，失败带原因） */
const checking = ref<Record<string, boolean>>({})
const checked = ref<Record<string, { ok: boolean; text: string }>>({})
const testingIndex = ref<number | null>(null)

function preloadConfiguredMembers() {
  if (!props.botId) return
  for (const item of props.modelValue) {
    const openid = item.notificationGroup?.trim()
    if (openid) {
      void loadMembers(openid)
    }
  }
}

watch(
  () => props.botId,
  () => {
    membersByGroup.value = {}
    membersLoading.value = {}
    membersNotice.value = {}
    checking.value = {}
    checked.value = {}
    void loadGroups()
    preloadConfiguredMembers()
  },
  { immediate: true },
)

watch(
  () => props.modelValue.map((item) => item.notificationGroup?.trim() ?? '').join(','),
  () => {
    preloadConfiguredMembers()
  },
)

/**
 * 群候选：`bot_group`（群事件累积，机器人在群的那些）在前，已保存任务里配过的群补在后面，
 * 按 group_openid 去重。
 * <p>
 * 两个来源都只读库、都不会去打 QQ，所以并发取就行，也不用放宽超时。
 * bot_group 那一路单独 catch：表还没建、群事件权限没开通时它可能直接报错，
 * 这种情况下必须退回原来的历史候选，不能把整个下拉搞空。
 * </p>
 */
async function loadGroups() {
  if (!props.botId) {
    groupOptions.value = []
    eventsEmpty.value = true
    return
  }
  groupsLoading.value = true
  const [fromEvents, fromTasks] = await Promise.all([
    botGroupApi.list(props.botId).catch(() => null),
    taskApi.groups(props.botId).catch(() => null),
  ])
  groupsLoading.value = false
  const merged: QqGroupItem[] = []
  const seen = new Set<string>()
  // 群事件那一路的 groupName/memberCount 与 QqGroupItem 同名，可以直接摊平
  for (const group of [...(fromEvents ?? []), ...(fromTasks ?? [])]) {
    if (!group.groupOpenid || seen.has(group.groupOpenid)) {
      continue
    }
    seen.add(group.groupOpenid)
    merged.push({
      groupOpenid: group.groupOpenid,
      groupName: group.groupName ?? null,
      memberCount: group.memberCount ?? null,
    })
  }
  groupOptions.value = merged
  eventsEmpty.value = !fromEvents?.length
}

function patch(index: number, part: Partial<NotificationTarget>) {
  emit(
    'update:modelValue',
    props.modelValue.map((item, i) => (i === index ? { ...item, ...part } : item)),
  )
}

function groupLabel(group: QqGroupItem): string {
  return group.groupName ? `${group.groupName}（${group.groupOpenid}）` : group.groupOpenid
}

async function onGroupChange(index: number, raw: string | number) {
  const openid = String(raw ?? '').trim()
  // 换群就把上一次的 @ 人清掉：成员 openid 是每个群各自一套，跨群留着只会 @ 错人
  patch(index, { notificationGroup: openid, groupName: null, notificationUser: [], notificationUserName: [] })
  if (!openid) return
  void verifyGroup(openid)
  void loadMembers(openid)
}

async function verifyGroup(openid: string) {
  if (!props.botId) return
  checking.value = { ...checking.value, [openid]: true }
  const info = await taskApi.checkGroup(props.botId, openid).catch(() => null)
  checking.value = { ...checking.value, [openid]: false }
  checked.value = {
    ...checked.value,
    [openid]: info
      ? { ok: true, text: info.groupName ? `群名：${info.groupName}` : '校验通过（接口未返回群名）' }
      : { ok: false, text: '校验失败：确认填的是 group_openid，且这个机器人在群里' },
  }
  if (info?.groupName) {
    emit(
      'update:modelValue',
      props.modelValue.map((item) =>
        item.notificationGroup === openid ? { ...item, groupName: info.groupName } : item,
      ),
    )
  }
}

async function loadMembers(openid: string, force = false) {
  if (!props.botId || (!force && membersByGroup.value[openid]) || membersLoading.value[openid]) return
  membersLoading.value = { ...membersLoading.value, [openid]: true }
  const list = await taskApi.groupMembers(props.botId, openid, force).catch(() => null)
  membersLoading.value = { ...membersLoading.value, [openid]: false }
  if (!list) {
    membersNotice.value = {
      ...membersNotice.value,
      [openid]: '群成员没拉回来（该接口为内邀/白名单能力），可以直接手输 member_openid',
    }
    return
  }
  membersByGroup.value = { ...membersByGroup.value, [openid]: list }
  const rest = { ...membersNotice.value }
  delete rest[openid]
  membersNotice.value = rest
}

/**
 * @ 人员的候选：缓存里的群成员 + 已经选中但成员接口没返回的（历史配置、手输的 openid），
 * 后者拿昵称快照补上，避免回显时只剩一串 openid。
 */
function memberOptions(item: NotificationTarget): { value: string; label: string }[] {
  const options = (membersByGroup.value[item.notificationGroup] ?? []).map((member) => ({
    value: member.memberOpenid,
    label: member.username ? `${member.username}（${member.memberRole ?? 'member'}）` : member.memberOpenid,
  }))
  const known = new Set(options.map((option) => option.value))
  item.notificationUser.forEach((openid, position) => {
    if (!known.has(openid)) {
      options.push({ value: openid, label: item.notificationUserName[position] ?? openid })
    }
  })
  return options
}

function onUsersChange(index: number, values: unknown) {
  const item = props.modelValue[index]
  const openids = (values as (string | number)[]).map((value) => String(value)).slice(0, USER_MAX)
  const cached = membersByGroup.value[item.notificationGroup] ?? []
  // 昵称快照的顺序跟 notificationUser 对齐，位置找不到时按 openid 在旧快照里捞一次，
  // 还捞不到就直接存 openid，回显时至少不是空的
  const nameOf = (openid: string, position: number): string =>
    cached.find((member) => member.memberOpenid === openid)?.username
    ?? item.notificationUserName[item.notificationUser.indexOf(openid)]
    ?? item.notificationUserName[position]
    ?? openid
  patch(index, {
    notificationUser: openids,
    notificationUserName: openids.map((openid, position) => nameOf(openid, position)),
  })
}

function addRow() {
  if (props.modelValue.length >= GROUP_MAX) return
  emit('update:modelValue', [...props.modelValue, emptyNotificationTarget()])
}

function removeRow(index: number) {
  // 至少保留一个群：删到只剩一条时按钮就灰掉了，服务层还有同样的一条校验兜底
  if (props.modelValue.length <= 1) return
  emit(
    'update:modelValue',
    props.modelValue.filter((_, i) => i !== index),
  )
}

function prepared(): NotificationTarget[] {
  return props.modelValue
    .map((item) => ({ ...item, notificationGroup: item.notificationGroup.trim() }))
    .filter((item) => item.notificationGroup)
}

async function testRow(index: number) {
  const item = props.modelValue[index]
  const openid = item.notificationGroup.trim()
  if (!props.botId) {
    ElMessage.warning('请先选择机器人')
    return
  }
  if (!openid) {
    ElMessage.warning('请先选要测试的群')
    return
  }
  testingIndex.value = index
  const results = await taskApi
    .testNotification({
      botId: props.botId,
      taskId: props.taskId ?? undefined,
      notificationList: [{ ...item, notificationGroup: openid }],
    })
    .catch(() => null)
  testingIndex.value = null
  if (!results?.length) return
  const result = results[0]
  const label = result.groupName ? `${result.groupName}（${result.groupOpenid}）` : result.groupOpenid
  if (result.success) {
    ElMessage.success(`已发送到 ${label}`)
    return
  }
  void ElMessageBox.alert(`发送到 ${label} 失败：${result.message}`, '测试未通过', { type: 'error' })
}

async function testAll() {
  const targets = prepared()
  if (!props.botId) {
    ElMessage.warning('请先选择机器人')
    return
  }
  if (!targets.length) {
    ElMessage.warning('先配好至少一个群再测试')
    return
  }
  testingIndex.value = -1
  const results = await taskApi
    .testNotification({
      botId: props.botId,
      taskId: props.taskId ?? undefined,
      notificationList: targets,
    })
    .catch(() => null)
  testingIndex.value = null
  if (!results?.length) return
  const failed = results.filter((result) => !result.success)
  const lines = results.map(
    (result) => `${result.success ? '✓' : '✗'} ${result.groupName ?? result.groupOpenid}：${result.message}`,
  )
  const title = failed.length ? `${failed.length}/${results.length} 个群失败` : `${results.length} 个群都已发送`
  void ElMessageBox.alert(lines.join('\n'), title, { type: failed.length ? 'error' : 'success' })
}
</script>

<template>
  <div class="notify">
    <div v-for="(item, index) in modelValue" :key="index" class="notify__row">
      <div class="notify__line">
        <el-select
          :model-value="item.notificationGroup"
          placeholder="选择群，或粘贴 group_openid 后回车"
          filterable
          allow-create
          default-first-option
          :loading="groupsLoading"
          :no-data-text="groupOptions.length ? '暂无匹配' : '还没同步到机器人在的群，可直接粘贴 group_openid'"
          class="notify__group"
          @change="onGroupChange(index, $event)"
        >
          <el-option
            v-for="group in groupOptions"
            :key="group.groupOpenid"
            :label="groupLabel(group)"
            :value="group.groupOpenid"
          />
        </el-select>

        <el-button
          link
          type="danger"
          :icon="Delete"
          :disabled="modelValue.length <= 1"
          class="notify__remove"
          @click="removeRow(index)"
        >
          删除
        </el-button>
        <el-button
          link
          type="primary"
          :icon="Promotion"
          :loading="testingIndex === index"
          @click="testRow(index)"
        >
          测试
        </el-button>
      </div>

      <div v-if="checking[item.notificationGroup]" class="notify__tip">正在校验群…</div>
      <div
        v-else-if="checked[item.notificationGroup]"
        :class="['notify__tip', checked[item.notificationGroup].ok ? 'notify__tip--ok' : 'notify__tip--bad']"
      >
        {{ checked[item.notificationGroup].text }}
      </div>

      <div class="notify__line">
        <el-select
          :model-value="item.notificationUser"
          placeholder="选择要 @ 的人员（可多选，也可手输 member_openid）"
          multiple
          collapse-tags
          collapse-tags-tooltip
          filterable
          allow-create
          default-first-option
          :loading="membersLoading[item.notificationGroup]"
          :disabled="!item.notificationGroup"
          class="notify__users"
          @visible-change="(open: boolean) => open && item.notificationGroup && loadMembers(item.notificationGroup)"
          @change="onUsersChange(index, $event)"
        >
          <el-option
            v-for="option in memberOptions(item)"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
        <el-button
          link
          type="primary"
          :icon="Refresh"
          :loading="membersLoading[item.notificationGroup]"
          :disabled="!item.notificationGroup"
          @click="loadMembers(item.notificationGroup, true)"
        >
          刷新成员
        </el-button>
        <el-switch
          :model-value="item.notification === 1"
          active-text="通知全员"
          @change="patch(index, { notification: $event ? 1 : 0 })"
        />
      </div>

      <div v-if="membersNotice[item.notificationGroup]" class="notify__tip">{{ membersNotice[item.notificationGroup] }}</div>
    </div>

    <div class="notify__foot">
      <el-button
        link
        type="primary"
        :icon="Plus"
        :disabled="modelValue.length >= GROUP_MAX"
        @click="addRow"
      >
        添加群
      </el-button>
      <el-button link type="primary" :loading="testingIndex === -1" @click="testAll">测试全部</el-button>
    </div>
    <p class="notify__hint">
      <template v-if="eventsEmpty">
        还没从群事件同步到这台机器人在的群（表是空的，或群事件订阅权限还没批下来），当前候选来自它已保存的任务；
        新群请直接粘贴 group_openid（不是群号）回车校验。
      </template>
      <template v-else>
        下拉里排在前面的是群事件同步到的「机器人在群」，后面补这台机器人历史配过的群；
        QQ 没有「机器人所在群列表」接口，所以新进群第一次配置仍要粘贴 group_openid（不是群号）回车校验。
      </template>
      至少保留一个群，@ 人员选填。
    </p>
  </div>
</template>

<style scoped>
.notify {
  width: 100%;
}

.notify__row {
  padding: 10px 12px;
  margin-bottom: 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.notify__line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.notify__group {
  flex: 1;
}

.notify__users {
  flex: 1;
}

.notify__remove {
  flex: none;
}

.notify__tip {
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.notify__tip--ok {
  color: var(--el-color-success);
}

.notify__tip--bad {
  color: var(--el-color-danger);
}

.notify__foot {
  display: flex;
  align-items: center;
  gap: 16px;
}

.notify__hint {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
</style>
