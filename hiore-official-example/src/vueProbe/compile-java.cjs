const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { parse, parseCache, version } = require('@vue/compiler-sfc')
const babel = require('@babel/parser')

const schema = JSON.parse(fs.readFileSync(path.join(__dirname, 'hiore-schema.json'), 'utf8'))
const validThemes = schema.themes
const formRoles = schema.roots.form.roles
const formProps = Object.fromEntries(
  schema.roots.form.controls.map(tag => [
    tag,
    Object.entries(schema.controls[tag].attrs)
      .filter(([, spec]) => !spec.roots || spec.roots.includes('form'))
      .map(([name]) => name)
  ])
)

function javaString(value) {
  let out = '"'
  for (let i = 0; i < value.length; i++) {
    const ch = value[i]
    const code = value.charCodeAt(i)
    if (ch === '\\') out += '\\\\'
    else if (ch === '"') out += '\\"'
    else if (ch === '\n') out += '\\n'
    else if (ch === '\r') out += '\\r'
    else if (ch === '\t') out += '\\t'
    else if (code < 0x20) out += '\\u' + code.toString(16).padStart(4, '0')
    else out += ch
  }
  return out + '"'
}

function themeExpr(theme) {
  switch (theme) {
    case 'ore': return 'OreTokens.DARK'
    case 'modern': return 'OreTokens.MODERN'
    case 'soft': return 'OreTokens.SOFT'
    default: throw Error('Unknown theme: ' + theme)
  }
}

function javaTypeOf(kind) {
  if (kind === 'string') return 'String'
  if (kind === 'boolean') return 'boolean'
  if (kind === 'int') return 'int'
  if (kind === 'double') return 'double'
  throw Error('Unsupported inferred type: ' + kind)
}

function parseExpr(code, file, lineOffset = 0, colOffset = 0) {
  try {
    return babel.parseExpression(code, { plugins: ['typescript'] })
  } catch (err) {
    const line = (err.loc?.line ?? 1) + lineOffset
    const column = (err.loc?.column ?? 0) + 1 + colOffset
    throw Object.assign(Error(file + ':' + line + ':' + column + ' ' + err.message), {
      code: 'SYNTAX_ERROR',
      loc: { line, column }
    })
  }
}

