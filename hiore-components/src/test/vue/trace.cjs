// Regenerate with NODE_PATH pointing to an external npm install of @vue/runtime-core@3.5.22.
const { createRenderer, h, ref, nextTick, version } = require('@vue/runtime-core')
const assert = require('node:assert/strict')
assert.equal(version, '3.5.22')
const live = process.argv.includes('--live')
const trace = []
const count = live ? 1000 : 3
const original = Array.from({ length: count }, (_, i) => i + 1)
const listeners = new Map()
const rows = []
let id = 0
const renderer = {
  createElement(type) {
    if (type === 'list') return { list: true }
    assert.equal(type, 'toggle')
    trace.push('create ' + ++id)
    return { id }
  },
  patchProp(node, key, oldValue, value) {
    if (key === 'onChange') {
      listeners.set(node.id, value)
      return
    }
    assert.equal(key, 'onState')
    trace.push(['set', node.id, value].join(' '))
  },
  insert(node, parent, anchor) {
    if (node.list) return
    if (rows.includes(node)) rows.splice(rows.indexOf(node), 1)
    assert.ok(!anchor || rows.includes(anchor))
    rows.splice(anchor ? rows.indexOf(anchor) : rows.length, 0, node)
    trace.push(['insert', node.id, anchor?.id ?? 0].join(' '))
  },
  remove(node) {
    if (node.list) return rows.slice().forEach(child => renderer.remove(child))
    assert.ok(rows.includes(node))
    rows.splice(rows.indexOf(node), 1)
    listeners.delete(node.id)
    trace.push('remove ' + node.id)
  },
  parentNode: () => root,
  nextSibling: node => rows[rows.indexOf(node) + 1] ?? null
}
const { createApp } = createRenderer(renderer)
const root = {}
const pinned = ref(false)
const onlyFavorites = ref(false)
const app = createApp({
  render() {
    const keys = onlyFavorites.value ? [count] : pinned.value ? [count, ...original.slice(0, -1)] : original
    return h('list', null, keys.map(key => h('toggle', {
      key,
      onState: key === count && pinned.value,
      onChange(value) {
        assert.equal(key, count)
        pinned.value = value
      }
    })))
  }
})
async function checkpoint(stage) {
  trace.push('check ' + stage)
  if (!live) return
  process.stdout.write(trace.splice(0).join('\n') + '\n')
  const { value } = await commands.next()
  if (stage === 'initial') {
    assert.equal(value, 'change ' + count + ' true')
    listeners.get(count)(true)
  } else {
    assert.equal(value, 'continue')
  }
}
const commands = live && require('node:readline').createInterface({ input: process.stdin })[Symbol.asyncIterator]()
async function virtualWindows() {
  const mount = require('./pairs.cjs')
  const runtime = require('@vue/runtime-core')
  const pairs = mount(runtime, 1)
  for (;;) {
    const { value } = await commands.next()
    const [op, ...args] = value.split(' ').map((v, i) => i ? Number(v) : v)
    if (op === 'close') break
    if (op === 'window') pairs.window(...args)
    else {
      assert.equal(op, 'input')
      if (!pairs.input(1, ...args)) {
        console.log('stale')
        continue
      }
    }
    await nextTick()
    console.log(pairs.snapshot())
  }
  pairs.close()
  assert.equal(pairs.input(1, 1, 0, 0, 1), false)
  const reopened = mount(runtime, 2)
  const epoch = reopened.window(1)
  await nextTick()
  assert.equal(reopened.input(1, epoch, 1, 0, 1), false)
  assert.equal(reopened.snapshot(), '1 1 0')
  assert.equal(reopened.input(2, epoch, 1, 0, 1), true)
  await nextTick()
  assert.equal(reopened.snapshot(), '1 1 1')
  const delayed = reopened.request(1, 0)
  const other = reopened.request(1, 1)
  const newer = reopened.request(1, 0)
  assert.equal(reopened.resolve(newer, 1, 1, 0), false)
  assert.equal(reopened.resolve(newer, 1, 0, 0), true)
  assert.equal(reopened.resolve(newer, 1, 0, 1), false)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(reopened.resolve(delayed, 1, 0, 1), false)
  const edited = reopened.request(1, 0)
  assert.equal(reopened.input(2, epoch, 1, 0, 1), true)
  assert.equal(reopened.resolve(edited, 1, 0, 0), false)
  assert.equal(reopened.resolve(other, 1, 1, 1), true)
  await nextTick()
  assert.equal(reopened.snapshot(), '1 1 3')
  const obsolete = reopened.request(1, 1)
  reopened.window(1, 3)
  await nextTick()
  assert.equal(reopened.resolve(obsolete, 1, 1, 0), false)
  const closing = reopened.request(1, 0)
  reopened.close()
  assert.equal(reopened.resolve(closing, 1, 0, 0), false)
  const fresh = mount(runtime, 3)
  fresh.window(1)
  await nextTick()
  const current = fresh.request(1, 0)
  assert.equal(fresh.resolve(delayed, 1, 0, 1), false)
  assert.equal(fresh.resolve(current, 1, 0, 1), true)
  fresh.close()
}
async function run() {
  app.mount(root)
  await checkpoint('initial')
  if (!live) pinned.value = true
  await nextTick()
  await checkpoint('pinned')
  onlyFavorites.value = true
  await nextTick()
  await checkpoint('filtered')
  app.unmount()
  assert.equal(listeners.size, 0)
  assert.equal(rows.length, 0)
  await checkpoint('empty')
  if (live) {
    await virtualWindows()
    await commands.return()
  }
  if (!live) require('node:fs').writeFileSync(__dirname + '/../resources/vue-tree.trace', trace.join('\n') + '\n')
}
run().catch(error => { console.error(error); process.exitCode = 1; process.stdin.destroy() })
