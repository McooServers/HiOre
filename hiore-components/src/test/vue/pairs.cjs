module.exports = function mountPairs({ createRenderer, ref, h, onUnmounted }, page) {
  if (!Number.isSafeInteger(page) || page < 1) throw Error('invalid page')
  const rows = []
  const keys = ref([])
  const selected = ref(new Map())
  let token = 0
  let sequence = 0
  const pending = new Map()
  function target(id, column) {
    if (closed || (column !== 0 && column !== 1)) return null
    const node = rows[keys.value.indexOf(id)]
    return node && node.item === id ? node : null
  }
  let live = 0
  let closed = false
  const Row = {
    props: ['item'],
    setup({ item }) {
      live++
      onUnmounted(() => live--)
      return () => h('pair', {
        item,
        bits: selected.value.get(item) ?? 0,
        change(column, on) {
          const before = selected.value.get(item) ?? 0
          const bit = 1 << column
          selected.value.set(item, on ? before | bit : before & ~bit)
        }
      })
    }
  }
  const root = {}
  const renderer = createRenderer({
    createElement(type) { return { type } },
    patchProp(node, key, old, value) { node[key] = value },
    insert(node, parent, anchor) {
      if (parent === root) return
      const old = rows.indexOf(node)
      if (old >= 0) rows.splice(old, 1)
      const index = anchor ? rows.indexOf(anchor) : rows.length
      if (index < 0) throw Error('missing anchor')
      rows.splice(index, 0, node)
    },
    remove: function removePair(node) {
      if (node.type === 'list') return rows.slice().forEach(child => removePair(child))
      const index = rows.indexOf(node)
      if (index < 0) throw Error('missing row')
      rows.splice(index, 1)
      node.change = null
    },
    parentNode: () => root,
    nextSibling: node => rows[rows.indexOf(node) + 1] ?? null
  })
  const app = renderer.createApp({
    render: () => h('list', null, keys.value.map(item => h(Row, { key: item, item })))
  })
  // The list container owns the ordered row array.
  app.mount(root)

  return {
    window(...items) {
      if (closed || items.some(id => !Number.isSafeInteger(id) || id < 0) ||
          new Set(items).size !== items.length) throw Error('invalid keys')
      keys.value = items
      pending.clear()
      return ++token
    },
    request(id, column) {
      if (!target(id, column)) throw Error('inactive cell')
      const ticket = [page, token, ++sequence].join('/')
      pending.set(id + '/' + column, ticket)
      return ticket
    },
    resolve(ticket, id, column, value) {
      const node = target(id, column)
      const cell = id + '/' + column
      if (!node || typeof ticket !== 'string' || pending.get(cell) !== ticket ||
          (value !== 0 && value !== 1)) return false
      pending.delete(cell)
      node.change(column, value)
      return true
    },
    input(source, epoch, id, column, value) {
      if (source !== page || epoch !== token || (value !== 0 && value !== 1)) return false
      const node = target(id, column)
      if (!node) return false
      pending.delete(id + '/' + column)
      node.change(column, value)
      return true
    },
    snapshot() {
      if (closed || live !== keys.value.length || rows.length !== live ||
          rows.some((node, i) => node.item !== keys.value[i])) throw Error('row order or lifetime')
      return [token, ...rows.flatMap(node => [node.item, node.bits])].join(' ')
    },
    close() {
      closed = true
      pending.clear()
      app.unmount()
      selected.value.clear()
      if (live || rows.length) throw Error('retained pair')
    }
  }
}
