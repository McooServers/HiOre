((size, mode, capacity = size) => {
  const { createRenderer, h, ref, onUnmounted } = require('@vue/runtime-core')
  const windowed = mode === 'WINDOW'
  const keyed = mode === 'KEYED' || windowed
  const slots = windowed ? Math.min(size, capacity) : size
  const values = windowed ? new Uint8Array(size) : null
  let first = 0
  let generation = 0
  const rows = new Map()
  let roots = 0
  let renders = 0
  let writes = 0
  const KeyedRow = {
    props: ['id'],
    setup({ id }) {
      const on = ref(false)
      if (rows.has(id)) throw Error('duplicate key')
      rows.set(id, on)
      onUnmounted(() => rows.delete(id))
      return () => {
        renders++
        return h('toggle', { id, on: on.value })
      }
    }
  }
  const state = ref(false)
  const subscriptions = new Set()
  let subscribed = false
  const pending = []
  const batch = mode === 'BATCH'
  const flush = () => {
    if (batch) {
      bridge.batch(pending.join(''))
      pending.length = 0
    }
  }
  const toggle = id => h('toggle', { key: id, id, on: state.value })
  const Row = props => props.id === 0 ? toggle(props.id) :
    h('toggle', { id: props.id, on: false })
  let inserted = 0
  const renderer = createRenderer({
    createElement(type) { return { type } },
    insert(node, parent) {
      node.parent = parent
      if (node.type === 'toggle' && node.id !== inserted++) throw Error('unexpected order')
    },
    remove(node) { node.parent = null },
    parentNode(node) { return node.parent },
    nextSibling() { return null },
    patchProp(node, key, old, value) {
      if (key === 'id') node.id = value
      else if (key === 'on') {
        writes++
        if (batch) {
          if (node.id !== pending.length) throw Error('unordered batch')
          pending.push(value ? '1' : '0')
        } else if (mode !== 'SUBSCRIBE' || !subscribed || subscriptions.has(node.id)) bridge.patch(node.id, value)
      }
      else throw Error(key)
    }
  })
  const app = renderer.createApp({
    mounted: flush,
    updated: flush,
    render() {
      roots++
      return h('root', null, Array.from({ length: slots }, (_, id) => {
        if (keyed) return h(KeyedRow, { key: id, id })
        if (mode === 'ROW') return h(Row, { key: id, id })
        if (mode === 'PARENT' && id !== 0) return h('toggle', { key: id, id, on: false })
        return toggle(id)
      }))
    }
  })
  app.mount({})
  if (inserted !== slots) throw Error('incomplete mount')
  return {
    seek(start) {
      if (!windowed || !Number.isInteger(start) || start < 0 || start > size - slots || !rows.size) {
        throw Error('invalid window')
      }
      if (first !== start) {
        first = start
        generation++
        for (const [slot, on] of rows) on.value = !!values[first + slot]
      }
      return generation
    },
    input(token, id, value) {
      const on = rows.get(id - first)
      if (!windowed || token !== generation || !on) return false
      values[id] = value
      on.value = value
      return true
    },
    change(value) {
      if (keyed) {
        for (const id of subscriptions) rows.get(id).value = value
      } else state.value = value
    },
    verifyCycle(count) {
      if (keyed && (rows.size !== slots || roots !== 1 || renders !== count || writes !== count)) {
        throw Error('keyed render mismatch ' + [rows.size, roots, renders, writes])
      }
      if (mode === 'SUBSCRIBE' && (roots !== 1 || writes !== size)) throw Error('missing full diff')
      writes = renders = 0
      if (!keyed) roots = 0
    },
    subscribeAll(step) {
      for (let id = 0; id < size; id += step) subscriptions.add(id)
      subscribed = true
    },
    replay(value) {
      for (let id = 0; id < size; id++) bridge.patch(id, value)
    },
    close() {
      app.unmount()
      subscriptions.clear()
      if (rows.size) throw Error('row effects still registered')
    }
  }
})
