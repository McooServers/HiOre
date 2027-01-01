<script setup lang="ts">
import { ref } from 'vue'

const rows = ['Alpha 条目', 'Beta 条目', 'Gamma 条目', 'Delta 条目']
const muted = [1]
const blocked = [0]
const expandedOpts = ['低画质', '平衡', '高画质', '极高', '自定义']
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
        <label role="display">CONTROLS</label>
      </slot>
      <div direction="row" align="center" gap="sm">
        <label>音量</label>
        <slider class="bar" id="vol" mode="discrete" v-model="volume" width="slider" />
      </div>
      <div direction="row" align="center" gap="sm">
        <toggle class="switch" v-model="agreed" />
        <toggle id="serverToggle" :value="agreed" :disabled="agreed" @change="agreed = $event" />
        <choice id="agree" mode="checkbox" v-model="agreed" />
        <label>启用高级选项</label>
      </div>
      <segmented :animated="true" :muted-items="muted" :disabled-items="blocked" id="modePicker" class="picker" :items="agreed ? opts : expandedOpts" :selected="quality" @select="onPick" />
      <item-slot id="bareItem" @click="onOpenModal" :chrome-visible="false" :show-single="true" />
      <dropdown id="qual" size="standard" :items="opts" :selected="quality" @select="onPick" width="dropdown" />
      <virtual-list id="vlist" :items="rows" row-height="md" policy="fixed">
        <label v-for="item in rows">{{ item }}</label>
      </virtual-list>
      <div direction="row" gap="sm">
        <button class="trigger" variant="primary" @click="onOpenModal">打开弹窗</button>
        <button variant="secondary" @click="onReset">重置</button>
      </div>
      <label>{{ status }}</label>
    </surface>
    <modal :window-backdrop="true" transition="floating" class="glass" :blur-progress="volume" id="confirm" title="确认操作" size="sm" :open="modalOpen" @close="onCloseModal">
      <label>确定应用当前配置吗？</label>
      <button variant="danger" @click="onCloseModal">关闭</button>
    </modal>
  </form>
</template>

<style scoped>
.glass { background: var(--material-glass); border: var(--border-glass); }
.trigger { background: var(--material-glass); --hiore-hover-border: var(--border-glass); }
.bar { --hiore-fill-background: var(--material-glass); --hiore-knob-border-radius: var(--radius-pill); }
.picker {
  --hiore-selection-background: var(--material-glass);
  --hiore-label-normal-color: var(--color-text-primary);
  --hiore-label-selected-color: var(--color-text-on-light);
  --hiore-label-muted-color: var(--color-text-muted);
  --hiore-label-disabled-color: var(--color-text-disabled);
}
.switch {
  --hiore-track-off-background: var(--material-well);
  --hiore-track-on-background: var(--material-glass);
  --hiore-thumb-border: var(--border-glass);
}
</style>
