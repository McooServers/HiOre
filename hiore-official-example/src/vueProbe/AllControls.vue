<script setup lang="ts">
import { ref } from 'vue'

const rows = ['Alpha 条目', 'Beta 条目', 'Gamma 条目', 'Delta 条目']
const opts = ['低画质', '平衡', '高画质']
const volume = ref(0.5)
const agreed = ref(false)
const quality = ref(1)
const modalOpen = ref(false)
const status = ref('就绪')

function onOpenModal() {
  modalOpen.value = true
}

function onCloseModal() {
  modalOpen.value = false
}

function onPick(i: number) {
  quality.value = i
  status.value = '已选档位 ' + i
}

function onReset() {
  volume.value = 0.5
  agreed.value = false
  quality.value = 1
  status.value = '已重置'
}
</script>

<template>
  <form theme="modern">
    <surface id="panel" variant="card" direction="column" gap="sm" padding="md">
      <slot name="header">
        <label role="title">扩展控件示例</label>
      </slot>
      <div direction="row" align="center" gap="sm">
        <label>音量</label>
        <slider id="vol" mode="discrete" v-model="volume" width="slider" />
      </div>
      <div direction="row" align="center" gap="sm">
        <choice id="agree" mode="checkbox" v-model="agreed" />
        <label>启用高级选项</label>
      </div>
      <dropdown id="qual" size="standard" :items="opts" :selected="quality" @select="onPick" width="dropdown" />
      <virtual-list id="vlist" :items="rows" row-height="md" policy="fixed">
        <label v-for="item in rows">{{ item }}</label>
      </virtual-list>
      <div direction="row" gap="sm">
        <button variant="primary" @click="onOpenModal">打开弹窗</button>
        <button variant="secondary" @click="onReset">重置</button>
      </div>
      <label>{{ status }}</label>
    </surface>
    <modal id="confirm" title="确认操作" size="sm" :open="modalOpen" @close="onCloseModal">
      <label>确定应用当前配置吗？</label>
      <button variant="danger" @click="onCloseModal">关闭</button>
    </modal>
  </form>
</template>
