<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import type { FormInstance, FormRules } from 'element-plus'
import { userApi, type UserItem, type UserQuery } from '@/api/user'

const loading = ref(false)
const rows = ref<UserItem[]>([])
const total = ref(0)

const query = reactive<UserQuery>({
  keyword: '',
  current: 1,
  size: 10,
})

async function load() {
  loading.value = true
  const page = await userApi.page(query).catch(() => null)
  loading.value = false
  if (!page) return
  rows.value = page.records
  total.value = page.total
}

function search() {
  query.current = 1
  void load()
}

function reset() {
  query.keyword = ''
  query.current = 1
  void load()
}

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()

interface CreateUserForm {
  account: string
  password: string
  name: string
  qq: string
  phone: string
  isAdmin: boolean
}

const form = reactive<CreateUserForm>({
  account: '',
  password: '',
  name: '',
  qq: '',
  phone: '',
  isAdmin: false,
})

const rules: FormRules<CreateUserForm> = {
  account: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { max: 64, message: '登录账号不能超过 64 个字符', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 8, message: '初始密码长度不能少于 8 位', trigger: 'blur' },
  ],
}

function openCreate() {
  form.account = ''
  form.password = ''
  form.name = ''
  form.qq = ''
  form.phone = ''
  form.isAdmin = false
  dialogVisible.value = true
}

function resetForm() {
  formRef.value?.resetFields()
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  const created = await userApi
    .create({
      account: form.account.trim(),
      password: form.password,
      name: form.name.trim() || null,
      qq: form.qq.trim() || null,
      phone: form.phone.trim() || null,
      isAdmin: form.isAdmin,
    })
    .catch(() => null)
  submitting.value = false
  if (!created) return

  ElMessage.success('用户创建成功')
  dialogVisible.value = false
  void load()
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page-stack">
    <el-card shadow="never" class="page-card">
      <div class="toolbar">
        <div class="toolbar__filters">
          <el-input
            v-model="query.keyword"
            placeholder="搜索账号或昵称"
            clearable
            style="width: 240px"
            @keyup.enter="search"
            @clear="search"
          />
          <el-button type="primary" :icon="Search" @click="search">查询</el-button>
          <el-button :icon="Refresh" @click="reset">重置</el-button>
        </div>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建用户</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" stripe style="width: 100%; margin-top: 16px">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="account" label="登录账号" min-width="140" />
        <el-table-column prop="name" label="昵称" min-width="120">
          <template #default="{ row }">{{ row.name || '-' }}</template>
        </el-table-column>
        <el-table-column label="角色" width="110">
          <template #default="{ row }">
            <el-tag :type="row.admin ? 'danger' : 'success'" size="small" effect="plain">
              {{ row.admin ? '管理员' : '普通用户' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="qq" label="QQ" min-width="130">
          <template #default="{ row }">{{ row.qq || '-' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="手机号" min-width="130">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" min-width="170">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @size-change="load"
          @current-change="load"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      title="新建用户"
      width="460px"
      :close-on-click-modal="false"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="登录账号" prop="account">
          <el-input v-model="form.account" placeholder="请输入登录账号" />
        </el-form-item>
        <el-form-item label="初始密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="至少 8 位字符"
          />
        </el-form-item>
        <el-form-item label="昵称" prop="name">
          <el-input v-model="form.name" placeholder="可选" />
        </el-form-item>
        <el-form-item label="QQ" prop="qq">
          <el-input v-model="form.qq" placeholder="可选" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" placeholder="可选" />
        </el-form-item>
        <el-form-item label="管理员" prop="isAdmin">
          <el-switch v-model="form.isAdmin" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar__filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
