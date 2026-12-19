const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { nextTick } = require('@vue/runtime-core')
const source = fs.readFileSync(path.join(__dirname, 'resources/hiore-probe/probe.js'), 'utf8')

async function verify(size, step) {
  const changes = []
  const bridge = { patch(id, on) { changes.push([id, on]) } }
  const mount = Function('require', 'bridge', 'return ' + source)(require, bridge)
  const app = mount(size, 'KEYED')
  app.verifyCycle(size)
  assert.deepEqual(changes.splice(0), Array.from({ length: size }, (_, id) => [id, false]))
  app.subscribeAll(step)
  app.subscribeAll(step)
  const ids = Array.from({ length: Math.ceil(size / step) }, (_, i) => i * step)
  for (const on of [true, false]) {
    app.change(on)
    app.change(on)
    await nextTick()
    app.verifyCycle(ids.length)
    assert.deepEqual(changes.splice(0), ids.map(id => [id, on]))
    app.change(on)
    await nextTick()
    app.verifyCycle(0)
  }
  app.close()
  app.change(true)
  await nextTick()
  assert.deepEqual(changes, [])
}

async function verifyWindow() {
  const slots = []
  const bridge = { patch(id, on) { slots[id] = on } }
  const mount = Function('require', 'bridge', 'return ' + source)(require, bridge)
  const app = mount(1000, 'WINDOW', 16)
  app.verifyCycle(16)
  assert.equal(slots.length, 16)
  assert.throws(() => app.seek(-1))
  assert.throws(() => app.seek(985))
  const initial = app.seek(0)
  assert.equal(app.input(initial, 1, true), true)
  await nextTick()
  app.verifyCycle(1)
  const moved = app.seek(1)
  assert.equal(app.input(initial, 1, false), false)
  assert.equal(app.input(moved, 0, true), false)
  await nextTick()
  app.verifyCycle(2)
  assert.deepEqual(slots, [true, ...Array(15).fill(false)])
  const tail = app.seek(984)
  assert.equal(app.input(tail, 999, true), true)
  await nextTick()
  app.verifyCycle(2)
  assert.equal(slots[15], true)
  const back = app.seek(0)
  assert.equal(app.input(initial, 1, false), false)
  await nextTick()
  app.verifyCycle(2)
  assert.deepEqual(slots, [false, true, ...Array(14).fill(false)])
  app.close()
  assert.equal(app.input(back, 1, false), false)
  assert.throws(() => app.seek(0))
}

async function run() {
  await verifyWindow()
  for (const [size, step] of [[1, 1], [11, 3], [1000, 64]]) await verify(size, step)
  console.log('Keyed row isolation, coalescing and teardown passed')
}

run().catch(error => { console.error(error); process.exitCode = 1 })
