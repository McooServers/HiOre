<script setup lang="ts">
import { ref, computed } from 'vue'

interface ModEntry {
  id: string
  name: string
  detail: string
  favorite: boolean
  canOpen: boolean
}

interface HubHost {
  toggleFavorite(id: string): string
  openMod(id: string): boolean
  closeHub(): void
}

const props = defineProps<{
  initialJson: string
  host: HubHost
}>()

const tabLabels = ['全部模组', '我的收藏', '可打开']
const mods = ref<ModEntry[]>(JSON.parse(props.initialJson))
const activeTab = ref(0)
const query = ref('')
const status = ref('点击星标收藏 · 左侧高亮标记的卡片可直接打开')

const visible = computed(() => {
  const q = query.value.trim().toLowerCase()
  return mods.value.filter(mod => {
    if (activeTab.value === 1 && !mod.favorite) return false
    if (activeTab.value === 2 && !mod.canOpen) return false
    if (q && !mod.name.toLowerCase().includes(q) && !mod.id.toLowerCase().includes(q)) return false
    return true
  })
})

function onToggle(id: string) {
  mods.value = JSON.parse(props.host.toggleFavorite(id))
  status.value = '已更新收藏 ' + id
}

function onOpen(id: string) {
  status.value = props.host.openMod(id) ? '已打开 ' + id : '无法打开 ' + id
}

function onClose() {
  props.host.closeHub()
}
</script>

<template>
  <hub theme="ore">
    <div direction="row">
      <label role="title">HIORE</label>
      <label role="heading">模组中心</label>
      <button @click="onClose">返回</button>
    </div>
    <div direction="row">
      <tabs id="filter" :items="tabLabels" :selected="activeTab" @select="activeTab = $event" />
      <input id="search" v-model="query" />
    </div>
    <grid id="cards">
      <tool-card
        v-for="mod in visible"
        :key="mod.id"
        :id="mod.id"
        :name="mod.name"
        :detail="mod.detail"
        :pinned="mod.favorite"
        :can-open="mod.canOpen"
        @open="onOpen(mod.id)"
        @toggle="onToggle(mod.id)"
      />
      <label v-if="!visible.length">没有匹配的模组</label>
    </grid>
    <label>{{ status }}</label>
  </hub>
</template>
