const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { stripTypeScriptTypes } = require('node:module')
const { parse, parseCache, compileScript, version } = require('@vue/compiler-sfc')
const babel = require('@babel/parser')
const { parseStyles, resolveClassLayout } = require('./parse-css.cjs')
const exampleProbeDir = process.env.HIORE_PROBE_DIR
  ? path.resolve(process.env.HIORE_PROBE_DIR)
  : path.resolve(__dirname, '../../hiore-official-example/src/vueProbe')
const mode = process.argv[2]
const filename = process.argv[3] || path.join(exampleProbeDir, 'Preset.vue')

const schema = JSON.parse(fs.readFileSync(path.join(__dirname, 'hiore-schema.json'), 'utf8'))
assert.equal(schema.protocol, 'hiore.schema/1')

const layoutAttrs = schema.layoutAttrs || {}
const layoutAttrNames = Object.keys(layoutAttrs)

function propsForRoot(rootName) {
  const rootSpec = schema.roots[rootName]
  const map = {}
  for (const tag of rootSpec.controls) {
    const ctrl = schema.controls[tag]
    const attrs = Object.entries(ctrl.attrs)
      .filter(([, spec]) => !spec.roots || spec.roots.includes(rootName))
      .map(([name]) => name)
    if (ctrl.allowLayoutAttrs) {
      for (const la of layoutAttrNames) {
        if (!attrs.includes(la)) attrs.push(la)
      }
    }
    map[tag] = attrs
  }
  return map
}

function containerProps(tag) {
  const spec = schema.containers[tag]
  if (!spec) return []
  const attrs = Object.keys(spec.attrs || {})
  if (spec.allowLayoutAttrs) {
    for (const la of layoutAttrNames) {
      if (!attrs.includes(la)) attrs.push(la)
    }
  }
  return attrs
}

function toCamelProp(name) {
  return name.replace(/-([a-z])/g, (_, c) => c.toUpperCase())
}

const rootNames = Object.keys(schema.roots)
const validThemes = schema.themes
const formProps = propsForRoot('form')
const hubProps = propsForRoot('hub')
const customTags = new Set([
  ...rootNames,
  ...Object.keys(schema.containers),
  ...Object.keys(schema.controls)
])
const templateOptions = { isCustomElement: tag => customTags.has(tag) }

