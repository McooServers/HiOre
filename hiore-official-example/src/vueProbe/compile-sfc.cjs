const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { stripTypeScriptTypes } = require('node:module')
const { parse, parseCache, compileScript, version } = require('@vue/compiler-sfc')
const babel = require('@babel/parser')
const mode = process.argv[2]
const filename = process.argv[3] || path.join(__dirname, 'Preset.vue')

const props = {
  label: ['role'],
  button: ['variant', ':disabled', '@click'],
  input: ['id', 'v-model', ':value', '@input'],
  toggle: ['id', 'v-model', ':value', '@change']
}
const protocol = 'hiore.sfc/1'
function compile(text, controls) {
  // Inline template compilation transforms the cached AST. Undo needs a fresh descriptor.
  parseCache.clear()
  const { descriptor: d, errors } = parse(text, { filename })
  if (errors.length) throw errors[0]
  function fail(node, message, code = 'TEMPLATE') {
    const { line, column } = node.loc.start
    throw Object.assign(Error(filename + ':' + line + ':' + column + ' ' + message), { code, loc: { line, column } })
  }
  if (d.styles.length) fail(d.styles[0], 'CSS 尚未接入，请使用内置主题')
  if (!d.template || !d.scriptSetup || d.script || d.scriptSetup.lang !== 'ts') {
    throw Error(filename + ' 需要 template 和 script setup lang="ts"')
  }
  const roots = d.template.ast.children.filter(node => node.type !== 3)
  const root = roots[0]
  if (roots.length !== 1 || root.tag !== 'form') fail(d.template, '需要单个 form 根节点')
  for (const p of root.props) {
    if (p.type !== 6 || p.name !== 'theme' || !['ore', 'modern', 'soft'].includes(p.value?.content)) {
      fail(p, 'form 仅支持静态 theme="ore"、"modern" 或 "soft"', 'INVALID_THEME')
    }
  }
  if (controls) controls.theme = root.props[0]?.value.content ?? 'modern'
  const models = []
  const ids = new Set()
  function visit(parent, groups) {
    if (!parent.children.some(node => node.type === 1)) fail(parent, '容器至少需要一个控件', 'EMPTY_GROUP')
    for (const node of parent.children) {
      if (node.type === 3) continue
      if (node.tag === 'div') {
        const [prop] = node.props
        if (node.props.length !== 1 || prop.type !== 6 || prop.name !== 'direction'
            || !['row', 'column'].includes(prop.value?.content)) {
          fail(prop ?? node, 'div 需要静态 direction="row" 或 "column"', 'INVALID_DIRECTION')
        }
        const { line, column } = node.loc.start
        visit(node, [...groups, { direction: prop.value.content, line, column }])
        continue
      }
      if (!Object.hasOwn(props, node.tag)) fail(node, '可用标签 ' + Object.keys(props).join(', '), 'UNKNOWN_TAG')
      controls?.push({
        tag: node.tag, groups,
        id: node.props.find(p => p.type === 6 && p.name === 'id')?.value?.content ?? null,
        line: node.loc.start.line, column: node.loc.start.column,
        attributes: node.props.map(p => p.type === 6 ? p.name : p.rawName)
      })
      const allowed = props[node.tag]
      const seen = new Set()
      for (const p of node.props) {
        const key = p.type === 6 ? p.name : p.rawName
        if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
        if (key === 'v-model') {
          if (!p.exp?.content.trim()) fail(p, 'v-model 需要 ref 名称', 'INVALID_MODEL')
          models.push({ prop: p, tag: node.tag, name: p.exp.content.trim() })
        }
        if (key === 'id') {
          const id = p.value?.content
          if (!id?.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
          ids.add(id)
        }
        if (key === 'role' && p.value?.content !== 'title') fail(p, '仅支持 role="title"')
        if (key === 'variant' && p.value?.content !== 'primary') fail(p, '仅支持 variant="primary"')
        if (/^[:@]/.test(key) && !p.exp?.content.trim()) fail(p, key + ' 需要表达式')
        seen.add(key)
      }
      if (seen.has('v-model') && seen.size > 1 + Number(seen.has('id'))) {
        fail(node, 'v-model 与显式绑定不能混用', 'MODEL_CONFLICT')
      }
      for (const key of allowed) {
        if (seen.has('v-model')) break
        if (key !== ':disabled' && /^[:@]/.test(key) && !seen.has(key)) fail(node, '缺少 ' + key, 'MISSING_BINDING')
      }
      if (node.children.some(child => child.type === 1) ||
          (['input','toggle'].includes(node.tag) && node.children.length)) fail(node, '控件不支持嵌套')
    }
  }
  visit(root, [])
  // Lower only validated attributes. Preserve the original AST locations for diagnostics.
  let target = d
  if (models.length) {
    const script = compileScript(d, { id: 'hiore' })
    const refs = new Map()
    const imports = new Set(Object.entries(script.imports)
      .filter(([, entry]) => entry.source === 'vue' && entry.imported === 'ref')
      .map(([name]) => name))
    for (const stmt of script.scriptSetupAst) {
      if (stmt.type !== 'VariableDeclaration' || stmt.kind !== 'const') continue
      for (const { id, init } of stmt.declarations) {
        if (id.type === 'Identifier' && init?.type === 'CallExpression' && imports.has(init.callee.name)) {
          refs.set(id.name, init.arguments[0]?.type)
        }
      }
    }
    for (const { prop, tag, name } of models.reverse()) {
      if (!refs.has(name)) fail(prop, 'v-model 需要直接声明的 const 变量并用 Vue ref 初始化', 'INVALID_MODEL')
      const initial = refs.get(name)
      if (['StringLiteral', 'BooleanLiteral', 'NumericLiteral', 'NullLiteral'].includes(initial)
          && initial !== (tag === 'input' ? 'StringLiteral' : 'BooleanLiteral')) {
        fail(prop, tag === 'input' ? '输入框需要字符串 ref' : '开关需要布尔 ref', 'MODEL_TYPE')
      }
      const event = tag === 'input' ? 'input' : 'change'
      const binding = ':value="' + name + '" @' + event + '="' + name + ' = $event"'
      text = text.slice(0, prop.loc.start.offset) + binding + text.slice(prop.loc.end.offset)
    }
    target = parse(text, { filename }).descriptor
  }
  const result = compileScript(target, { id: 'hiore', inlineTemplate: true, isProd: true })
  let js = stripTypeScriptTypes(result.content)
  const program = babel.parse(js, { sourceType: 'module' }).program
  for (const stmt of program.body.reverse()) {
    if (stmt.type === 'ImportDeclaration') {
      if (stmt.source.value !== 'vue' || stmt.specifiers.some(s => s.type !== 'ImportSpecifier')) {
        throw Error(filename + ' 只支持 Vue 具名导入')
      }
      const names = stmt.specifiers.map(s => s.imported.name + ':' + s.local.name)
      js = js.slice(0, stmt.start) + 'const {' + names + '} = Vue;' + js.slice(stmt.end)
    } else if (stmt.type === 'ExportDefaultDeclaration') {
      js = js.slice(0, stmt.start) + 'return ' + js.slice(stmt.declaration.start)
    }
  }
  return '(Vue => {\n' + js + '\n})'
}
async function main() {
  assert.equal(version, '3.5.22')
  if (mode === '--watch') {
    let previous
    function refresh() {
      try {
        const source = fs.readFileSync(filename, 'utf8')
        if (source === previous) return
        previous = source
        console.log('JS ' + Buffer.from(compile(source)).toString('base64'))
      } catch (error) {
        console.log(diagnostic(error))
      }
    }
    fs.watchFile(filename, { interval: 200 }, refresh)
    process.stdin.on('end', () => fs.unwatchFile(filename)).resume()
    refresh()
    return
  }
  const source = fs.readFileSync(filename, 'utf8')
  const controls = []
  const js = compile(source, controls)
  if (mode === '--diagnose') {
    console.log(JSON.stringify({ protocol, ok: true, filename, vue: version, root: 'form', theme: controls.theme, controls }))
    return
  }
  if (mode === '--check') {
    console.log(JSON.stringify({ ok: true, filename }))
    return
  }
  if (mode === '--preview' || mode === '--test') {
    // Only preview trusted local components. --check never evaluates user code.
    const Vue = require('@vue/runtime-core')
    const renderer = fs.readFileSync(path.join(__dirname, 'resources/hiore-probe/form.js'), 'utf8')
    const mount = Function('return ' + renderer)()
    const app = mount(Vue, Function('return ' + js)())
    try {
      const fields = app.fields
      if (mode === '--preview') {
        console.log(JSON.stringify({ ok: true, theme: app.theme, layout: app.layout, fields: fields.map(({ id, type, text, value, role, variant, disabled }) =>
          ({ id, type, text, value, role, variant, disabled })) }))
        return
      }
      const fixture = '<script setup lang="ts">const x = true</script><template><form>BODY</form></template>'
      const sample = body => compile(fixture.replace('BODY', body))
      assert.throws(() => sample('<input typo="x"/>'), /:[0-9]+:[0-9]+ .*@input/)
      assert.throws(() => sample('<button @click="">OK</button>'), /需要表达式/)
      assert.throws(() => sample('<toggle :value="x"/>'), /缺少 @change/)
      assert.throws(() => compile(source + '<style>form{}</style>'), /CSS/)
      assert.throws(() => sample('<toggle id="a" :value="x" @change="x"/><toggle id="a" :value="x" @change="x"/>'), /重复/)
      assert.equal(app.theme, controls.theme)
      assert.throws(() => compile(fixture.replace('<form>', '<form theme="typo">').replace('BODY', '<label/>')),
        { code: 'INVALID_THEME' })
      assert.throws(() => sample('<div direction="row"></div>'), { code: 'EMPTY_GROUP' })
      assert.throws(() => sample('<div direction="bad"><label/></div>'), { code: 'INVALID_DIRECTION' })
      assert.throws(() => sample('<input v-model="x"/>'), { code: 'INVALID_MODEL' })
      assert.throws(() => sample('<toggle v-model="x" :value="x"/>'), { code: 'MODEL_CONFLICT' })
      assert.throws(() => sample('<input v-model.trim="x"/>'), { code: 'UNKNOWN_ATTRIBUTE' })
      const typed = fixture.replace('const x = true', "import { ref as state } from 'vue'; const x = state(true)")
      assert.throws(() => compile(typed.replace('BODY', '<input v-model="x"/>')), { code: 'MODEL_TYPE' })
      const alias = mount(Vue, Function('return ' + compile(typed.replace('BODY', '<toggle v-model="x"/>')))())
      alias.event(0, false)
      await Vue.nextTick()
      assert.equal(alias.fields[0].value, false)
      alias.close()
      const grouped = mount(Vue, Function('return ' + sample(
        '<div direction="column"><label>A</label><div direction="row"><label>B</label><label>C</label></div></div>'
      ))())
      assert.deepEqual(grouped.layout, [{ direction: 'column', children: [0, { direction: 'row', children: [1, 2] }] }])
      grouped.close()
      assert.equal(controls.length, fields.length)
      const input = fields.findIndex(f => f.type === 'input' && f.id === 'name')
      const toggle = fields.findIndex(f => f.type === 'toggle' && f.id === 'enabled')
      const save = fields.findIndex(f => f.type === 'button' && f.variant === 'primary')
      const reset = fields.findIndex(f => f.type === 'button' && !f.variant)
      const status = fields.find(f => f.type === 'label' && f.text === '尚未保存')
      assert.ok(input >= 0 && toggle >= 0 && save >= 0 && reset >= 0 && status)
      assert.equal(controls[input].id, 'name')
      assert.equal(controls[input].tag, 'input')
      const { line, column } = controls[input]
      assert.ok(source.split('\n')[line - 1].slice(column - 1).startsWith('<input'))
      assert.throws(() => sample('<input typo="x"/>'), error => {
        const report = JSON.parse(diagnostic(error))
        return report.protocol === protocol && report.code === 'UNKNOWN_ATTRIBUTE' && report.location.line === 1
      })
      assert.equal(fields[input].id, 'name')
      assert.equal(fields[toggle].id, 'enabled')
      assert.equal(compile(source), js, 'undo must recompile the original source')
      assert.equal(fields[save].disabled, true)
      app.event(save, true)
      await Vue.nextTick()
      assert.equal(status.text, '尚未保存')
      app.event(input, '   ')
      await Vue.nextTick()
      assert.equal(fields[save].disabled, true)
      app.event(input, '星河')
      await Vue.nextTick()
      assert.equal(fields[save].disabled, false)
      app.event(toggle, false)
      app.event(save, true)
      await Vue.nextTick()
      assert.equal(status.text, '已保存  星河 · 已停用')
      app.event(reset, true)
      await Vue.nextTick()
      assert.equal(fields[save].disabled, true)
      assert.equal(fields[input].value, '')
      assert.equal(fields[toggle].value, true)
      assert.equal(status.text, '尚未保存')
    } finally {
      app.close()
    }
    return
  }
  if (!mode?.endsWith('.js')) throw Error('expected --check, --preview, --test or output.js')
  fs.mkdirSync(path.dirname(mode), { recursive: true })
  fs.writeFileSync(mode, js)
  console.log('Preset.vue compiled with Vue ' + version)
}
function diagnostic(error) {
  return JSON.stringify({ protocol, ok: false, filename, code: String(error.code ?? 'COMPILE'),
    message: error.message, location: error.loc?.start ?? error.loc ?? null })
}
main().catch(error => {
  const report = diagnostic(error)
  if (mode === '--diagnose') console.log(report)
  else console.error(report)
  process.exitCode = 1
})