function compileToJava(text, file, pkgName, className) {
  parseCache.clear()
  const { descriptor: d, errors } = parse(text, { filename: file })
  if (errors.length) throw errors[0]

  function fail(node, message, code = 'TEMPLATE') {
    const line = node?.loc?.start?.line ?? 1
    const column = node?.loc?.start?.column ?? 1
    throw Object.assign(Error(file + ':' + line + ':' + column + ' ' + message), {
      code,
      loc: { line, column }
    })
  }

  if (d.styles.length) fail(d.styles[0], 'CSS 尚未接入，请使用内置主题')
  if (!d.template || !d.scriptSetup || d.script || d.scriptSetup.lang !== 'ts') {
    throw Object.assign(Error(file + ' 需要 template 和 script setup lang="ts"'), { code: 'TEMPLATE' })
  }

  const roots = d.template.ast.children.filter(node => node.type !== 3)
  if (roots.length !== 1 || roots[0].tag !== 'form') {
    fail(d.template, 'AOT 原型当前仅支持单个 form 根节点', 'UNSUPPORTED_ROOT')
  }
  const root = roots[0]
  let theme = schema.defaultTheme
  for (const p of root.props) {
    if (p.type !== 6 || p.name !== 'theme' || !validThemes.includes(p.value?.content)) {
      fail(p, 'form 仅支持静态 theme=' + validThemes.map(t => '"' + t + '"').join('、'), 'INVALID_THEME')
    }
    theme = p.value.content
  }

  const scriptStartLine = d.scriptSetup.loc.start.line - 1
  const program = babel.parse(d.scriptSetup.content, {
    sourceType: 'module',
    plugins: ['typescript']
  }).program

  const vueImports = new Map()
  const refs = new Map()
  const computeds = new Map()
  const functions = []

  function transpileExpr(node, scopeTypes) {
    if (!node) fail(node, '空表达式', 'UNSUPPORTED_SYNTAX')
    switch (node.type) {
      case 'StringLiteral':
        return { code: javaString(node.value), type: 'string' }
      case 'BooleanLiteral':
        return { code: node.value ? 'true' : 'false', type: 'boolean' }
      case 'NumericLiteral':
        return Number.isInteger(node.value)
          ? { code: String(node.value), type: 'int' }
          : { code: String(node.value) + 'd', type: 'double' }
      case 'ParenthesizedExpression':
        return transpileExpr(node.expression, scopeTypes)
      case 'Identifier': {
        if (scopeTypes && scopeTypes.has(node.name)) {
          return { code: node.name, type: scopeTypes.get(node.name) }
        }
        if (refs.has(node.name)) {
          return { code: 'this.' + node.name, type: refs.get(node.name).type }
        }
        if (computeds.has(node.name)) {
          return { code: 'this.' + node.name + '()', type: computeds.get(node.name).type }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '未知标识符: ' + node.name, 'UNSUPPORTED_SYNTAX')
      }
      case 'MemberExpression': {
        if (!node.computed && node.property.type === 'Identifier') {
          if (node.property.name === 'value' && node.object.type === 'Identifier') {
            const name = node.object.name
            if (refs.has(name)) return { code: 'this.' + name, type: refs.get(name).type }
            if (computeds.has(name)) return { code: 'this.' + name + '()', type: computeds.get(name).type }
          }
          if (node.property.name === 'length') {
            const obj = transpileExpr(node.object, scopeTypes)
            if (obj.type === 'string') return { code: obj.code + '.length()', type: 'int' }
          }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的成员访问', 'UNSUPPORTED_SYNTAX')
      }
      case 'CallExpression': {
        if (node.callee.type === 'MemberExpression' && !node.callee.computed
            && node.callee.property.type === 'Identifier') {
          const method = node.callee.property.name
          const recv = transpileExpr(node.callee.object, scopeTypes)
          if (recv.type === 'string' && method === 'trim' && node.arguments.length === 0) {
            return { code: recv.code + '.trim()', type: 'string' }
          }
          if (recv.type === 'string' && method === 'toLowerCase' && node.arguments.length === 0) {
            return { code: recv.code + '.toLowerCase(Locale.ROOT)', type: 'string' }
          }
          if (recv.type === 'string' && method === 'includes' && node.arguments.length === 1) {
            const arg = transpileExpr(node.arguments[0], scopeTypes)
            return { code: recv.code + '.contains(' + arg.code + ')', type: 'boolean' }
          }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的函数调用', 'UNSUPPORTED_SYNTAX')
      }
      case 'UnaryExpression': {
        if (node.operator === '!') {
          const arg = transpileExpr(node.argument, scopeTypes)
          if (arg.type === 'string') return { code: arg.code + '.isEmpty()', type: 'boolean' }
          if (arg.type === 'boolean') return { code: '!' + arg.code, type: 'boolean' }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的一元运算符: ' + node.operator, 'UNSUPPORTED_SYNTAX')
      }
      case 'LogicalExpression': {
        const left = transpileExpr(node.left, scopeTypes)
        const right = transpileExpr(node.right, scopeTypes)
        if (node.operator === '||' && left.type === 'string' && right.type === 'string') {
          return { code: '__or(' + left.code + ', ' + right.code + ')', type: 'string' }
        }
        if (node.operator === '||' || node.operator === '&&') {
          return { code: '(' + left.code + ' ' + node.operator + ' ' + right.code + ')', type: 'boolean' }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的逻辑运算符: ' + node.operator, 'UNSUPPORTED_SYNTAX')
      }
      case 'BinaryExpression': {
        const left = transpileExpr(node.left, scopeTypes)
        const right = transpileExpr(node.right, scopeTypes)
        if (node.operator === '+') {
          const type = left.type === 'string' || right.type === 'string' ? 'string'
            : left.type === 'double' || right.type === 'double' ? 'double' : 'int'
          return { code: '(' + left.code + ' + ' + right.code + ')', type }
        }
        if (node.operator === '===' || node.operator === '==') {
          return left.type === 'string' || right.type === 'string'
            ? { code: 'Objects.equals(' + left.code + ', ' + right.code + ')', type: 'boolean' }
            : { code: '(' + left.code + ' == ' + right.code + ')', type: 'boolean' }
        }
        if (node.operator === '!==' || node.operator === '!=') {
          return left.type === 'string' || right.type === 'string'
            ? { code: '!Objects.equals(' + left.code + ', ' + right.code + ')', type: 'boolean' }
            : { code: '(' + left.code + ' != ' + right.code + ')', type: 'boolean' }
        }
        if (['<', '<=', '>', '>='].includes(node.operator)) {
          return { code: '(' + left.code + ' ' + node.operator + ' ' + right.code + ')', type: 'boolean' }
        }
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的二元运算符: ' + node.operator, 'UNSUPPORTED_SYNTAX')
      }
      case 'ConditionalExpression': {
        const test = transpileExpr(node.test, scopeTypes)
        const condCode = test.type === 'string' ? '!' + test.code + '.isEmpty()' : test.code
        const yes = transpileExpr(node.consequent, scopeTypes)
        const no = transpileExpr(node.alternate, scopeTypes)
        return { code: '(' + condCode + ' ? ' + yes.code + ' : ' + no.code + ')', type: yes.type }
      }
      default:
        fail({ loc: { start: { line: (node.loc?.start?.line ?? 1) + scriptStartLine, column: (node.loc?.start?.column ?? 0) + 1 } } },
          '不支持的表达式语法: ' + node.type, 'UNSUPPORTED_SYNTAX')
    }
  }

  for (const stmt of program.body) {
    if (stmt.type === 'ImportDeclaration') {
      if (stmt.source.value !== 'vue' || stmt.specifiers.some(s => s.type !== 'ImportSpecifier')) {
        fail({ loc: { start: { line: stmt.loc.start.line + scriptStartLine, column: stmt.loc.start.column + 1 } } },
          '只支持 Vue 具名导入', 'UNSUPPORTED_SYNTAX')
      }
      for (const spec of stmt.specifiers) {
        vueImports.set(spec.local.name, spec.imported.name)
      }
    } else if (stmt.type === 'VariableDeclaration' && stmt.kind === 'const') {
      for (const decl of stmt.declarations) {
        if (decl.id.type !== 'Identifier' || decl.init?.type !== 'CallExpression'
            || decl.init.callee.type !== 'Identifier') {
          fail({ loc: { start: { line: decl.loc.start.line + scriptStartLine, column: decl.loc.start.column + 1 } } },
            '只支持 const x = ref(...) / computed(...)', 'UNSUPPORTED_SYNTAX')
        }
        const fn = vueImports.get(decl.init.callee.name)
        if (fn === 'ref') {
          const arg = decl.init.arguments[0]
          const lowered = transpileExpr(arg)
          refs.set(decl.id.name, { type: lowered.type, initCode: lowered.code })
        } else if (fn === 'computed') {
          const arg = decl.init.arguments[0]
          if (!arg || arg.type !== 'ArrowFunctionExpression' || arg.params.length !== 0
              || arg.body.type === 'BlockStatement') {
            fail({ loc: { start: { line: decl.loc.start.line + scriptStartLine, column: decl.loc.start.column + 1 } } },
              'computed 当前仅支持无参单表达式箭头函数', 'UNSUPPORTED_SYNTAX')
          }
          computeds.set(decl.id.name, { type: 'string', bodyNode: arg.body })
        } else {
          fail({ loc: { start: { line: decl.loc.start.line + scriptStartLine, column: decl.loc.start.column + 1 } } },
            '不支持的初始化调用: ' + decl.init.callee.name, 'UNSUPPORTED_SYNTAX')
        }
      }
    } else if (stmt.type === 'FunctionDeclaration' && stmt.id?.type === 'Identifier') {
      functions.push({ name: stmt.id.name, bodyNode: stmt.body })
    } else {
      fail({ loc: { start: { line: stmt.loc.start.line + scriptStartLine, column: stmt.loc.start.column + 1 } } },
        '不支持的顶层语句: ' + stmt.type, 'UNSUPPORTED_SYNTAX')
    }
  }

  for (const [, comp] of computeds) {
    const res = transpileExpr(comp.bodyNode)
    comp.type = res.type
    comp.code = res.code
  }

  const methodCodes = []
  for (const fn of functions) {
    const stmts = []
    for (const s of fn.bodyNode.body) {
      if (s.type === 'ExpressionStatement' && s.expression.type === 'AssignmentExpression'
          && s.expression.operator === '=') {
        const left = s.expression.left
        if (left.type === 'MemberExpression' && !left.computed && left.property.type === 'Identifier'
            && left.property.name === 'value' && left.object.type === 'Identifier' && refs.has(left.object.name)) {
          const rhs = transpileExpr(s.expression.right)
          stmts.push('        this.' + left.object.name + ' = ' + rhs.code + ';')
          continue
        }
      }
      fail({ loc: { start: { line: s.loc.start.line + scriptStartLine, column: s.loc.start.column + 1 } } },
        '函数体当前仅支持 ref.value 赋值语句', 'UNSUPPORTED_SYNTAX')
    }
    stmts.push('        syncBindings();')
    methodCodes.push('    private void ' + fn.name + '() {\n' + stmts.join('\n') + '\n    }')
  }

  const ids = new Set()
  const controls = []
  let nextSlot = 0

  function extractTextExpr(node) {
    const parts = []
    let dynamic = false
    for (const child of node.children) {
      if (child.type === 2) {
        const condensed = child.content.replace(/[\r\n\t]+/g, ' ').replace(/ {2,}/g, ' ')
        if (condensed.length > 0) parts.push({ kind: 'lit', value: condensed })
      } else if (child.type === 5) {
        dynamic = true
        const exprAst = parseExpr(child.content.content.trim(), file, child.loc.start.line - 1, child.loc.start.column - 1)
        const lowered = transpileExpr(exprAst)
        parts.push({ kind: 'expr', code: lowered.code, type: lowered.type })
      }
    }
    if (!parts.length) return { code: '""', dynamic: false }
    const joined = parts.map(p => p.kind === 'lit' ? javaString(p.value) : p.code).join(' + ')
    return { code: parts.length === 1 ? joined : '(' + joined + ')', dynamic }
  }

  function visit(parent, groups) {
    if (!parent.children.some(n => n.type === 1)) fail(parent, '容器至少需要一个控件', 'EMPTY_GROUP')
    const out = []
    for (const node of parent.children) {
      if (node.type === 3) continue
      if (node.tag === 'div') {
        const [prop] = node.props
        if (node.props.length !== 1 || prop.type !== 6 || prop.name !== 'direction'
            || !['row', 'column'].includes(prop.value?.content)) {
          fail(prop ?? node, 'div 需要静态 direction="row" 或 "column"', 'INVALID_DIRECTION')
        }
        const direction = prop.value.content
        const children = visit(node, [...groups, direction])
        out.push({ kind: 'div', direction, children })
        continue
      }
      if (!Object.hasOwn(formProps, node.tag)) {
        fail(node, '可用标签 ' + Object.keys(formProps).join(', '), 'UNKNOWN_TAG')
      }
      const allowed = formProps[node.tag]
      const seen = new Set()
      let id = null
      let role = null
      let variant = null
      let modelRef = null
      let disabledExpr = null
      let actionName = null
      for (const p of node.props) {
        const key = p.type === 6 ? p.name : p.rawName
        if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
        if (key === 'id') {
          id = p.value?.content ?? ''
          if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
          ids.add(id)
        } else if (key === 'role') {
          if (!formRoles.includes(p.value?.content)) fail(p, '仅支持 ' + formRoles.map(r => 'role="' + r + '"').join(' / '))
          role = p.value.content
        } else if (key === 'variant') {
          if (p.value?.content !== 'primary') fail(p, '仅支持 variant="primary"')
          variant = p.value.content
        } else if (key === 'v-model') {
          const name = p.exp?.content.trim()
          if (!name || !refs.has(name)) fail(p, 'v-model 需要直接声明的 const 变量并用 Vue ref 初始化', 'INVALID_MODEL')
          const expected = schema.controls[node.tag].model.type
          if (refs.get(name).type !== expected) {
            fail(p, node.tag === 'input' ? '输入框需要字符串 ref' : '开关需要布尔 ref', 'MODEL_TYPE')
          }
          modelRef = name
        } else if (key === ':value') {
          if (!p.exp?.content.trim()) fail(p, ':value 需要表达式')
        } else if (key === ':disabled') {
          if (!p.exp?.content.trim()) fail(p, ':disabled 需要表达式')
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          disabledExpr = transpileExpr(ast)
        } else if (key === '@click') {
          const handler = p.exp?.content.trim()
          if (!handler) fail(p, '@click 需要表达式')
          if (!functions.some(f => f.name === handler)) {
            fail(p, 'AOT @click 当前仅支持具名函数: ' + handler, 'UNSUPPORTED_SYNTAX')
          }
          actionName = handler
        } else if ((key === '@input' || key === '@change') && !p.exp?.content.trim()) {
          fail(p, key + ' 需要表达式')
        }
        seen.add(key)
      }
      if (seen.has('v-model') && seen.size > 1 + Number(seen.has('id'))) {
        fail(node, 'v-model 与显式绑定不能混用', 'MODEL_CONFLICT')
      }
      for (const key of allowed) {
        if (seen.has('v-model')) break
        if (key !== ':disabled' && /^[:@]/.test(key) && !seen.has(key)) fail(node, '缺少 ' + key, 'MISSING_BINDING')
      }
      if (node.children.some(child => child.type === 1)
          || (['input', 'toggle'].includes(node.tag) && node.children.length)) {
        fail(node, '控件不支持嵌套')
      }

      const slot = nextSlot++
      const textInfo = (node.tag === 'label' || node.tag === 'button')
        ? extractTextExpr(node) : { code: '""', dynamic: false }
      const item = {
        slot,
        tag: node.tag,
        id,
        role,
        variant,
        modelRef,
        disabledExpr,
        actionName,
        textCode: textInfo.code,
        textDynamic: textInfo.dynamic,
        line: node.loc.start.line,
        column: node.loc.start.column,
        path: ['form', ...groups, node.tag + '#' + (id ?? slot)].join(' > ')
      }
      controls.push(item)
      out.push({ kind: 'control', item })
    }
    return out
  }

  const layoutTree = visit(root, [])

  const lines = []
  lines.push('package ' + pkgName + ';')
  lines.push('')
  lines.push('import dev.hiore.components.ComponentContext;')
  lines.push('import dev.hiore.components.ComponentTree;')
  lines.push('import dev.hiore.components.ControlSize;')
  lines.push('import dev.hiore.components.IWidgetFactory;')
  lines.push('import dev.hiore.components.InputValidation;')
  lines.push('import dev.hiore.components.LabelOverflow;')
  lines.push('import dev.hiore.components.LiteralText;')
  lines.push('import dev.hiore.components.OreButton;')
  lines.push('import dev.hiore.components.OreLabel;')
  lines.push('import dev.hiore.components.OreTextField;')
  lines.push('import dev.hiore.components.OreToggle;')
  lines.push('import dev.hiore.components.OreWidget;')
  lines.push('import dev.hiore.components.layout.OreLayoutGroup;')
  lines.push('import dev.hiore.components.scene.SceneModel;')
  lines.push('import dev.hiore.layout.LayoutStyle;')
  lines.push('import dev.hiore.theme.ButtonVariant;')
  lines.push('import dev.hiore.theme.OreTheme;')
  lines.push('import dev.hiore.theme.OreTokens;')
  lines.push('import dev.hiore.theme.SizeToken;')
  lines.push('import dev.hiore.theme.Space;')
  lines.push('import dev.hiore.theme.TypeRole;')
  lines.push('import java.util.ArrayList;')
  lines.push('import java.util.IdentityHashMap;')
  lines.push('import java.util.List;')
  lines.push('import java.util.Locale;')
  lines.push('import java.util.Map;')
  lines.push('import java.util.Objects;')
  lines.push('')
  lines.push('/** Generated by HiOre AOT compiler (compile-java.cjs) from ' + path.basename(file) + '. */')
  lines.push('public final class ' + className + ' {')
  lines.push('    public record SourceMeta(String file, int line, int column, String tag, String id, String path) {')
  lines.push('    }')
  lines.push('')
  lines.push('    private static final String SOURCE_FILE = ' + javaString(file) + ';')
  lines.push('    private static final int INPUT_MAX_LENGTH = 64;')
  lines.push('')
  for (const [name, spec] of refs) {
    lines.push('    private ' + javaTypeOf(spec.type) + ' ' + name + ' = ' + spec.initCode + ';')
  }
  lines.push('    private ComponentContext context;')
  lines.push('    private ComponentTree activeTree;')
  for (const c of controls) {
    const cls = c.tag === 'label' ? 'OreLabel'
      : c.tag === 'input' ? 'OreTextField'
      : c.tag === 'toggle' ? 'OreToggle' : 'OreButton'
    lines.push('    private ' + cls + ' w' + c.slot + ';')
    if (c.tag === 'label' || c.tag === 'button' || c.tag === 'input') {
      lines.push('    private String lastText' + c.slot + ' = "";')
    }
  }
  lines.push('    private final List<OreWidget> widgets = new ArrayList<>(' + controls.length + ');')
  lines.push('    private final Map<OreWidget, SourceMeta> meta = new IdentityHashMap<>();')
  lines.push('    private final Map<OreWidget, String> rawTexts = new IdentityHashMap<>();')
  lines.push('    private final Map<OreWidget, TypeRole> roles = new IdentityHashMap<>();')
  lines.push('')
  lines.push('    public OreTheme theme() {')
  lines.push('        return ' + themeExpr(theme) + ';')
  lines.push('    }')
  lines.push('')
  lines.push('    public String sourceFile() {')
  lines.push('        return SOURCE_FILE;')
  lines.push('    }')
  lines.push('')
  for (const [name, comp] of computeds) {
    lines.push('    private ' + javaTypeOf(comp.type) + ' ' + name + '() {')
    lines.push('        return ' + comp.code + ';')
    lines.push('    }')
    lines.push('')
  }
  for (const code of methodCodes) {
    lines.push(code)
    lines.push('')
  }
  lines.push('    private static String __or(String a, String b) {')
  lines.push('        return a == null || a.isEmpty() ? b : a;')
  lines.push('    }')
  lines.push('')
  lines.push('    public SceneModel scene() {')
  lines.push('        List<IWidgetFactory<? extends OreWidget>> entries = new ArrayList<>(' + layoutTree.length + ');')
  for (const node of layoutTree) {
    lines.push('        entries.add(ctx -> {')
    lines.push('            this.context = ctx;')
    lines.push('            return ' + emitNodeExpr(node, false) + ';')
    lines.push('        });')
  }
  lines.push('        return new SceneModel(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH,')
  lines.push('                theme(), Space.MD, Space.SM, entries);')
  lines.push('    }')
  lines.push('')

  function emitNodeExpr(node, inRow) {
    if (node.kind === 'div') {
      return 'buildGroup' + (node.direction === 'row' ? 'Row' : 'Column')
        + '(ctx, ' + inRow + ', List.of('
        + node.children.map(ch => emitNodeExpr(ch, node.direction === 'row')).join(', ')
        + '))'
    }
    const c = node.item
    return 'buildControl' + c.slot + '(ctx, ' + inRow + ')'
  }

  lines.push('    private OreLayoutGroup buildGroupRow(ComponentContext ctx, boolean inRow, List<OreWidget> children) {')
  lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);')
  lines.push('        if (inRow) group.style().flexGrow(1);')
  lines.push('        for (OreWidget child : children) group.addChild(child);')
  lines.push('        return group;')
  lines.push('    }')
  lines.push('')
  lines.push('    private OreLayoutGroup buildGroupColumn(ComponentContext ctx, boolean inRow, List<OreWidget> children) {')
  lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM);')
  lines.push('        if (inRow) group.style().flexGrow(1);')
  lines.push('        for (OreWidget child : children) group.addChild(child);')
  lines.push('        return group;')
  lines.push('    }')
  lines.push('')

  for (const c of controls) {
    const idLit = c.id === null ? '""' : javaString(c.id)
    const metaExpr = 'new SourceMeta(SOURCE_FILE, ' + c.line + ', ' + c.column + ', '
      + javaString(c.tag) + ', ' + idLit + ', ' + javaString(c.path) + ')'
    lines.push('    private OreWidget buildControl' + c.slot + '(ComponentContext ctx, boolean inRow) {')
    if (c.tag === 'label') {
      const roleExpr = c.role === 'title' ? 'TypeRole.TITLE' : 'TypeRole.BODY'
      lines.push('        String initText = ' + c.textCode + ';')
      lines.push('        this.lastText' + c.slot + ' = initText;')
      lines.push('        int width = Math.max(SizeToken.MODAL_OK_W.value(),')
      lines.push('                SizeToken.TABVIEW_DEFAULT_WIDTH.value() - Space.MD.value() * 2);')
      lines.push('        this.w' + c.slot + ' = new OreLabel(ctx, new LiteralText(initText), ' + roleExpr
        + ', LabelOverflow.ELLIPSIS, width);')
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.rawTexts.put(this.w' + c.slot + ', initText);')
      lines.push('        this.roles.put(this.w' + c.slot + ', ' + roleExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'input') {
      lines.push('        this.lastText' + c.slot + ' = this.' + c.modelRef + ';')
      lines.push('        this.w' + c.slot + ' = new OreTextField(ctx, InputValidation.TEXT, INPUT_MAX_LENGTH);')
      lines.push('        this.w' + c.slot + '.setText(this.' + c.modelRef + ');')
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'toggle') {
      lines.push('        this.w' + c.slot + ' = new OreToggle(ctx);')
      lines.push('        this.w' + c.slot + '.setOn(this.' + c.modelRef + ');')
      lines.push('        this.w' + c.slot + '.setOnChanged(on -> {')
      lines.push('            this.' + c.modelRef + ' = on;')
      lines.push('            syncBindings();')
      lines.push('        });')
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'button') {
      const variantExpr = c.variant === 'primary' ? 'ButtonVariant.PRIMARY' : 'ButtonVariant.SECONDARY'
      lines.push('        String initText = ' + c.textCode + ';')
      lines.push('        this.lastText' + c.slot + ' = initText;')
      lines.push('        this.w' + c.slot + ' = new OreButton(ctx, ' + variantExpr
        + ', ControlSize.MD, new LiteralText(initText), () -> {')
      lines.push('            flushInputs();')
      if (c.actionName) lines.push('            ' + c.actionName + '();')
      lines.push('        });')
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + c.disabledExpr.code + '));')
      }
      lines.push('        if (inRow) this.w' + c.slot + '.style().flexGrow(1);')
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.rawTexts.put(this.w' + c.slot + ', initText);')
      lines.push('        this.roles.put(this.w' + c.slot + ', TypeRole.LABEL);')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    }
    lines.push('    }')
    lines.push('')
  }

  lines.push('    private void flushInputs() {')
  for (const c of controls) {
    if (c.tag === 'input' && c.modelRef) {
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            String next = this.w' + c.slot + '.text();')
      lines.push('            if (!next.equals(this.lastText' + c.slot + ')) {')
      lines.push('                this.lastText' + c.slot + ' = next;')
      lines.push('                this.' + c.modelRef + ' = next;')
      lines.push('            }')
      lines.push('        }')
    }
  }
  lines.push('    }')
  lines.push('')
  lines.push('    public void sync(ComponentTree tree) {')
  lines.push('        this.activeTree = tree;')
  lines.push('        flushInputs();')
  lines.push('        syncBindings();')
  lines.push('    }')
  lines.push('')
  lines.push('    private void syncBindings() {')
  for (const c of controls) {
    if (c.tag === 'input' && c.modelRef) {
      lines.push('        if (this.w' + c.slot + ' != null && !this.w' + c.slot + '.text().equals(this.' + c.modelRef + ')) {')
      lines.push('            this.w' + c.slot + '.setText(this.' + c.modelRef + ');')
      lines.push('            this.lastText' + c.slot + ' = this.' + c.modelRef + ';')
      lines.push('        }')
    } else if (c.tag === 'toggle' && c.modelRef) {
      lines.push('        if (this.w' + c.slot + ' != null && this.w' + c.slot + '.isOn() != this.' + c.modelRef + ') {')
      lines.push('            this.w' + c.slot + '.setOn(this.' + c.modelRef + ');')
      lines.push('        }')
    } else if (c.tag === 'label' && c.textDynamic) {
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            String next = ' + c.textCode + ';')
      lines.push('            if (!next.equals(this.lastText' + c.slot + ')) {')
      lines.push('                this.lastText' + c.slot + ' = next;')
      lines.push('                this.w' + c.slot + '.setText(new LiteralText(next));')
      lines.push('                this.rawTexts.put(this.w' + c.slot + ', next);')
      lines.push('            }')
      lines.push('        }')
    } else if (c.tag === 'button') {
      if (c.textDynamic) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        lines.push('            String next = ' + c.textCode + ';')
        lines.push('            if (!next.equals(this.lastText' + c.slot + ')) {')
        lines.push('                this.lastText' + c.slot + ' = next;')
        lines.push('                this.w' + c.slot + '.setText(new LiteralText(next));')
        lines.push('                this.rawTexts.put(this.w' + c.slot + ', next);')
        lines.push('            }')
        lines.push('        }')
      }
      if (c.disabledExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        lines.push('            boolean active = !(' + c.disabledExpr.code + ');')
        lines.push('            if (!active && this.activeTree != null && this.activeTree.focused() == this.w' + c.slot + ') {')
        lines.push('                this.activeTree.clearFocus();')
        lines.push('            }')
        lines.push('            if (this.w' + c.slot + '.isEnabled() != active) {')
        lines.push('                this.w' + c.slot + '.setEnabled(active);')
        lines.push('            }')
        lines.push('        }')
      }
    }
  }
  lines.push('    }')
  lines.push('')
  lines.push('    public OreWidget control(String id) {')
  for (const c of controls) {
    if (c.id) {
      lines.push('        if (' + javaString(c.id) + '.equals(id)) return this.w' + c.slot + ';')
    }
  }
  lines.push('        throw new IllegalArgumentException("Unknown control id: " + id);')
  lines.push('    }')
  lines.push('')
  lines.push('    public OreButton button(boolean primary) {')
  for (const c of controls) {
    if (c.tag === 'button') {
      lines.push('        if (' + (c.variant === 'primary') + ' == primary) return this.w' + c.slot + ';')
    }
  }
  lines.push('        throw new IllegalArgumentException("Missing button primary=" + primary);')
  lines.push('    }')
  lines.push('')
  lines.push('    public List<OreLabel> labels() {')
  lines.push('        List<OreLabel> out = new ArrayList<>();')
  for (const c of controls) {
    if (c.tag === 'label') lines.push('        if (this.w' + c.slot + ' != null) out.add(this.w' + c.slot + ');')
  }
  lines.push('        return out;')
  lines.push('    }')
  lines.push('')
  lines.push('    public List<OreWidget> controls() {')
  lines.push('        return List.copyOf(this.widgets);')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, SourceMeta> sourceLocations() {')
  lines.push('        return Map.copyOf(this.meta);')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, String> rawTexts() {')
  lines.push('        return Map.copyOf(this.rawTexts);')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, TypeRole> roles() {')
  lines.push('        return Map.copyOf(this.roles);')
  lines.push('    }')
  lines.push('')
  lines.push('    public ComponentContext context() {')
  lines.push('        return this.context;')
  lines.push('    }')
  lines.push('}')
  return lines.join('\n') + '\n'
}

function main() {
  assert.equal(version, '3.5.22')
  const arg1 = process.argv[2]
  if (arg1 === '--test') {
    const presetPath = path.join(__dirname, 'Preset.vue')
    const presetSrc = fs.readFileSync(presetPath, 'utf8')
    const java = compileToJava(presetSrc, presetPath, 'dev.hiore.testmod.generated', 'PresetAotScene')
    assert.ok(java.includes('private String name = "";'))
    assert.ok(java.includes('private boolean enabled = true;'))
    assert.ok(java.includes('private String saved = "尚未保存";'))
    assert.ok(java.includes('this.name.trim().isEmpty()'))
    assert.ok(java.includes('OreTokens.DARK'))
    assert.ok(!java.includes('org.graalvm'))

    const badAttr = '<script setup lang="ts">import { ref } from \'vue\'; const x = ref(\'\')</script>'
      + '<template><form><input typo="x" v-model="x" /></form></template>'
    assert.throws(() => compileToJava(badAttr, 'bad.vue', 'p', 'C'), { code: 'UNKNOWN_ATTRIBUTE' })

    const badSyntax = '<script setup lang="ts">import { ref } from \'vue\'; const x = ref(\'\')\nfunction f() { eval("1") }</script>'
      + '<template><form><label>Hi</label></form></template>'
    assert.throws(() => compileToJava(badSyntax, 'bad.vue', 'p', 'C'), { code: 'UNSUPPORTED_SYNTAX' })
    console.log('compile-java.cjs --test passed')
    return
  }
  const input = process.argv[2]
  const output = process.argv[3]
  const pkgName = process.argv[4] || 'dev.hiore.testmod.generated'
  const className = process.argv[5] || 'PresetAotScene'
  if (!input || !output) {
    throw Error('Usage: node compile-java.cjs <input.vue> <output.java> [packageName] [className]')
  }
  const src = fs.readFileSync(input, 'utf8')
  const java = compileToJava(src, path.resolve(input), pkgName, className)
  fs.mkdirSync(path.dirname(output), { recursive: true })
  fs.writeFileSync(output, java, 'utf8')
  console.log('AOT compiled ' + path.basename(input) + ' -> ' + output)
}

try {
  main()
} catch (error) {
  console.error(JSON.stringify({
    protocol: 'hiore.aot/1',
    ok: false,
    code: String(error.code ?? 'COMPILE'),
    message: error.message,
    location: error.loc ?? null
  }))
  process.exitCode = 1
}