function emitDts() {
  const lines = [
    '// Generated from hiore-schema.json (' + schema.protocol + '). Do not edit manually.',
    '/**',
    ' * HiOre AOT <script setup lang="ts"> restricted subset:',
    ' * - Imports: named imports from \'vue\' only (ref, computed).',
    ' * - Types: interface for records (properties only) or host callbacks (methods only); inline defineProps<{ ... }>() supported.',
    ' * - State: const x = ref<T>(init) / const arr = [lit, ...] / const c = computed(() => expr or filter block).',
    ' * - JSON: parse directly via JSON.parse(str) as MyRecord[] (no custom try/catch or Array.isArray wrappers).',
    ' * - Filter: list.value.filter(item => { const k = ...; if (...) return false/true; return boolExpr }).',
    ' * - Handlers: function name(p: Type) { local const/let; if/else; ref.value = expr; props.host.method(...); return; }.',
    ' * - Unsupported in AOT: try/catch, Array.isArray, .find(), .map(), object spread, eval().',
    ' * - Styles use single class selectors, flexbox, gap, padding, margin and size tokens.',
    ' * - Only surface accepts border-radius, background, border and box-shadow via --radius-*, --material-*, --border-* and --shadow-*.',
    ' * - A standalone surface can omit script setup and uses a transparent scene root.',
    ' * - Game widgets: item-slot, item-grid, fluid-slot, entity-preview, model-preview accept opaque handles (ItemHandle, FluidHandle, EntityHandle, ModelHandle) via defineProps.',
    ' * - Template: pass entry.id (not whole record) if host/handler expects string; <label> inside <grid> requires v-if.',
    ' */',
    'export type HiOreTheme = ' + validThemes.map(t => JSON.stringify(t)).join(' | ') + ';',
    'export type Float = number;',
    'export type ItemHandle = { readonly __hioreBrand: \'ItemHandle\' };',
    'export type FluidHandle = { readonly __hioreBrand: \'FluidHandle\' };',
    'export type EntityHandle = { readonly __hioreBrand: \'EntityHandle\' };',
    'export type ModelHandle = { readonly __hioreBrand: \'ModelHandle\' };',
    '',
    'export interface HiOreLayoutAttrs {'
  ]
  for (const [name, spec] of Object.entries(layoutAttrs)) {
    const tsType = spec.enum ? spec.enum.map(v => JSON.stringify(v)).join(' | ') : (spec.type || 'string')
    lines.push('  ' + JSON.stringify(name) + '?: ' + tsType + ';')
  }
  lines.push('}')
  lines.push('')
  lines.push('export interface HiOreContainerElements {')
  for (const rootTag of rootNames) {
    lines.push('  ' + JSON.stringify(rootTag) + ': { theme?: HiOreTheme };')
  }
  for (const [tag, spec] of Object.entries(schema.containers)) {
    const ext = spec.allowLayoutAttrs ? ' extends HiOreLayoutAttrs' : ''
    const fields = []
    for (const [attr, attrSpec] of Object.entries(spec.attrs || {})) {
      if (attr.startsWith('v-')) continue
      const key = attr.replace(/^[:@]/, '')
      const isEvent = attr.startsWith('@')
      const propName = isEvent
        ? 'on' + key.charAt(0).toUpperCase() + toCamelProp(key.slice(1))
        : toCamelProp(key)
      let tsType = 'unknown'
      if (attrSpec.enum) tsType = attrSpec.enum.map(v => JSON.stringify(v)).join(' | ')
      else if (isEvent) tsType = attrSpec.payload === 'void' ? '() => void' : '(value: ' + attrSpec.payload + ') => void'
      else if (attrSpec.type) tsType = attrSpec.type
      const optional = attrSpec.required ? '' : '?'
      fields.push('    ' + propName + optional + ': ' + tsType + ';')
    }
    if (ext) {
      lines.push('  ' + JSON.stringify(tag) + ': HiOreLayoutAttrs & {')
    } else {
      lines.push('  ' + JSON.stringify(tag) + ': {')
    }
    lines.push(...fields)
    lines.push('  };')
  }
  lines.push('}')
  lines.push('')
  lines.push('/**')
  lines.push(' * HiOre AOT control elements.')
  lines.push(' * - input/toggle/choice/slider support v-model="<ref>" OR explicit :value + @input/@change.')
  lines.push(' * - button supports variant="primary" | "secondary" | "danger" | "ghost" and optional :disabled.')
  lines.push(' * - v-if works on controls, div, and surface (and empty label inside grid).')
  lines.push(' * - virtual-list expects a single v-for child template; slot supports optional name and fallback.')
  lines.push(' */')
  lines.push('export interface HiOreControlElements {')
  for (const [tag, spec] of Object.entries(schema.controls)) {
    const fields = []
    for (const [attr, attrSpec] of Object.entries(spec.attrs)) {
      if (attr.startsWith('v-')) continue
      const key = attr.replace(/^[:@]/, '')
      const isEvent = attr.startsWith('@')
      const propName = isEvent
        ? 'on' + key.charAt(0).toUpperCase() + toCamelProp(key.slice(1))
        : toCamelProp(key)
      let tsType = 'unknown'
      if (attrSpec.enum) tsType = attrSpec.enum.map(v => JSON.stringify(v)).join(' | ')
      else if (attrSpec.enumByRoot) tsType = [...new Set(Object.values(schema.roots).flatMap(r => r.roles))].map(v => JSON.stringify(v)).join(' | ')
      else if (isEvent) tsType = attrSpec.payload === 'void' ? '() => void' : '(value: ' + attrSpec.payload + ') => void'
      else if (attrSpec.type) tsType = attrSpec.type
      const optional = attrSpec.required ? '' : '?'
      fields.push('    ' + propName + optional + ': ' + tsType + ';')
    }
    const prefix = spec.allowLayoutAttrs ? 'HiOreLayoutAttrs & {' : '{'
    lines.push('  ' + JSON.stringify(tag) + ': ' + prefix)
    lines.push(...fields)
    lines.push('  };')
  }
  lines.push('}')
  lines.push('')
  lines.push('export type HiOreElements = HiOreContainerElements & HiOreControlElements;')
  return lines.join('\n') + '\n'
}

