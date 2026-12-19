<script setup lang="ts">
import { ref, computed } from 'vue'

const name = ref('')
const enabled = ref(true)
const saved = ref('尚未保存')
const summary = computed(() => (name.value.trim() || '未命名') + (enabled.value ? ' · 已启用' : ' · 已停用'))

function save() {
  saved.value = '已保存  ' + summary.value
}

function reset() {
  name.value = ''
  enabled.value = true
  saved.value = '尚未保存'
}
</script>

<template>
  <form theme="ore">
    <label role="title">配置预设</label>
    <label>预设名称</label>
    <input id="name" v-model="name" />
    <label>启用预设</label>
    <toggle id="enabled" v-model="enabled" />
    <label>预览  {{ summary }}</label>
    <div direction="row">
      <button variant="primary" :disabled="!name.trim()" @click="save">保存到本页</button>
      <button @click="reset">重置</button>
    </div>
    <label>{{ saved }}</label>
  </form>
</template>