const protocol = 'hiore.sfc/1'
function compile(text, controls, file = filename) {
  // Inline template compilation transforms the cached AST. Undo needs a fresh descriptor.
  parseCache.clear()
  // Vue reuses the parsed template AST when inlining it, including each node's element type.
  const parseOptions = { filename: file, templateParseOptions: templateOptions }
  const { descriptor: d, errors } = parse(text, parseOptions)
  if (errors.length) throw errors[0]
  function fail(node, message, code = 'TEMPLATE') {
    const { line, column } = node.loc.start
    throw Object.assign(Error(file + ':' + line + ':' + column + ' ' + message), { code, loc: { line, column } })
  }
  const cssMap = parseStyles(d.styles, schema, file, fail)
  const roots = d.template?.ast.children.filter(node => node.type !== 3) || []
  const standalone = roots.length === 1 && roots[0].tag === 'surface'
  if (!d.template || d.script || (d.scriptSetup ? d.scriptSetup.lang !== 'ts' : !standalone)) {
    throw Error(file + ' 需要 template 和 script setup lang="ts"')
  }
  const root = standalone ? { tag: 'form', props: [], children: roots, loc: d.template.loc } : roots[0]
  if (roots.length !== 1 || !rootNames.includes(root.tag)) fail(d.template, '需要单个 form、hub 或 surface 根节点')
  const isHub = root.tag === 'hub'
  const props = isHub ? hubProps : formProps
  const allowedRoles = schema.roots[root.tag].roles
  for (const p of root.props) {
    if (p.type !== 6 || p.name !== 'theme' || !validThemes.includes(p.value?.content)) {
      fail(p, root.tag + ' 仅支持静态 theme=' + validThemes.map(t => '"' + t + '"').join('、'), 'INVALID_THEME')
    }
  }
  if (controls) {
    controls.theme = root.props[0]?.value.content ?? schema.defaultTheme
    controls.root = standalone ? 'surface' : root.tag
  }
  const models = []
  const ids = new Set()
  const locs = []
  const allowedContainers = schema.roots[root.tag].containers
  function validateLayoutAttr(p, key, surface = false) {
    if (key === ':class') {
      fail(p, '暂不支持动态 :class 绑定，请使用静态 class="..."', 'UNSUPPORTED_SYNTAX')
    }
    const spec = layoutAttrs[key]
    if (!spec) return false
    if (key === 'class') {
      if (p.type !== 6) fail(p, 'class 仅支持静态类名', 'UNSUPPORTED_SYNTAX')
      resolveClassLayout(p.value?.content ?? '', cssMap, p, fail, surface)
      return true
    }
    const val = p.value?.content
    if (p.type !== 6 || !val || !spec.enum.includes(val)) {
      fail(p, key + ' 仅支持 Token: ' + spec.enum.join(' | '), 'INVALID_TOKEN')
    }
    return true
  }
  function visit(parent, groups, inVirtualList = false) {
    const allowEmpty = parent.tag === 'slot'
    if (!allowEmpty && !parent.children.some(node => node.type === 1)) {
      fail(parent, '容器至少需要一个控件', 'EMPTY_GROUP')
    }
    for (const node of parent.children) {
      if (node.type === 3) continue
      if (node.tag === 'div') {
        let dir = null
        let classDir = null
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (key === 'direction') {
            if (p.type !== 6 || !['row', 'column', 'row-reverse', 'column-reverse'].includes(p.value?.content)) {
              fail(p, 'div 需要静态 direction="row"、"column"、"row-reverse" 或 "column-reverse"', 'INVALID_DIRECTION')
            }
            dir = p.value.content
          } else if (key === 'v-if') {
            if (!p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
          } else if (key === 'class') {
            if (p.type !== 6) fail(p, 'class 仅支持静态类名', 'UNSUPPORTED_SYNTAX')
            const resolved = resolveClassLayout(p.value?.content ?? '', cssMap, p, fail)
            if (resolved.direction) classDir = resolved.direction
          } else if (!validateLayoutAttr(p, key)) {
            fail(p, 'div 需要静态 direction="row" 或 "column"（或在 <style> 中指定 flex-direction）', 'INVALID_DIRECTION')
          }
        }
        const finalDir = dir || classDir
        if (!finalDir) fail(node, 'div 需要静态 direction="row" 或 "column"（或在 <style> 中指定 flex-direction）', 'INVALID_DIRECTION')
        const { line, column } = node.loc.start
        visit(node, [...groups, { direction: finalDir, line, column }], inVirtualList)
        continue
      }
      if (allowedContainers.includes(node.tag) && ['surface', 'modal', 'virtual-list', 'slot'].includes(node.tag)) {
        const cAllowed = containerProps(node.tag)
        const cSpec = schema.containers[node.tag]
        const seenC = new Set()
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (!cAllowed.includes(key)) fail(p, node.tag + ' 可用属性 ' + cAllowed.join(', '), 'UNKNOWN_ATTRIBUTE')
          if (validateLayoutAttr(p, key, node.tag === 'surface')) { seenC.add(key); continue }
          if (key === 'id') {
            const val = p.value?.content
            if (!val?.trim() || ids.has(val)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
            ids.add(val)
          } else if (cSpec.attrs[key]?.enum) {
            if (p.type !== 6 || !cSpec.attrs[key].enum.includes(p.value?.content)) {
              fail(p, key + ' 仅支持 ' + cSpec.attrs[key].enum.join(' | '), 'INVALID_TOKEN')
            }
          } else if (key === 'v-if' || /^[:@]/.test(key)) {
            if (!p.exp?.content?.trim()) fail(p, key + ' 需要表达式', 'MISSING_BINDING')
          }
          seenC.add(key)
        }
        for (const [attr, attrSpec] of Object.entries(cSpec.attrs)) {
          if (attrSpec.required && !seenC.has(attr)) fail(node, '缺少 ' + attr, 'MISSING_BINDING')
        }
        const { line, column } = node.loc.start
        visit(node, [...groups, { direction: node.tag, line, column }], inVirtualList || node.tag === 'virtual-list')
        continue
      }
      if (isHub && node.tag === 'grid') {
        const [prop] = node.props
        if (node.props.length !== 1 || prop.type !== 6 || prop.name !== 'id' || !prop.value?.content?.trim()
            || ids.has(prop.value.content)) {
          fail(prop ?? node, 'grid 需要唯一的静态 id', 'INVALID_ID')
        }
        ids.add(prop.value.content)
        const { line, column } = node.loc.start
        visit(node, [...groups, { direction: 'grid', line, column }], inVirtualList)
        continue
      }
      if (!Object.hasOwn(props, node.tag)) fail(node, '可用标签 ' + Object.keys(props).join(', '), 'UNKNOWN_TAG')
      const id = node.props.find(p => p.type === 6 && p.name === 'id')?.value?.content ?? null
      locs.push({
        line: node.loc.start.line, column: node.loc.start.column,
        tag: node.tag, id, groups: groups.map(g => g.direction)
      })
      controls?.push({
        tag: node.tag, groups, id,
        line: node.loc.start.line, column: node.loc.start.column,
        attributes: node.props.map(p => p.type === 6 ? p.name : p.rawName)
      })
      const allowed = props[node.tag]
      const ctrlSpec = schema.controls[node.tag]
      const seen = new Set()
      for (const p of node.props) {
        const key = p.type === 6 ? p.name : p.rawName
        if (inVirtualList && key === 'v-for') { seen.add(key); continue }
        if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
        if (validateLayoutAttr(p, key)) { seen.add(key); continue }
        if (key === 'v-model') {
          if (!p.exp?.content.trim()) fail(p, 'v-model 需要 ref 名称', 'INVALID_MODEL')
          models.push({ prop: p, tag: node.tag, name: p.exp.content.trim() })
        }
        if (key === 'id') {
          const val = p.value?.content
          if (!val?.trim() || ids.has(val)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
          ids.add(val)
        }
        if (key === 'role' && !allowedRoles.includes(p.value?.content)) {
          fail(p, '仅支持 ' + allowedRoles.map(r => 'role="' + r + '"').join(' / '))
        }
        if (ctrlSpec.attrs[key]?.enum && key !== 'role') {
          if (p.type !== 6 || !ctrlSpec.attrs[key].enum.includes(p.value?.content)) {
            fail(p, '仅支持 ' + key + '="' + ctrlSpec.attrs[key].enum.join('" / "') + '"', 'INVALID_TOKEN')
          }
        }
        if (key === 'v-if' && !p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
        if (/^[:@]/.test(key) && !p.exp?.content.trim()) fail(p, key + ' 需要表达式')
        seen.add(key)
      }
      if (seen.has('v-model') && seen.has(':value')) {
        fail(node, 'v-model 与显式绑定不能混用', 'MODEL_CONFLICT')
      }
      if (seen.has('v-model') && (seen.has('@input') || seen.has('@change'))) {
        fail(node, 'v-model 与显式绑定不能混用', 'MODEL_CONFLICT')
      }
      for (const [key, attrSpec] of Object.entries(ctrlSpec.attrs)) {
        if (attrSpec.roots && !attrSpec.roots.includes(root.tag)) continue
        if (seen.has('v-model') && attrSpec.requiredWithoutModel) continue
        if ((attrSpec.required || attrSpec.requiredWithoutModel) && !seen.has(key)) {
          fail(node, '缺少 ' + key, 'MISSING_BINDING')
        }
      }
      if (node.children.some(child => child.type === 1) ||
          (!ctrlSpec.allowChildren && node.children.length)) fail(node, '控件不支持嵌套')
    }
  }
  visit(root, [])
  // Lower only validated attributes. Preserve the original AST locations for diagnostics.
  let target = d
  if (!d.scriptSetup) {
    // Vue's inline compiler needs a script block. Appending it preserves all source positions.
    text += '\n<script setup lang="ts">/* static surface */</script>'
    target = parse(text, parseOptions).descriptor
  }
  if (models.length) {
    const script = compileScript(target, { id: 'hiore' })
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
      const modelSpec = schema.controls[tag].model
      const expectedLit = modelSpec.type === 'string' ? 'StringLiteral'
        : modelSpec.type === 'boolean' ? 'BooleanLiteral' : 'NumericLiteral'
      if (['StringLiteral', 'BooleanLiteral', 'NumericLiteral', 'NullLiteral'].includes(initial)
          && initial !== expectedLit) {
        const msg = modelSpec.type === 'string' ? '输入框需要字符串 ref'
          : modelSpec.type === 'boolean' ? '开关或选择框需要布尔 ref' : '滑块需要数值 ref'
        fail(prop, msg, 'MODEL_TYPE')
      }
      const binding = ':value="' + name + '" @' + modelSpec.event + '="' + name + ' = $event"'
      text = text.slice(0, prop.loc.start.offset) + binding + text.slice(prop.loc.end.offset)
    }
    target = parse(text, parseOptions).descriptor
  }
  const result = compileScript(target, {
    id: 'hiore', inlineTemplate: true, isProd: true,
    templateOptions: { compilerOptions: templateOptions }
  })
  let js = stripTypeScriptTypes(result.content)
  const program = babel.parse(js, { sourceType: 'module' }).program
  for (const stmt of program.body.reverse()) {
    if (stmt.type === 'ImportDeclaration') {
      if (stmt.source.value !== 'vue' || stmt.specifiers.some(s => s.type !== 'ImportSpecifier')) {
        throw Error(file + ' 只支持 Vue 具名导入')
      }
      const names = stmt.specifiers.map(s => s.imported.name + ':' + s.local.name)
      js = js.slice(0, stmt.start) + 'const {' + names + '} = Vue;' + js.slice(stmt.end)
    } else if (stmt.type === 'ExportDefaultDeclaration') {
      const decl = js.slice(stmt.declaration.start, stmt.declaration.end)
      js = js.slice(0, stmt.start) + 'const __c = ' + decl
        + ';\n__c.__hioreFile = ' + JSON.stringify(file)
        + ';\n__c.__hioreLocs = ' + JSON.stringify(locs)
        + ';\nreturn __c;' + js.slice(stmt.end)
    }
  }
  return '(Vue => {\n' + js + '\n})'
}
async function main() {
  assert.equal(version, '3.5.22')
  if (mode === '--emit-dts') {
    const outPath = process.argv[3]
    if (!outPath) throw Error('expected output .d.ts path after --emit-dts')
    fs.mkdirSync(path.dirname(outPath), { recursive: true })
    fs.writeFileSync(outPath, emitDts(), 'utf8')
    console.log('Generated ' + outPath + ' from ' + schema.protocol)
    return
  }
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
    console.log(JSON.stringify({ protocol, ok: true, filename, vue: version, root: controls.root ?? 'form', theme: controls.theme, controls }))
    return
  }
  if (mode === '--check') {
    console.log(JSON.stringify({ ok: true, filename }))
    return
  }
  if (mode === '--preview' || mode === '--test') {
    // Only preview trusted local components. --check never evaluates user code.
    const Vue = require('@vue/runtime-core')
    const renderer = fs.readFileSync(path.join(exampleProbeDir, 'resources/hiore-probe/form.js'), 'utf8')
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
      for (const root of ['form', 'hub']) {
        const defaults = []
        compile(fixture.replaceAll('form', root).replace('BODY', '<label>Ore</label>'), defaults)
        assert.equal(defaults.theme, 'ore')
      }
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
      assert.equal(app.file, filename)
      assert.equal(app.locations.length, fields.length)
      for (let i = 0; i < controls.length; i++) {
        assert.equal(app.locations[i].tag, controls[i].tag)
        assert.equal(app.locations[i].id, controls[i].id)
        assert.equal(app.locations[i].line, controls[i].line)
        assert.equal(app.locations[i].column, controls[i].column)
      }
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

      // Verify hiore-schema.json single source and --emit-dts output.
      const dts = emitDts()
      assert.ok(dts.includes('export type HiOreTheme = "ore" | "modern" | "soft";'))
      for (const tag of Object.keys(schema.controls)) {
        assert.ok(dts.includes(JSON.stringify(tag) + ':'), 'missing d.ts entry for ' + tag)
      }

      // Verify ModHub.vue incremental keyed card reuse, filter tabs, search, empty state and unmount.
      const hubPath = path.join(exampleProbeDir, 'ModHub.vue')
      const hubSource = fs.readFileSync(hubPath, 'utf8')
      const hubControls = []
      const hubJs = compile(hubSource, hubControls, hubPath)
      assert.doesNotMatch(hubJs, /resolveComponent:/)
      assert.equal(hubControls.root, 'hub')
      const hubRenderer = fs.readFileSync(path.join(exampleProbeDir, 'resources/hiore-probe/hub.js'), 'utf8')
      const mountHub = Function('return ' + hubRenderer)()
      let mods = [
        { id: 'alpha-toolkit', name: 'Alpha Toolkit', detail: '打开界面 >', favorite: false, canOpen: true },
        { id: 'beta-workbench', name: 'Beta Workbench', detail: '打开界面 >', favorite: false, canOpen: true },
        { id: 'hiore-official-example', name: 'HiOre Example', detail: '打开界面 >', favorite: false, canOpen: true },
        { id: 'zeta-no-entry', name: 'Zeta No Entry', detail: '未提供入口', favorite: false, canOpen: false }
      ]
      const records = new Map()
      const children = new Map([[0, []]])
      let createdCards = 0
      let removedCards = 0
      let movedCards = 0
      let opened = ''
      let closed = false
      const bridge = {
        createNode(nid, tag) {
          records.set(nid, { nid, tag, props: {}, text: '', parent: -1 })
          children.set(nid, [])
          if (tag === 'tool-card') createdCards++
        },
        setText(nid, text) { records.get(nid).text = text },
        setProp(nid, key, value) { records.get(nid).props[key] = value },
        insertNode(nid, parentId, anchorId) {
          const node = records.get(nid)
          if (node.parent >= 0) {
            const old = children.get(node.parent)
            const oldIdx = old.indexOf(nid)
            if (oldIdx >= 0) old.splice(oldIdx, 1)
            if (node.tag === 'tool-card') movedCards++
          }
          node.parent = parentId
          const list = children.get(parentId)
          const idx = anchorId >= 0 ? list.indexOf(anchorId) : -1
          list.splice(idx >= 0 ? idx : list.length, 0, nid)
        },
        removeNode(nid) {
          const node = records.get(nid)
          if (node && node.tag === 'tool-card') removedCards++
          if (node && node.parent >= 0) {
            const list = children.get(node.parent)
            const idx = list.indexOf(nid)
            if (idx >= 0) list.splice(idx, 1)
          }
          records.delete(nid)
        }
      }
      const host = {
        toggleFavorite(id) {
          mods = mods.map(m => m.id === id ? { ...m, favorite: !m.favorite } : m)
            .sort((a, b) => Number(b.favorite) - Number(a.favorite) || a.name.localeCompare(b.name))
          return JSON.stringify(mods)
        },
        openMod(id) {
          const target = mods.find(m => m.id === id)
          if (!target?.canOpen) return false
          opened = id
          return true
        },
        closeHub() { closed = true }
      }
      const hubApp = mountHub(Vue, Function('return ' + hubJs)(), { initialJson: JSON.stringify(mods), host }, bridge)
      assert.equal(hubApp.file, hubPath)
      try {
        const find = pred => [...records.values()].find(pred)
        const grid = find(n => n.tag === 'grid')
        const tabs = find(n => n.tag === 'tabs')
        const search = find(n => n.tag === 'input')
        assert.ok(grid && tabs && search)
        assert.equal(createdCards, 4)
        const zeta = [...records.values()].find(n => n.tag === 'tool-card' && n.props.id === 'zeta-no-entry')
        assert.ok(zeta)
        assert.equal(zeta.props.pinned, false)
        hubApp.emit(zeta.nid, 'onToggle')
        await Vue.nextTick()
        assert.equal(createdCards, 4, 'pinning must reuse existing tool-card')
        assert.equal(removedCards, 0, 'pinning must not remove tool-card')
        assert.ok(movedCards >= 1, 'pinning must move tool-card to top')
        assert.equal(children.get(grid.nid)[0], zeta.nid)
        assert.equal(records.get(zeta.nid).props.pinned, true)
        hubApp.emit(tabs.nid, 'onSelect', 1)
        await Vue.nextTick()
        assert.deepEqual(children.get(grid.nid).map(id => records.get(id).props.id), ['zeta-no-entry'])
        hubApp.emit(tabs.nid, 'onSelect', 2)
        await Vue.nextTick()
        assert.deepEqual(children.get(grid.nid).map(id => records.get(id).props.id),
          ['alpha-toolkit', 'beta-workbench', 'hiore-official-example'])
        hubApp.emit(tabs.nid, 'onSelect', 0)
        await Vue.nextTick()
        hubApp.emit(search.nid, 'onInput', 'alpha')
        await Vue.nextTick()
        assert.deepEqual(children.get(grid.nid).map(id => records.get(id).props.id), ['alpha-toolkit'])
        hubApp.emit(search.nid, 'onInput', 'zzz-no-match')
        await Vue.nextTick()
        const emptyLabel = children.get(grid.nid).map(id => records.get(id)).find(n => n.tag === 'label')
        assert.equal(emptyLabel?.text, '没有匹配的模组')
        hubApp.emit(search.nid, 'onInput', '')
        await Vue.nextTick()
        assert.equal(children.get(grid.nid).filter(id => records.get(id).tag === 'tool-card').length, 4)
        const example = [...records.values()].find(n => n.tag === 'tool-card' && n.props.id === 'hiore-official-example')
        hubApp.emit(example.nid, 'onOpen')
        await Vue.nextTick()
        assert.equal(opened, 'hiore-official-example')
        const closeBtn = find(n => n.tag === 'button')
        hubApp.emit(closeBtn.nid, 'onClick')
        assert.equal(closed, true)
      } finally {
        hubApp.close()
      }

      // Verify restricted <style scoped> CSS subset and exact line-numbered diagnostics.
      const styledSfc = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template>
  <form theme="modern">
    <div class="box">
      <input id="s" v-model="v" />
    </div>
  </form>
</template>
<style scoped>
.box {
  display: flex;
  flex-direction: row;
  gap: var(--space-sm);
  padding: var(--space-md);
}
</style>`
      const styledControls = []
      compile(styledSfc, styledControls, 'styled.vue')
      assert.equal(styledControls.theme, 'modern')

      const badPx = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template><form><div class="b"><input v-model="v" /></div></form></template>
<style scoped>
.b {
  flex-direction: row;
  padding: 12px;
}
</style>`
      assert.throws(() => compile(badPx, null, 'bad-px.vue'), err => err.code === 'CSS_HARDCODED_VALUE' && err.loc?.line === 9)

      const badColor = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template><form><div class="b"><input v-model="v" /></div></form></template>
<style scoped>
.b {
  flex-direction: row;
  color: #fff;
}
</style>`
      assert.throws(() => compile(badColor, null, 'bad-color.vue'), err => err.code === 'CSS_FORBIDDEN_COLOR' && err.loc?.line === 9)

      const badProp = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template><form><div class="b"><input v-model="v" /></div></form></template>
<style scoped>
.b {
  flex-direction: row;
  float: left;
}
</style>`
      assert.throws(() => compile(badProp, null, 'bad-prop.vue'), err => err.code === 'CSS_UNSUPPORTED_PROPERTY' && err.loc?.line === 9)

      const badSel = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template><form><div direction="row"><input v-model="v" /></div></form></template>
<style scoped>
#bad {
  gap: var(--space-sm);
}
</style>`
      assert.throws(() => compile(badSel, null, 'bad-sel.vue'), err => err.code === 'CSS_UNSUPPORTED_SELECTOR' && err.loc?.line === 7)

      const unknownCls = `<script setup lang="ts">
import { ref } from 'vue'
const v = ref('')
</script>
<template><form><div direction="row" class="missing"><input v-model="v" /></div></form></template>`
      assert.throws(() => compile(unknownCls, null, 'unknown-cls.vue'), { code: 'UNKNOWN_CSS_CLASS' })

      const panel = `<template><surface class="panel"><label role="title">载具展厅</label></surface></template>
<style scoped>.panel { background: var(--material-glass); border-radius: var(--radius-lg);
  border: var(--border-glass); box-shadow: var(--shadow-floating); }</style>`
      compile(panel, null, 'Glass.vue')
      assert.throws(() => compile(panel.replace('<label ', '<label class="panel" ')), { code: 'CSS_PANEL_TARGET' })
      assert.throws(() => compile(panel.replace('--shadow-floating', '--border-glass')), { code: 'CSS_INVALID_VALUE' })

      // Verify game widgets compile and appear in emitted .d.ts
      assert.ok(dts.includes('export type ItemHandle ='))
      assert.ok(dts.includes('export type FluidHandle ='))
      assert.ok(dts.includes('export type EntityHandle ='))
      assert.ok(dts.includes('export type ModelHandle ='))
      for (const gtag of ['item-slot', 'item-grid', 'fluid-slot', 'entity-preview', 'model-preview']) {
        assert.ok(dts.includes(JSON.stringify(gtag) + ':'), 'missing d.ts entry for ' + gtag)
      }
      const gameSfc = `<script setup lang="ts">
interface Props {
  item: ItemHandle
  items: ItemHandle[]
  fluid: FluidHandle
  entity: EntityHandle
  model: ModelHandle
  level: Float
}
const props = defineProps<Props>()
</script>
<template>
  <form theme="ore">
    <div direction="row" gap="sm">
      <item-slot id="slot1" slot-style="large" :item="props.item" :show-single="true" />
      <item-grid id="grid1" columns="3" slot-style="standard" :items="props.items" />
      <fluid-slot id="tank1" :fluid="props.fluid" :level="props.level" />
      <entity-preview id="ent1" :entity="props.entity" :yaw="30" :pitch="10" />
      <model-preview id="mdl1" mode="auto" :model="props.model" :zoom="1.2" :orthographic="false" />
    </div>
  </form>
</template>`
      const gameControls = []
      compile(gameSfc, gameControls, 'game.vue')
      assert.equal(gameControls.length, 5)
    } finally {
      app.close()
    }
    return
  }
  if (!mode?.endsWith('.js')) throw Error('expected --check, --preview, --test or output.js')
  fs.mkdirSync(path.dirname(mode), { recursive: true })
  fs.writeFileSync(mode, js)
  console.log(path.basename(filename) + ' compiled with Vue ' + version)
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
