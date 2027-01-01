const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { parse, parseCache, version } = require('@vue/compiler-sfc')
const babel = require('@babel/parser')
const { parseStyles, resolveClassLayout, mergeLayout, hasPanelStyle } = require('./parse-css.cjs')

const exampleProbeDir = process.env.HIORE_PROBE_DIR
  ? path.resolve(process.env.HIORE_PROBE_DIR)
  : path.resolve(__dirname, '../../hiore-official-example/src/vueProbe')
const schema = JSON.parse(fs.readFileSync(path.join(__dirname, 'hiore-schema.json'), 'utf8'))
const validThemes = schema.themes
const layoutAttrs = schema.layoutAttrs || {}
const layoutAttrNames = Object.keys(layoutAttrs)

const SPACE_MAP = {
  none: 'Space.NONE', xxs: 'Space.XXS', xs: 'Space.XS', sm: 'Space.SM',
  md: 'Space.MD', lg: 'Space.LG', xl: 'Space.XL', xxl: 'Space.XXL'
}
const DIRECTION_MAP = {
  row: 'LayoutStyle.Direction.ROW',
  column: 'LayoutStyle.Direction.COLUMN',
  'row-reverse': 'LayoutStyle.Direction.ROW_REVERSE',
  'column-reverse': 'LayoutStyle.Direction.COLUMN_REVERSE'
}
const ALIGN_MAP = {
  start: 'LayoutStyle.Align.START', center: 'LayoutStyle.Align.CENTER',
  end: 'LayoutStyle.Align.END', stretch: 'LayoutStyle.Align.STRETCH'
}
const JUSTIFY_MAP = {
  start: 'LayoutStyle.Justify.START', center: 'LayoutStyle.Justify.CENTER',
  end: 'LayoutStyle.Justify.END', 'space-between': 'LayoutStyle.Justify.SPACE_BETWEEN'
}
const WRAP_MAP = {
  nowrap: 'LayoutStyle.Wrap.NO_WRAP',
  wrap: 'LayoutStyle.Wrap.WRAP'
}
const WIDTH_MAP = {
  auto: null,
  sm: 'SizeToken.TAB_WIDTH_SM',
  md: 'SizeToken.TAB_WIDTH_MD',
  lg: 'SizeToken.TAB_WIDTH_LG',
  slider: 'SizeToken.SLIDER_WIDTH',
  dropdown: 'SizeToken.TAB_WIDTH_LG',
  sidebar: 'SizeToken.TAB_STRIP_WIDTH',
  'modal-sm': 'SizeToken.MODAL_W_SM',
  'modal-md': 'SizeToken.MODAL_W_MD'
}
const ROW_HEIGHT_MAP = {
  sm: 'SizeToken.CONTROL_HEIGHT_SM',
  md: 'SizeToken.CONTROL_HEIGHT_MD',
  lg: 'SizeToken.CONTROL_HEIGHT_LG',
  card: 'SizeToken.TOOL_HEIGHT'
}
const SLOT_STYLE_MAP = {
  standard: 'SlotStyle.STANDARD_18',
  large: 'SlotStyle.LARGE_26',
  output: 'SlotStyle.OUTPUT_ONLY',
  ghost: 'SlotStyle.GHOST_FILTER'
}
const MODEL_MODE_MAP = {
  free: 'ModelPreviewMode.FREE_ORBIT',
  auto: 'ModelPreviewMode.AUTO_ORBIT',
  fixed: 'ModelPreviewMode.FIXED'
}

function propsForRoot(rootTag) {
  const rootSpec = schema.roots[rootTag]
  return Object.fromEntries(
    rootSpec.controls.map(tag => {
      const ctrl = schema.controls[tag]
      const attrs = Object.entries(ctrl.attrs)
        .filter(([, spec]) => !spec.roots || spec.roots.includes(rootTag))
        .map(([name]) => name)
      if (ctrl.allowLayoutAttrs) {
        for (const la of layoutAttrNames) {
          if (!attrs.includes(la)) attrs.push(la)
        }
      }
      return [tag, attrs]
    })
  )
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

function isListType(kind) {
  return typeof kind === 'string' && kind.startsWith('list:')
}

function listElemType(kind) {
  return kind.slice(5)
}

function javaTypeOf(kind) {
  if (kind === 'string') return 'String'
  if (kind === 'boolean') return 'boolean'
  if (kind === 'int') return 'int'
  if (kind === 'float' || kind === 'Float') return 'float'
  if (kind === 'double') return 'double'
  if (kind === 'void') return 'void'
  if (kind === 'ItemHandle') return 'IGameObjectRenderer.IItemHandle'
  if (kind === 'FluidHandle') return 'IGameObjectRenderer.IFluidHandle'
  if (kind === 'EntityHandle') return 'IGameObjectRenderer.IEntityHandle'
  if (kind === 'ModelHandle') return 'IModelPreviewHandle'
  if (kind === 'LineSeries') return 'OreLineChart.Series'
  if (isListType(kind)) {
    const elem = javaTypeOf(listElemType(kind))
    const boxed = { int: 'Integer', boolean: 'Boolean', float: 'Float', double: 'Double' }
    return 'List<' + (Object.hasOwn(boxed, elem) ? boxed[elem] : elem) + '>'
  }
  return kind
}

function tsTypeToKind(tsNode, fail) {
  if (!tsNode) fail(tsNode, '缺少类型注解', 'UNSUPPORTED_SYNTAX')
  switch (tsNode.type) {
    case 'TSStringKeyword': return 'string'
    case 'TSBooleanKeyword': return 'boolean'
    case 'TSNumberKeyword': return 'int'
    case 'TSVoidKeyword': return 'void'
    case 'TSTypeReference':
      if (tsNode.typeName?.type === 'Identifier') return tsNode.typeName.name
      break
    case 'TSArrayType':
      return 'list:' + tsTypeToKind(tsNode.elementType, fail)
    case 'TSTypeAnnotation':
      return tsTypeToKind(tsNode.typeAnnotation, fail)
  }
  fail(tsNode, '不支持的 TS 类型: ' + tsNode.type, 'UNSUPPORTED_SYNTAX')
}

function capFirst(name) {
  return name.charAt(0).toUpperCase() + name.slice(1)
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

function toBooleanExpr(expr) {
  if (expr.type === 'boolean') return expr.code
  if (expr.type === 'string') return '!' + expr.code + '.isEmpty()'
  if (expr.type === 'int') return '(' + expr.code + ' != 0)'
  if (isListType(expr.type)) return '!' + expr.code + '.isEmpty()'
  return expr.code
}

function compileToJava(text, file, pkgName, className, sourceName = path.basename(file)) {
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

  const cssMap = parseStyles(d.styles, schema, file, fail)
  const roots = d.template?.ast.children.filter(node => node.type !== 3) || []
  const standalone = roots.length === 1 && roots[0].tag === 'surface'
  if (!d.template || d.script || (d.scriptSetup ? d.scriptSetup.lang !== 'ts' : !standalone)) {
    throw Object.assign(Error(file + ' 需要 template 和 script setup lang="ts"'), { code: 'TEMPLATE' })
  }

  if (!standalone && (roots.length !== 1 || !Object.hasOwn(schema.roots, roots[0].tag))) {
    fail(d.template, 'AOT 仅支持单个根节点 form / hub / surface', 'UNSUPPORTED_ROOT')
  }
  const root = standalone ? { tag: 'form', props: [], children: roots, loc: d.template.loc } : roots[0]
  const rootTag = root.tag
  const rootRoles = schema.roots[rootTag].roles
  const allowedProps = propsForRoot(rootTag)
  const isHub = rootTag === 'hub'

  let theme = schema.defaultTheme
  for (const p of root.props) {
    if (p.type !== 6 || p.name !== 'theme' || !validThemes.includes(p.value?.content)) {
      fail(p, rootTag + ' 仅支持静态 theme=' + validThemes.map(t => '"' + t + '"').join('、'), 'INVALID_THEME')
    }
    theme = p.value.content
  }

  const scriptStartLine = (d.scriptSetup?.loc.start.line ?? 1) - 1
  const program = babel.parse(d.scriptSetup?.content ?? '', {
    sourceType: 'module',
    plugins: ['typescript']
  }).program

  function scriptFail(node, message, code = 'UNSUPPORTED_SYNTAX') {
    const line = (node?.loc?.start?.line ?? 1) + scriptStartLine
    const column = (node?.loc?.start?.column ?? 0) + 1
    fail({ loc: { start: { line, column } } }, message, code)
  }

  const vueImports = new Map()
  const records = new Map()
  const interfaces = new Map()
  const propsInfo = { varName: null, fields: new Map() }
  const consts = new Map()
  const refs = new Map()
  const computeds = new Map()
  const functions = []
  const neededJsonParsers = new Set()
  let usesLocale = false
  let loweringHandler = false
  let readsExternalState = false

  function transpileExpr(node, scopeTypes, expectedType = null) {
    if (!node) scriptFail(node, '空表达式')
    switch (node.type) {
      case 'StringLiteral':
        return { code: javaString(node.value), type: 'string' }
      case 'BooleanLiteral':
        return { code: node.value ? 'true' : 'false', type: 'boolean' }
      case 'NumericLiteral':
        return Number.isInteger(node.value)
          ? { code: String(node.value), type: 'int' }
          : { code: String(node.value) + 'f', type: 'float' }
      case 'ParenthesizedExpression':
        return transpileExpr(node.expression, scopeTypes, expectedType)
      case 'TSAsExpression': {
        const targetType = tsTypeToKind(node.typeAnnotation, scriptFail)
        return transpileExpr(node.expression, scopeTypes, targetType)
      }
      case 'TSNonNullExpression':
        return transpileExpr(node.expression, scopeTypes, expectedType)
      case 'ArrayExpression': {
        const elems = node.elements.map(el => transpileExpr(el, scopeTypes))
        const elemType = elems.length ? elems[0].type : 'string'
        return {
          code: 'List.of(' + elems.map(e => e.code).join(', ') + ')',
          type: 'list:' + elemType
        }
      }
      case 'Identifier': {
        if (scopeTypes && scopeTypes.has(node.name)) {
          return { code: node.name, type: scopeTypes.get(node.name) }
        }
        if (consts.has(node.name)) {
          return { code: node.name, type: consts.get(node.name).type }
        }
        if (refs.has(node.name)) {
          return { code: 'this.' + node.name, type: refs.get(node.name).type }
        }
        if (computeds.has(node.name)) {
          return { code: 'this.' + node.name + '()', type: computeds.get(node.name).type }
        }
        scriptFail(node, '未知标识符: ' + node.name)
      }
      case 'MemberExpression': {
        if (!node.computed && node.property.type === 'Identifier') {
          const propName = node.property.name
          if (node.object.type === 'Identifier' && propsInfo.varName && node.object.name === propsInfo.varName) {
            if (propsInfo.fields.has(propName)) {
              return { code: 'this.' + propName, type: propsInfo.fields.get(propName) }
            }
            scriptFail(node, '未知 props 字段: ' + propName)
          }
          if (propName === 'value' && node.object.type === 'Identifier') {
            const name = node.object.name
            if (refs.has(name)) return { code: 'this.' + name, type: refs.get(name).type }
            if (computeds.has(name)) return { code: 'this.' + name + '()', type: computeds.get(name).type }
          }
          const obj = transpileExpr(node.object, scopeTypes)
          if (propName === 'length') {
            if (obj.type === 'string') return { code: obj.code + '.length()', type: 'int' }
            if (isListType(obj.type)) return { code: obj.code + '.size()', type: 'int' }
          }
          if (records.has(obj.type)) {
            const fieldType = records.get(obj.type).get(propName)
            if (fieldType) return { code: obj.code + '.' + propName + '()', type: fieldType }
          }
        }
        scriptFail(node, '不支持的成员访问')
      }
      case 'CallExpression': {
        if (node.callee.type === 'MemberExpression' && !node.callee.computed
            && node.callee.property.type === 'Identifier') {
          const method = node.callee.property.name
          if (node.callee.object.type === 'Identifier' && node.callee.object.name === 'JSON'
              && method === 'parse' && node.arguments.length === 1) {
            if (!expectedType || !isListType(expectedType) || !records.has(listElemType(expectedType))) {
              scriptFail(node, 'JSON.parse 需要明确的 record[] 目标类型注解')
            }
            const recName = listElemType(expectedType)
            neededJsonParsers.add(recName)
            const arg = transpileExpr(node.arguments[0], scopeTypes)
            return { code: 'parse' + capFirst(recName) + 'List(' + arg.code + ')', type: expectedType }
          }
          const recv = transpileExpr(node.callee.object, scopeTypes)
          if (interfaces.has(recv.type)) {
            const iface = interfaces.get(recv.type)
            const sig = iface.get(method)
            if (!sig) scriptFail(node, '接口 ' + recv.type + ' 缺少方法 ' + method)
            // Bindings that poll the host or retain a host-owned list must still run on sync().
            if (!loweringHandler || isListType(sig.returnType)) readsExternalState = true
            const args = node.arguments.map((a, idx) => transpileExpr(a, scopeTypes, sig.params[idx]?.type))
            return { code: recv.code + '.' + method + '(' + args.map(a => a.code).join(', ') + ')', type: sig.returnType }
          }
          if (recv.type === 'string' && method === 'trim' && node.arguments.length === 0) {
            return { code: recv.code + '.trim()', type: 'string' }
          }
          if (recv.type === 'string' && method === 'toLowerCase' && node.arguments.length === 0) {
            usesLocale = true
            return { code: recv.code + '.toLowerCase(Locale.ROOT)', type: 'string' }
          }
          if (recv.type === 'string' && method === 'includes' && node.arguments.length === 1) {
            const arg = transpileExpr(node.arguments[0], scopeTypes)
            return { code: recv.code + '.contains(' + arg.code + ')', type: 'boolean' }
          }
        }
        scriptFail(node, '不支持的函数调用')
      }
      case 'UnaryExpression': {
        if (node.operator === '!') {
          const arg = transpileExpr(node.argument, scopeTypes)
          if (arg.type === 'string') return { code: arg.code + '.isEmpty()', type: 'boolean' }
          if (arg.type === 'int') return { code: '(' + arg.code + ' == 0)', type: 'boolean' }
          if (isListType(arg.type)) return { code: arg.code + '.isEmpty()', type: 'boolean' }
          if (arg.type === 'boolean') return { code: '!' + arg.code, type: 'boolean' }
        }
        scriptFail(node, '不支持的一元运算符: ' + node.operator)
      }
      case 'LogicalExpression': {
        const left = transpileExpr(node.left, scopeTypes)
        const right = transpileExpr(node.right, scopeTypes)
        if (node.operator === '||' && left.type === 'string' && right.type === 'string') {
          return { code: '__or(' + left.code + ', ' + right.code + ')', type: 'string' }
        }
        if (node.operator === '||' || node.operator === '&&') {
          return {
            code: '(' + toBooleanExpr(left) + ' ' + node.operator + ' ' + toBooleanExpr(right) + ')',
            type: 'boolean'
          }
        }
        scriptFail(node, '不支持的逻辑运算符: ' + node.operator)
      }
      case 'BinaryExpression': {
        const left = transpileExpr(node.left, scopeTypes)
        const right = transpileExpr(node.right, scopeTypes)
        if (node.operator === '+') {
          const type = left.type === 'string' || right.type === 'string' ? 'string'
            : left.type === 'double' || right.type === 'double' ? 'double'
            : left.type === 'float' || right.type === 'float' ? 'float' : 'int'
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
        scriptFail(node, '不支持的二元运算符: ' + node.operator)
      }
      case 'ConditionalExpression': {
        const test = transpileExpr(node.test, scopeTypes)
        const yes = transpileExpr(node.consequent, scopeTypes, expectedType)
        const no = transpileExpr(node.alternate, scopeTypes, expectedType)
        return { code: '(' + toBooleanExpr(test) + ' ? ' + yes.code + ' : ' + no.code + ')', type: yes.type }
      }
      default:
        scriptFail(node, '不支持的表达式语法: ' + node.type)
    }
  }

  for (const stmt of program.body) {
    if (stmt.type === 'ImportDeclaration') {
      if (stmt.source.value !== 'vue' || stmt.specifiers.some(s => s.type !== 'ImportSpecifier')) {
        scriptFail(stmt, '只支持 Vue 具名导入')
      }
      for (const spec of stmt.specifiers) {
        vueImports.set(spec.local.name, spec.imported.name)
      }
    } else if (stmt.type === 'TSInterfaceDeclaration') {
      const members = stmt.body.body
      const hasMethod = members.some(m => m.type === 'TSMethodSignature')
      const hasProp = members.some(m => m.type === 'TSPropertySignature')
      if (hasMethod && !hasProp) {
        const methods = new Map()
        for (const m of members) {
          if (m.type !== 'TSMethodSignature' || m.key?.type !== 'Identifier') {
            scriptFail(m, '宿主接口仅支持具名方法签名')
          }
          const params = m.parameters.map(p => ({
            name: p.name,
            type: tsTypeToKind(p.typeAnnotation, scriptFail)
          }))
          const returnType = tsTypeToKind(m.typeAnnotation, scriptFail)
          methods.set(m.key.name, { params, returnType })
        }
        interfaces.set(stmt.id.name, methods)
      } else if (hasProp && !hasMethod) {
        const fields = new Map()
        for (const m of members) {
          if (m.type !== 'TSPropertySignature' || m.key?.type !== 'Identifier') {
            scriptFail(m, '数据接口仅支持具名属性签名')
          }
          fields.set(m.key.name, tsTypeToKind(m.typeAnnotation, scriptFail))
        }
        records.set(stmt.id.name, fields)
      } else {
        scriptFail(stmt, 'TS interface 不能混用属性与方法')
      }
    } else if (stmt.type === 'VariableDeclaration' && stmt.kind === 'const') {
      for (const decl of stmt.declarations) {
        if (decl.id.type !== 'Identifier' || !decl.init) {
          scriptFail(decl, '不支持的 const 声明')
        }
        if (decl.init.type === 'ArrayExpression') {
          const lowered = transpileExpr(decl.init)
          consts.set(decl.id.name, { type: lowered.type, initCode: lowered.code })
          continue
        }
        if (decl.init.type !== 'CallExpression' || decl.init.callee.type !== 'Identifier') {
          scriptFail(decl, '只支持 const x = ref(...) / computed(...) / defineProps<...>() / [...]')
        }
        const calleeName = decl.init.callee.name
        if (calleeName === 'defineProps') {
          if (propsInfo.varName) scriptFail(decl, '只能声明一次 defineProps')
          const typeArg = decl.init.typeParameters?.params?.[0]
          if (!typeArg) scriptFail(decl, 'defineProps 缺少类型参数')
          propsInfo.varName = decl.id.name
          if (typeArg.type === 'TSTypeReference' && typeArg.typeName?.type === 'Identifier'
              && records.has(typeArg.typeName.name)) {
            for (const [k, v] of records.get(typeArg.typeName.name)) {
              propsInfo.fields.set(k, v)
            }
            continue
          }
          if (typeArg.type !== 'TSTypeLiteral') {
            scriptFail(decl, 'defineProps 仅支持内联对象类型字面量或已声明的 data interface')
          }
          for (const m of typeArg.members) {
            if (m.type !== 'TSPropertySignature' || m.key?.type !== 'Identifier') {
              scriptFail(m, 'defineProps 字段仅支持具名属性')
            }
            const rawType = m.typeAnnotation?.typeAnnotation
            if (rawType?.type === 'TSTypeLiteral') {
              const members = rawType.members
              const hasMethod = members.some(mem => mem.type === 'TSMethodSignature')
              const hasProp = members.some(mem => mem.type === 'TSPropertySignature')
              let synthName = capFirst(m.key.name) + 'Prop'
              let suffix = 2
              while (interfaces.has(synthName) || records.has(synthName)) {
                synthName = capFirst(m.key.name) + 'Prop' + (suffix++)
              }
              if (hasMethod && !hasProp) {
                const methods = new Map()
                for (const mem of members) {
                  if (mem.type !== 'TSMethodSignature' || mem.key?.type !== 'Identifier') {
                    scriptFail(mem, 'props 内联宿主接口仅支持具名方法签名')
                  }
                  const params = mem.parameters.map(p => ({
                    name: p.name,
                    type: tsTypeToKind(p.typeAnnotation, scriptFail)
                  }))
                  const returnType = tsTypeToKind(mem.typeAnnotation, scriptFail)
                  methods.set(mem.key.name, { params, returnType })
                }
                interfaces.set(synthName, methods)
                propsInfo.fields.set(m.key.name, synthName)
              } else if (hasProp && !hasMethod) {
                const fields = new Map()
                for (const mem of members) {
                  if (mem.type !== 'TSPropertySignature' || mem.key?.type !== 'Identifier') {
                    scriptFail(mem, 'props 内联数据接口仅支持具名属性签名')
                  }
                  fields.set(mem.key.name, tsTypeToKind(mem.typeAnnotation, scriptFail))
                }
                records.set(synthName, fields)
                propsInfo.fields.set(m.key.name, synthName)
              } else {
                scriptFail(m, 'props 内联对象类型不能混用属性与方法')
              }
            } else {
              propsInfo.fields.set(m.key.name, tsTypeToKind(m.typeAnnotation, scriptFail))
            }
          }
          continue
        }
        const fn = vueImports.get(calleeName)
        if (fn === 'ref') {
          const arg = decl.init.arguments[0]
          const tp = decl.init.typeParameters?.params?.[0]
          const explicitType = tp ? tsTypeToKind(tp, scriptFail) : null
          const lowered = transpileExpr(arg, null, explicitType)
          refs.set(decl.id.name, { type: explicitType || lowered.type, initCode: lowered.code })
        } else if (fn === 'computed') {
          const arg = decl.init.arguments[0]
          if (!arg || arg.type !== 'ArrowFunctionExpression' || arg.params.length !== 0) {
            scriptFail(decl, 'computed 仅支持无参箭头函数')
          }
          computeds.set(decl.id.name, { type: 'string', bodyNode: arg.body })
        } else {
          scriptFail(decl, '不支持的初始化调用: ' + calleeName)
        }
      }
    } else if (stmt.type === 'FunctionDeclaration' && stmt.id?.type === 'Identifier') {
      const params = stmt.params.map(p => {
        if (p.type !== 'Identifier') scriptFail(p, '函数参数仅支持标识符')
        return { name: p.name, type: p.typeAnnotation ? tsTypeToKind(p.typeAnnotation, scriptFail) : 'string' }
      })
      functions.push({ name: stmt.id.name, params, bodyNode: stmt.body })
    } else {
      scriptFail(stmt, '不支持的顶层语句: ' + stmt.type)
    }
  }

  for (const [, comp] of computeds) {
    const bodyNode = comp.bodyNode.type === 'BlockStatement'
      ? comp.bodyNode
      : (comp.bodyNode.type === 'CallExpression'
          && comp.bodyNode.callee.type === 'MemberExpression'
          && !comp.bodyNode.callee.computed
          && comp.bodyNode.callee.property.type === 'Identifier'
          && comp.bodyNode.callee.property.name === 'filter')
        ? { type: 'BlockStatement', body: [{ type: 'ReturnStatement', argument: comp.bodyNode, loc: comp.bodyNode.loc }] }
        : comp.bodyNode
    if (bodyNode.type === 'BlockStatement') {
      const scope = new Map()
      const linesOut = []
      let retType = null
      for (const s of bodyNode.body) {
        if (s.type === 'VariableDeclaration' && s.kind === 'const') {
          for (const decl of s.declarations) {
            if (decl.id.type !== 'Identifier' || !decl.init) scriptFail(decl, '不支持的局部变量')
            const lowered = transpileExpr(decl.init, scope)
            scope.set(decl.id.name, lowered.type)
            linesOut.push('        ' + javaTypeOf(lowered.type) + ' ' + decl.id.name + ' = ' + lowered.code + ';')
          }
        } else if (s.type === 'ReturnStatement' && s.argument?.type === 'CallExpression'
            && s.argument.callee.type === 'MemberExpression'
            && !s.argument.callee.computed
            && s.argument.callee.property.type === 'Identifier'
            && s.argument.callee.property.name === 'filter'
            && s.argument.arguments.length === 1
            && s.argument.arguments[0].type === 'ArrowFunctionExpression') {
          const listExpr = transpileExpr(s.argument.callee.object, scope)
          if (!isListType(listExpr.type)) scriptFail(s, 'filter 只能作用于列表')
          const elemType = listElemType(listExpr.type)
          const cb = s.argument.arguments[0]
          if (cb.params.length !== 1 || cb.params[0].type !== 'Identifier') {
            scriptFail(cb, 'filter 回调仅支持单个标识符参数')
          }
          const paramName = cb.params[0].name
          const cbScope = new Map(scope)
          cbScope.set(paramName, elemType)
          retType = listExpr.type
          linesOut.push('        ' + javaTypeOf(retType) + ' __out = new ArrayList<>();')
          linesOut.push('        for (' + javaTypeOf(elemType) + ' ' + paramName + ' : ' + listExpr.code + ') {')
          if (cb.body.type === 'BlockStatement') {
            for (const bs of cb.body.body) {
              if (bs.type === 'VariableDeclaration' && bs.kind === 'const') {
                for (const decl of bs.declarations) {
                  if (decl.id.type !== 'Identifier' || !decl.init) scriptFail(decl, 'filter 回调仅支持简单 const 声明')
                  const lowered = transpileExpr(decl.init, cbScope)
                  cbScope.set(decl.id.name, lowered.type)
                  linesOut.push('            ' + javaTypeOf(lowered.type) + ' ' + decl.id.name + ' = ' + lowered.code + ';')
                }
              } else if (bs.type === 'IfStatement' && !bs.alternate) {
                const branchStmt = bs.consequent.type === 'BlockStatement' && bs.consequent.body.length === 1
                  ? bs.consequent.body[0] : bs.consequent
                if (branchStmt.type === 'ReturnStatement' && branchStmt.argument) {
                  const test = transpileExpr(bs.test, cbScope)
                  if (branchStmt.argument.type === 'BooleanLiteral') {
                    if (branchStmt.argument.value) {
                      linesOut.push('            if (' + toBooleanExpr(test) + ') { __out.add(' + paramName + '); continue; }')
                    } else {
                      linesOut.push('            if (' + toBooleanExpr(test) + ') continue;')
                    }
                  } else {
                    const retExpr = transpileExpr(branchStmt.argument, cbScope)
                    linesOut.push('            if (' + toBooleanExpr(test) + ') { if (' + toBooleanExpr(retExpr) + ') __out.add(' + paramName + '); continue; }')
                  }
                } else {
                  scriptFail(bs, 'filter 回调 if 分支仅支持单个 return 语句')
                }
              } else if (bs.type === 'ReturnStatement' && bs.argument) {
                if (bs.argument.type === 'BooleanLiteral') {
                  if (bs.argument.value) linesOut.push('            __out.add(' + paramName + ');')
                  else linesOut.push('            continue;')
                } else {
                  const retExpr = transpileExpr(bs.argument, cbScope)
                  linesOut.push('            if (' + toBooleanExpr(retExpr) + ') __out.add(' + paramName + ');')
                }
              } else {
                scriptFail(bs, 'filter 回调仅支持 const / if (...) return ... / return ...')
              }
            }
          } else {
            const pred = transpileExpr(cb.body, cbScope)
            linesOut.push('            if (' + toBooleanExpr(pred) + ') __out.add(' + paramName + ');')
          }
          linesOut.push('        }')
          linesOut.push('        return __out;')
        } else if (s.type === 'ReturnStatement' && s.argument) {
          const res = transpileExpr(s.argument, scope)
          retType = res.type
          linesOut.push('        return ' + res.code + ';')
        } else {
          scriptFail(s, '不支持的 computed 语句')
        }
      }
      if (!retType) scriptFail(comp.bodyNode, 'computed 缺少 return')
      comp.type = retType
      comp.isBlock = true
      comp.bodyLines = linesOut
    } else {
      const res = transpileExpr(comp.bodyNode)
      comp.type = res.type
      comp.code = res.code
      comp.isBlock = false
    }
  }

  function lowerFuncStmt(s, indent, scope, out) {
    if (s.type === 'BlockStatement') {
      const innerScope = new Map(scope)
      for (const child of s.body) lowerFuncStmt(child, indent, innerScope, out)
      return
    }
    if (s.type === 'VariableDeclaration' && (s.kind === 'const' || s.kind === 'let')) {
      for (const decl of s.declarations) {
        if (decl.id.type !== 'Identifier' || !decl.init) {
          scriptFail(decl, '函数体局部变量仅支持简单标识符声明')
        }
        const declaredType = decl.id.typeAnnotation ? tsTypeToKind(decl.id.typeAnnotation, scriptFail) : null
        const rhs = transpileExpr(decl.init, scope, declaredType)
        const finalType = declaredType || rhs.type
        scope.set(decl.id.name, finalType)
        out.push(indent + javaTypeOf(finalType) + ' ' + decl.id.name + ' = ' + rhs.code + ';')
      }
      return
    }
    if (s.type === 'ExpressionStatement' && s.expression.type === 'AssignmentExpression'
        && s.expression.operator === '=') {
      const left = s.expression.left
      if (left.type === 'MemberExpression' && !left.computed && left.property.type === 'Identifier'
          && left.property.name === 'value' && left.object.type === 'Identifier' && refs.has(left.object.name)) {
        const expected = refs.get(left.object.name).type
        const rhs = transpileExpr(s.expression.right, scope, expected)
        out.push(indent + 'this.' + left.object.name + ' = ' + rhs.code + ';')
        return
      }
      if (left.type === 'Identifier' && scope.has(left.name)) {
        const expected = scope.get(left.name)
        const rhs = transpileExpr(s.expression.right, scope, expected)
        out.push(indent + left.name + ' = ' + rhs.code + ';')
        return
      }
    }
    if (s.type === 'ExpressionStatement' && s.expression.type === 'CallExpression') {
      const call = transpileExpr(s.expression, scope)
      out.push(indent + call.code + ';')
      return
    }
    if (s.type === 'IfStatement') {
      const test = transpileExpr(s.test, scope)
      out.push(indent + 'if (' + toBooleanExpr(test) + ') {')
      lowerFuncStmt(s.consequent, indent + '    ', new Map(scope), out)
      if (s.alternate) {
        out.push(indent + '} else {')
        lowerFuncStmt(s.alternate, indent + '    ', new Map(scope), out)
      }
      out.push(indent + '}')
      return
    }
    if (s.type === 'ReturnStatement' && !s.argument) {
      out.push(indent + 'syncBindings();')
      out.push(indent + 'return;')
      return
    }
    scriptFail(s, '函数体仅支持 ref.value 赋值、局部 const/let、if/else、return; 与方法调用')
  }

  const methodCodes = []
  loweringHandler = true
  for (const fn of functions) {
    const scope = new Map(fn.params.map(p => [p.name, p.type]))
    const stmts = []
    for (const s of fn.bodyNode.body) {
      lowerFuncStmt(s, '        ', scope, stmts)
    }
    stmts.push('        syncBindings();')
    const sigParams = fn.params.map(p => javaTypeOf(p.type) + ' ' + p.name).join(', ')
    methodCodes.push('    private void ' + fn.name + '(' + sigParams + ') {\n' + stmts.join('\n') + '\n    }')
  }

  loweringHandler = false
  const ids = new Set()
  const controls = []
  const grids = []
  const surfaces = []
  const modals = []
  const virtualLists = []
  const slotNodes = []
  let nextSlot = 0
  let usesInsets = false

  function isNumericKind(k) {
    return k === 'int' || k === 'float' || k === 'double'
  }

  function resolveNodeClassLayout(props, surface = false) {
    let classLayout = {}
    for (const p of props) {
      const key = p.type === 6 ? p.name : p.rawName
      if (key === ':class') {
        fail(p, '暂不支持动态 :class 绑定，请使用静态 class="..."', 'UNSUPPORTED_SYNTAX')
      }
      if (key === 'class') {
        if (p.type !== 6) fail(p, 'class 仅支持静态类名', 'UNSUPPORTED_SYNTAX')
        classLayout = mergeLayout(classLayout, resolveClassLayout(p.value?.content ?? '', cssMap, p, fail, surface))
      }
    }
    if (classLayout.paddingInsets || classLayout.marginInsets) usesInsets = true
    return classLayout
  }

  function readLayoutAttrs(p, key, layout) {
    if (key === 'class') return true
    if (key === ':class') {
      fail(p, '暂不支持动态 :class 绑定，请使用静态 class="..."', 'UNSUPPORTED_SYNTAX')
    }
    const spec = layoutAttrs[key]
    if (!spec) return false
    const val = p.value?.content
    if (p.type !== 6 || !val || !spec.enum.includes(val)) {
      fail(p, key + ' 仅支持 Token: ' + spec.enum.join(' | '), 'INVALID_TOKEN')
    }
    layout[key] = val
    if (key === 'padding') usesInsets = true
    return true
  }

  function isRowDir(dir) {
    return dir === 'row' || dir === 'row-reverse'
  }

  function metric(token) {
    const accessor = token.startsWith('Space.') ? 'space' : 'size'
    return 'ctx.theme().' + accessor + '(' + token + ')'
  }

  function emitInsetsExpr(sides) {
    return 'new Insets(' + sides.map(s => metric(s || 'Space.NONE')).join(', ') + ')'
  }

  function emitLayoutStmts(linesOut, varName, layout, indent, supportsGroup) {
    if (!layout) return
    if (layout.direction) {
      linesOut.push(indent + varName + '.style().direction(' + DIRECTION_MAP[layout.direction] + ');')
    }
    const gap = layout.gap ? SPACE_MAP[layout.gap] : layout.gapToken
    if (gap) {
      if (supportsGroup) linesOut.push(indent + varName + '.gap(' + gap + ');')
      else linesOut.push(indent + varName + '.style().gap(' + metric(gap) + ');')
    }
    if (layout.rowGapToken) {
      linesOut.push(indent + varName + '.style().rowGap(' + metric(layout.rowGapToken) + ');')
    }
    if (layout.columnGapToken) {
      linesOut.push(indent + varName + '.style().columnGap(' + metric(layout.columnGapToken) + ');')
    }
    if (layout.padding) {
      linesOut.push(indent + varName + '.style().padding(Insets.uniform(' + metric(SPACE_MAP[layout.padding]) + '));')
    } else if (layout.paddingInsets) {
      linesOut.push(indent + varName + '.style().padding(' + emitInsetsExpr(layout.paddingInsets) + ');')
    }
    if (layout.marginInsets) {
      linesOut.push(indent + varName + '.style().margin(' + emitInsetsExpr(layout.marginInsets) + ');')
    }
    if (layout.align) {
      linesOut.push(indent + varName + '.style().alignItems(' + ALIGN_MAP[layout.align] + ');')
    }
    if (layout.justify) {
      linesOut.push(indent + varName + '.style().justifyContent(' + JUSTIFY_MAP[layout.justify] + ');')
    }
    if (layout.wrap) {
      linesOut.push(indent + varName + '.style().wrap(' + WRAP_MAP[layout.wrap] + ');')
    }
    if (layout.grow !== undefined) {
      linesOut.push(indent + varName + '.style().flexGrow(' + layout.grow + ');')
    }
    if (layout.shrink !== undefined) {
      linesOut.push(indent + varName + '.style().flexShrink(' + layout.shrink + ');')
    }
    for (const prop of ['width', 'minWidth', 'maxWidth', 'height', 'minHeight', 'maxHeight']) {
      const token = prop === 'width' && layout.width ? WIDTH_MAP[layout.width] : layout[prop + 'Token']
      if (token) linesOut.push(indent + varName + '.style().' + prop + '(' + metric(token) + ');')
    }
  }

  function extractTextExpr(node, scopeTypes = null) {
    const parts = []
    let dynamic = false
    for (const child of node.children) {
      if (child.type === 2) {
        const condensed = child.content.replace(/[\r\n\t]+/g, ' ').replace(/ {2,}/g, ' ')
        if (condensed.length > 0) parts.push({ kind: 'lit', value: condensed })
      } else if (child.type === 5) {
        dynamic = true
        const exprAst = parseExpr(child.content.content.trim(), file, child.loc.start.line - 1, child.loc.start.column - 1)
        const lowered = transpileExpr(exprAst, scopeTypes)
        parts.push({ kind: 'expr', code: lowered.code, type: lowered.type })
      }
    }
    if (!parts.length) return { code: '""', dynamic: false }
    const joined = parts.map(p => p.kind === 'lit' ? javaString(p.value) : p.code).join(' + ')
    return { code: parts.length === 1 ? joined : '(' + joined + ')', dynamic }
  }

  function parseInlineCall(exprStr, node, scopeTypes) {
    const ast = parseExpr(exprStr, file, node.loc.start.line - 1, node.loc.start.column - 1)
    if (ast.type === 'Identifier' && functions.some(f => f.name === ast.name)) {
      return { name: ast.name, argsCode: '' }
    }
    if (ast.type === 'CallExpression' && ast.callee.type === 'Identifier'
        && functions.some(f => f.name === ast.callee.name)) {
      const fn = functions.find(f => f.name === ast.callee.name)
      const args = ast.arguments.map((a, idx) => transpileExpr(a, scopeTypes, fn.params[idx]?.type))
      return { name: fn.name, argsCode: args.map(a => a.code).join(', ') }
    }
    return null
  }

  function visitGrid(gridNode, groups) {
    const idProp = gridNode.props.find(p => p.type === 6 && p.name === 'id')
    if (!idProp || !idProp.value?.content?.trim() || ids.has(idProp.value.content)) {
      fail(idProp ?? gridNode, 'grid 需要唯一的静态 id', 'INVALID_ID')
    }
    if (gridNode.props.length !== 1) {
      fail(gridNode, 'grid 仅支持静态 id 属性', 'UNKNOWN_ATTRIBUTE')
    }
    const gridId = idProp.value.content
    ids.add(gridId)
    const slot = nextSlot++
    const gridPath = [rootTag, ...groups, 'grid#' + gridId].join(' > ')
    const grid = {
      slot,
      id: gridId,
      line: gridNode.loc.start.line,
      column: gridNode.loc.start.column,
      path: gridPath,
      vForCard: null,
      emptyLabel: null
    }
    for (const child of gridNode.children) {
      if (child.type === 3) continue
      if (child.tag === 'tool-card') {
        if (!Object.hasOwn(allowedProps, 'tool-card')) fail(child, '当前根节点不支持 tool-card', 'UNKNOWN_TAG')
        const allowed = allowedProps['tool-card']
        const vForProp = child.props.find(p => p.name === 'for' && p.rawName === 'v-for')
        if (!vForProp?.exp?.content) fail(child, 'tool-card 需要 v-for', 'MISSING_BINDING')
        const match = vForProp.exp.content.trim().match(/^([A-Za-z_$][\w$]*)\s+in\s+([A-Za-z_$][\w$]*)$/)
        if (!match) fail(vForProp, 'v-for 仅支持 "item in list"', 'UNSUPPORTED_SYNTAX')
        const [, itemVar, listName] = match
        const listType = refs.has(listName) ? refs.get(listName).type
          : computeds.has(listName) ? computeds.get(listName).type : null
        if (!listType || !isListType(listType)) fail(vForProp, 'v-for 列表必须是数组: ' + listName, 'UNSUPPORTED_SYNTAX')
        const elemType = listElemType(listType)
        const itemScope = new Map([[itemVar, elemType]])
        const binds = {}
        const events = {}
        for (const p of child.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
          if (key === 'v-for') continue
          if (key.startsWith(':')) {
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            binds[key] = transpileExpr(ast, itemScope)
          } else if (key.startsWith('@')) {
            const call = parseInlineCall(p.exp.content.trim(), p, itemScope)
            if (!call) fail(p, key + ' 仅支持具名函数调用', 'UNSUPPORTED_SYNTAX')
            events[key] = call
          }
        }
        for (const req of allowed) {
          if (req.startsWith(':') && !binds[req]) fail(child, '缺少 ' + req, 'MISSING_BINDING')
          if (req.startsWith('@') && !events[req]) fail(child, '缺少 ' + req, 'MISSING_BINDING')
        }
        grid.vForCard = {
          slot: nextSlot++,
          itemVar,
          listExpr: computeds.has(listName) ? 'this.' + listName + '()' : 'this.' + listName,
          elemType,
          binds,
          events,
          line: child.loc.start.line,
          column: child.loc.start.column,
          path: [rootTag, ...groups, 'grid#' + gridId, 'tool-card'].join(' > ')
        }
      } else if (child.tag === 'label') {
        const vIfProp = child.props.find(p => p.rawName === 'v-if')
        if (!vIfProp?.exp?.content) fail(child, 'grid 内 label 需要 v-if', 'MISSING_BINDING')
        const condAst = parseExpr(vIfProp.exp.content.trim(), file, vIfProp.loc.start.line - 1, vIfProp.loc.start.column - 1)
        const condExpr = transpileExpr(condAst)
        const textInfo = extractTextExpr(child)
        grid.emptyLabel = {
          slot: nextSlot++,
          condCode: toBooleanExpr(condExpr),
          textCode: textInfo.code,
          line: child.loc.start.line,
          column: child.loc.start.column,
          path: [rootTag, ...groups, 'grid#' + gridId, 'label'].join(' > ')
        }
      } else {
        fail(child, 'grid 内仅支持 tool-card 与 v-if label', 'UNKNOWN_TAG')
      }
    }
    grids.push(grid)
    return { kind: 'grid', grid }
  }

  function visitVirtualList(vlNode, groups) {
    const allowed = containerProps('virtual-list')
    let id = null
    let itemsExpr = null
    let rowHeight = null
    let policy = 'fixed'
    const layout = resolveNodeClassLayout(vlNode.props)
    for (const p of vlNode.props) {
      const key = p.type === 6 ? p.name : p.rawName
      if (!allowed.includes(key)) fail(p, 'virtual-list 可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
      if (readLayoutAttrs(p, key, layout)) continue
      if (key === 'id') {
        id = p.value?.content ?? ''
        if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
        ids.add(id)
      } else if (key === ':items') {
        const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
        itemsExpr = transpileExpr(ast)
        if (!isListType(itemsExpr.type)) fail(p, 'virtual-list :items 必须是列表', 'UNSUPPORTED_SYNTAX')
      } else if (key === 'row-height') {
        const v = p.value?.content
        if (p.type !== 6 || !Object.hasOwn(ROW_HEIGHT_MAP, v)) {
          fail(p, 'row-height 仅支持 sm | md | lg | card', 'INVALID_TOKEN')
        }
        rowHeight = v
      } else if (key === 'policy') {
        const v = p.value?.content
        if (p.type !== 6 || !['fixed', 'estimated'].includes(v)) {
          fail(p, 'policy 仅支持 fixed | estimated', 'INVALID_TOKEN')
        }
        policy = v
      }
    }
    if (!id) fail(vlNode, 'virtual-list 缺少静态 id', 'MISSING_BINDING')
    if (!itemsExpr) fail(vlNode, 'virtual-list 缺少 :items', 'MISSING_BINDING')
    if (!rowHeight) fail(vlNode, 'virtual-list 缺少 row-height', 'MISSING_BINDING')
    const elemChildren = vlNode.children.filter(c => c.type === 1)
    if (elemChildren.length !== 1) {
      fail(vlNode, 'virtual-list 需要恰好 1 个带 v-for 的行模板子元素', 'UNSUPPORTED_SYNTAX')
    }
    const rowEl = elemChildren[0]
    const vForProp = rowEl.props.find(p => p.rawName === 'v-for')
    if (!vForProp?.exp?.content) fail(rowEl, 'virtual-list 行模板需要 v-for', 'MISSING_BINDING')
    const m = vForProp.exp.content.trim().match(/^([A-Za-z_$][\w$]*)\s+in\s+([A-Za-z_$][\w$]*)$/)
      || vForProp.exp.content.trim().match(/^\(\s*([A-Za-z_$][\w$]*)\s*,\s*([A-Za-z_$][\w$]*)\s*\)\s+in\s+([A-Za-z_$][\w$]*)$/)
    if (!m) fail(vForProp, 'v-for 仅支持 "item in list" 或 "(item, idx) in list"', 'UNSUPPORTED_SYNTAX')
    const itemVar = m[1]
    const idxVar = m.length === 4 ? m[2] : null
    const elemType = listElemType(itemsExpr.type)
    const rowScope = new Map([[itemVar, elemType]])
    if (idxVar) rowScope.set(idxVar, 'int')

    function lowerRowNode(rn) {
      if (rn.tag === 'label') {
        const textInfo = extractTextExpr(rn, rowScope)
        return { kind: 'label', textCode: textInfo.code }
      }
      if (rn.tag === 'button') {
        const textInfo = extractTextExpr(rn, rowScope)
        const variantProp = rn.props.find(p => p.type === 6 && p.name === 'variant')
        const clickProp = rn.props.find(p => p.rawName === '@click')
        const actionCall = clickProp ? parseInlineCall(clickProp.exp.content.trim(), clickProp, rowScope) : null
        return { kind: 'button', textCode: textInfo.code, variant: variantProp?.value?.content ?? 'secondary', actionCall }
      }
      if (rn.tag === 'tool-card') {
        const binds = {}
        const events = {}
        for (const p of rn.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (key === 'v-for') continue
          if (key.startsWith(':')) {
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            binds[key] = transpileExpr(ast, rowScope)
          } else if (key.startsWith('@')) {
            const call = parseInlineCall(p.exp.content.trim(), p, rowScope)
            if (call) events[key] = call
          }
        }
        return { kind: 'tool-card', binds, events }
      }
      if (rn.tag === 'div') {
        const dirProp = rn.props.find(p => p.type === 6 && p.name === 'direction')
        const direction = dirProp?.value?.content ?? 'row'
        const kids = rn.children.filter(c => c.type === 1).map(lowerRowNode)
        return { kind: 'div', direction, children: kids }
      }
      fail(rn, 'virtual-list 行模板暂不支持标签: ' + rn.tag, 'UNKNOWN_TAG')
    }

    const rowTemplate = lowerRowNode(rowEl)
    const slot = nextSlot++
    const vl = {
      slot, id, itemsExpr, elemType, rowHeight, policy, layout, itemVar, idxVar: idxVar || '__rowIdx',
      rowTemplate,
      line: vlNode.loc.start.line, column: vlNode.loc.start.column,
      path: [rootTag, ...groups, 'virtual-list#' + id].join(' > ')
    }
    virtualLists.push(vl)
    return { kind: 'virtual-list', vl }
  }

  function visit(parent, groups) {
    const allowEmpty = parent.tag === 'slot'
    if (!allowEmpty && !parent.children.some(n => n.type === 1)) {
      fail(parent, '容器至少需要一个控件', 'EMPTY_GROUP')
    }
    const out = []
    for (const node of parent.children) {
      if (node.type === 3) continue
      if (node.tag === 'div') {
        let direction = null
        let vIfCode = null
        const layout = resolveNodeClassLayout(node.props, node.tag)
        const dAllowed = containerProps('div')
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (!dAllowed.includes(key)) fail(p, 'div 可用属性 ' + dAllowed.join(', '), 'UNKNOWN_ATTRIBUTE')
          if (readLayoutAttrs(p, key, layout)) continue
          if (key === 'direction') {
            if (p.type !== 6 || !Object.hasOwn(DIRECTION_MAP, p.value?.content)) {
              fail(p, 'div 需要静态 direction="row"、"column"、"row-reverse" 或 "column-reverse"', 'INVALID_DIRECTION')
            }
            direction = p.value.content
          } else if (key === 'v-if') {
            if (!p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            vIfCode = toBooleanExpr(transpileExpr(ast))
          }
        }
        if (direction) {
          layout.direction = direction
        } else if (layout.direction) {
          direction = layout.direction
        } else {
          fail(node, 'div 需要静态 direction="row" 或 "column"（或在 <style> 中指定 flex-direction）', 'INVALID_DIRECTION')
        }
        const children = visit(node, [...groups, direction])
        out.push({ kind: 'div', direction, children, layout, vIfCode, slot: vIfCode ? nextSlot++ : undefined })
        continue
      }
      if (node.tag === 'surface') {
        if (!schema.roots[rootTag].containers.includes('surface')) fail(node, '当前根节点不支持 surface', 'UNKNOWN_TAG')
        const sAllowed = containerProps('surface')
        let id = null
        let variant = 'card'
        let direction = null
        let vIfCode = null
        const layout = resolveNodeClassLayout(node.props, 'surface')
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (!sAllowed.includes(key)) fail(p, 'surface 可用属性 ' + sAllowed.join(', '), 'UNKNOWN_ATTRIBUTE')
          if (readLayoutAttrs(p, key, layout)) continue
          if (key === 'id') {
            id = p.value?.content ?? ''
            if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
            ids.add(id)
          } else if (key === 'variant') {
            const v = p.value?.content
            if (p.type !== 6 || !['panel', 'card', 'well', 'toolbar'].includes(v)) {
              fail(p, 'variant 仅支持 panel | card | well | toolbar', 'INVALID_TOKEN')
            }
            variant = v
          } else if (key === 'direction') {
            const v = p.value?.content
            if (p.type !== 6 || !Object.hasOwn(DIRECTION_MAP, v)) {
              fail(p, 'direction 仅支持 row | column | row-reverse | column-reverse', 'INVALID_TOKEN')
            }
            direction = v
          } else if (key === 'v-if') {
            if (!p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            vIfCode = toBooleanExpr(transpileExpr(ast))
          }
        }
        const finalDir = direction || layout.direction || 'column'
        if (direction) layout.direction = direction
        const children = visit(node, [...groups, 'surface' + (id ? '#' + id : '')])
        const slot = nextSlot++
        const sf = {
          slot, id, variant, direction: finalDir, children, layout, vIfCode,
          line: node.loc.start.line, column: node.loc.start.column,
          path: [rootTag, ...groups, 'surface#' + (id ?? slot)].join(' > ')
        }
        surfaces.push(sf)
        out.push({ kind: 'surface', sf, vIfCode, slot })
        continue
      }
      if (node.tag === 'modal') {
        if (!schema.roots[rootTag].containers.includes('modal')) fail(node, '当前根节点不支持 modal', 'UNKNOWN_TAG')
        const mAllowed = containerProps('modal')
        const layout = resolveNodeClassLayout(node.props, 'modal')
        let transition = 'none', blurExpr = null, windowBackdrop = null
        let id = null
        let titleCode = '""'
        let titleDynamic = false
        let size = 'md'
        let openExpr = null
        let closeHandler = null
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (!mAllowed.includes(key)) fail(p, 'modal 可用属性 ' + mAllowed.join(', '), 'UNKNOWN_ATTRIBUTE')
          if (key === 'id') {
            id = p.value?.content ?? ''
            if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
            ids.add(id)
          } else if (key === 'title') {
            titleCode = javaString(p.value?.content ?? '')
          } else if (key === ':title') {
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            titleCode = transpileExpr(ast).code
            titleDynamic = true
          } else if (key === 'size') {
            const v = p.value?.content
            if (p.type !== 6 || !['sm', 'md', 'lg'].includes(v)) {
              fail(p, 'size 仅支持 sm | md | lg', 'INVALID_TOKEN')
            }
            size = v
          } else if (key === 'transition') {
            transition = p.value?.content
            if (!['none', 'floating'].includes(transition)) fail(p, 'transition 仅支持 none 或 floating', 'INVALID_TOKEN')
          } else if (key === ':window-backdrop') {
            windowBackdrop = transpileExpr(parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1))
            if (windowBackdrop.type !== 'boolean') fail(p, 'window-backdrop 需要布尔值', 'INVALID_TOKEN')
          } else if (key === ':blur-progress') {
            blurExpr = transpileExpr(parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1))
            if (!isNumericKind(blurExpr.type)) fail(p, 'blur-progress 需要数值', 'INVALID_TOKEN')
          } else if (key === ':open') {
            const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
            openExpr = transpileExpr(ast)
          } else if (key === '@close') {
            const raw = p.exp?.content?.trim() ?? ''
            const ast = parseExpr(raw, file, p.loc.start.line - 1, p.loc.start.column - 1)
            if (ast.type === 'AssignmentExpression' && ast.operator === '='
                && ast.left.type === 'Identifier' && refs.has(ast.left.name)) {
              const rhs = transpileExpr(ast.right)
              closeHandler = { kind: 'assign', refName: ast.left.name, rhsCode: rhs.code }
            } else {
              const call = parseInlineCall(raw, p, null)
              if (!call) fail(p, '@close 仅支持 ref = expr 或具名函数调用', 'UNSUPPORTED_SYNTAX')
              closeHandler = { kind: 'call', call }
            }
          }
        }
        if (!openExpr) fail(node, 'modal 缺少 :open', 'MISSING_BINDING')
        if (!closeHandler) fail(node, 'modal 缺少 @close', 'MISSING_BINDING')
        const children = visit(node, [...groups, 'modal' + (id ? '#' + id : '')])
        const slot = nextSlot++
        const mdl = {
          slot, id, titleCode, titleDynamic, size, openExpr, closeHandler, children, layout, transition, blurExpr, windowBackdrop,
          line: node.loc.start.line, column: node.loc.start.column,
          path: [rootTag, ...groups, 'modal#' + (id ?? slot)].join(' > ')
        }
        modals.push(mdl)
        out.push({ kind: 'modal', mdl })
        continue
      }
      if (node.tag === 'virtual-list') {
        if (!schema.roots[rootTag].containers.includes('virtual-list')) fail(node, '当前根节点不支持 virtual-list', 'UNKNOWN_TAG')
        out.push(visitVirtualList(node, groups))
        continue
      }
      if (node.tag === 'slot') {
        if (!schema.roots[rootTag].containers.includes('slot')) fail(node, '当前根节点不支持 slot', 'UNKNOWN_TAG')
        let slotName = 'default'
        for (const p of node.props) {
          const key = p.type === 6 ? p.name : p.rawName
          if (key !== 'name' || p.type !== 6 || !p.value?.content?.trim()) {
            fail(p, 'slot 仅支持静态 name="槽名"', 'UNKNOWN_ATTRIBUTE')
          }
          slotName = p.value.content.trim()
        }
        const children = node.children.some(c => c.type === 1) ? visit(node, [...groups, 'slot#' + slotName]) : []
        const slot = nextSlot++
        const sl = {
          slot, slotName, children,
          line: node.loc.start.line, column: node.loc.start.column,
          path: [rootTag, ...groups, 'slot#' + slotName].join(' > ')
        }
        slotNodes.push(sl)
        out.push({ kind: 'slot', sl })
        continue
      }
      if (node.tag === 'grid') {
        if (!schema.roots[rootTag].containers.includes('grid')) {
          fail(node, '当前根节点不支持 grid', 'UNKNOWN_TAG')
        }
        out.push(visitGrid(node, groups))
        continue
      }
      if (!Object.hasOwn(allowedProps, node.tag)) {
        fail(node, '可用标签 ' + Object.keys(allowedProps).join(', '), 'UNKNOWN_TAG')
      }
      const allowed = allowedProps[node.tag]
      const ctrlSpec = schema.controls[node.tag]
      const seen = new Set()
      let id = null
      let role = null
      let variant = null
      let modeAttr = null
      let sizeAttr = null
      let slotStyleAttr = null
      let columnsAttr = null
      let modelRef = null
      let valueExpr = null
      let changeHandler = null
      let disabledExpr = null, animatedExpr = null, clickSoundExpr = null, disabledItems = null, mutedItems = null
      let actionCall = null
      let itemsExpr = null
      let selectedExpr = null
      let selectHandler = null
      let itemExpr = null
      let showSingleExpr = null, chromeExpr = null
      let fluidExpr = null
      let levelExpr = null
      let entityExpr = null
      let yawExpr = null
      let pitchExpr = null
      let modelExpr = null
      let zoomExpr = null
      let orthoExpr = null
      let titleText = null
      let titleExpr = null
      let seriesExpr = null
      let axesExpr = null
      let yMinExpr = null
      let yMaxExpr = null
      let deltaExpr = null
      let toneExpr = null
      let sparklineExpr = null
      let baselineExpr = null
      let valueExpr2 = null
      let leftLabel = null
      let rightLabel = null
      let levelsAttr = null
      let startAngleAttr = null
      let sweepAngleAttr = null
      let textExpr = null
      let unitText = null
      let vIfCode = null
      const layout = resolveNodeClassLayout(node.props, node.tag)
      for (const p of node.props) {
        const key = p.type === 6 ? p.name : p.rawName
        if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
        if (readLayoutAttrs(p, key, layout)) { seen.add(key); continue }
        if (key === 'id') {
          id = p.value?.content ?? ''
          if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
          ids.add(id)
        } else if (key === 'title' || key === 'left-label' || key === 'right-label' || key === 'unit') {
          const value = p.value?.content ?? ''
          if (key === 'title') titleText = value
          else if (key === 'left-label') leftLabel = value
          else if (key === 'right-label') rightLabel = value
          else unitText = value
        } else if (key === 'levels' || key === 'start-angle' || key === 'sweep-angle') {
          const value = p.value?.content ?? ''
          if (!/^[-+]?\d+(?:\.\d+)?$/.test(value)) fail(p, key + ' 需要数字', 'INVALID_TOKEN')
          if (key === 'levels') levelsAttr = value
          else if (key === 'start-angle') startAngleAttr = value
          else sweepAngleAttr = value
        } else if (key === 'role') {
          if (!rootRoles.includes(p.value?.content)) {
            fail(p, '仅支持 ' + rootRoles.map(r => 'role="' + r + '"').join(' / '))
          }
          role = p.value.content
        } else if (key === 'variant') {
          const allowedVariants = ctrlSpec.attrs.variant.enum
          if (p.type !== 6 || !allowedVariants.includes(p.value?.content)) {
            fail(p, '仅支持 variant=' + allowedVariants.map(v => '"' + v + '"').join(' / '), 'INVALID_TOKEN')
          }
          variant = p.value.content
        } else if (key === 'mode') {
          const allowedModes = ctrlSpec.attrs.mode.enum
          if (p.type !== 6 || !allowedModes.includes(p.value?.content)) {
            fail(p, '仅支持 mode=' + allowedModes.map(v => '"' + v + '"').join(' / '), 'INVALID_TOKEN')
          }
          modeAttr = p.value.content
        } else if (key === 'size') {
          const allowedSizes = ctrlSpec.attrs.size.enum
          if (p.type !== 6 || !allowedSizes.includes(p.value?.content)) {
            fail(p, '仅支持 size=' + allowedSizes.map(v => '"' + v + '"').join(' / '), 'INVALID_TOKEN')
          }
          sizeAttr = p.value.content
        } else if (key === 'slot-style') {
          const allowedStyles = ctrlSpec.attrs['slot-style'].enum
          if (p.type !== 6 || !allowedStyles.includes(p.value?.content)) {
            fail(p, '仅支持 slot-style=' + allowedStyles.map(v => '"' + v + '"').join(' / '), 'INVALID_TOKEN')
          }
          slotStyleAttr = p.value.content
        } else if (key === 'columns') {
          const allowedCols = ctrlSpec.attrs.columns.enum
          if (p.type !== 6 || !allowedCols.includes(p.value?.content)) {
            fail(p, '仅支持 columns=' + allowedCols.map(v => '"' + v + '"').join(' / '), 'INVALID_TOKEN')
          }
          columnsAttr = p.value.content
        } else if (key === ':item') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          itemExpr = transpileExpr(ast)
        } else if (key === ':chrome-visible') {
          chromeExpr = transpileExpr(parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1))
        } else if (key === ':show-single') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          showSingleExpr = transpileExpr(ast)
        } else if (key === ':fluid') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          fluidExpr = transpileExpr(ast)
        } else if (key === ':level') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          levelExpr = transpileExpr(ast)
        } else if (key === ':entity') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          entityExpr = transpileExpr(ast)
        } else if (key === ':yaw') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          yawExpr = transpileExpr(ast)
        } else if (key === ':pitch') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          pitchExpr = transpileExpr(ast)
        } else if (key === ':model') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          modelExpr = transpileExpr(ast)
        } else if (key === ':zoom') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          zoomExpr = transpileExpr(ast)
        } else if (key === ':orthographic') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          orthoExpr = transpileExpr(ast)
        } else if (key === 'v-if') {
          if (!p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          vIfCode = toBooleanExpr(transpileExpr(ast))
        } else if (key === 'v-model') {
          const name = p.exp?.content.trim()
          if (!name || !refs.has(name)) fail(p, 'v-model 需要直接声明的 const 变量并用 Vue ref 初始化', 'INVALID_MODEL')
          const expected = ctrlSpec.model.type
          const actual = refs.get(name).type
          const okType = expected === 'number' ? isNumericKind(actual) : actual === expected
          if (!okType) {
            const msg = expected === 'string' ? '输入框需要字符串 ref'
              : expected === 'boolean' ? '开关或选择框需要布尔 ref' : '滑块需要数值 ref'
            fail(p, msg, 'MODEL_TYPE')
          }
          modelRef = name
        } else if (key === ':value') {
          if (!p.exp?.content.trim()) fail(p, ':value 需要表达式')
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          valueExpr = transpileExpr(ast)
        } else if (key === ':animated' || key === ':click-sound' || key === ':disabled-items' || key === ':muted-items') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          const value = transpileExpr(ast)
          if (key === ':animated' || key === ':click-sound') {
            if (value.type !== 'boolean') fail(p, key + ' 需要布尔值', 'INVALID_TOKEN')
            if (key === ':animated') animatedExpr = value
            else clickSoundExpr = value
          } else {
            if (value.type !== 'list:int' && value.code !== 'List.of()') fail(p, key + ' 需要整数索引列表', 'INVALID_TOKEN')
            if (key === ':disabled-items') disabledItems = value
            else mutedItems = value
          }
        } else if (key === ':disabled') {
          if (!p.exp?.content.trim()) fail(p, ':disabled 需要表达式')
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          disabledExpr = transpileExpr(ast)
        } else if (key === ':items') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          itemsExpr = transpileExpr(ast)
        } else if (key === ':selected') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          selectedExpr = transpileExpr(ast)
        } else if (key === ':title' || key === ':series' || key === ':axes' || key === ':y-min'
            || key === ':y-max' || key === ':delta' || key === ':tone' || key === ':sparkline'
            || key === ':baseline' || key === ':text' || key === ':value') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          const expression = transpileExpr(ast)
          if (key === ':title') titleExpr = expression
          else if (key === ':series') seriesExpr = expression
          else if (key === ':axes') axesExpr = expression
          else if (key === ':y-min') yMinExpr = expression
          else if (key === ':y-max') yMaxExpr = expression
          else if (key === ':delta') deltaExpr = expression
          else if (key === ':tone') toneExpr = expression
          else if (key === ':sparkline') sparklineExpr = expression
          else if (key === ':baseline') baselineExpr = expression
          else if (key === ':text') textExpr = expression
          else valueExpr2 = expression
        } else if (key === '@select') {
          const raw = p.exp?.content?.trim() ?? ''
          const ast = parseExpr(raw, file, p.loc.start.line - 1, p.loc.start.column - 1)
          if (ast.type === 'AssignmentExpression' && ast.operator === '='
              && ast.left.type === 'Identifier' && refs.has(ast.left.name)) {
            const eventScope = new Map([['$event', 'int']])
            const rhs = transpileExpr(ast.right, eventScope)
            selectHandler = { kind: 'assign', refName: ast.left.name, rhsCode: rhs.code }
          } else if (ast.type === 'Identifier' && functions.some(f => f.name === ast.name)) {
            const fn = functions.find(f => f.name === ast.name)
            if (fn.params.length === 1) {
              selectHandler = { kind: 'call', callName: fn.name, argsCode: 'idx' }
            } else if (fn.params.length === 0) {
              selectHandler = { kind: 'call', callName: fn.name, argsCode: '' }
            } else {
              fail(p, '@select 具名函数最多接受 1 个参数: ' + fn.name, 'UNSUPPORTED_SYNTAX')
            }
          } else {
            const call = parseInlineCall(raw, p, new Map([['$event', 'int']]))
            if (call) {
              selectHandler = {
                kind: 'call',
                callName: call.name,
                argsCode: call.argsCode.replace(/\$event/g, 'idx')
              }
            } else {
              fail(p, '@select 仅支持 ref = $event、具名函数或函数调用', 'UNSUPPORTED_SYNTAX')
            }
          }
        } else if (key === '@click') {
          const call = parseInlineCall(p.exp?.content?.trim() ?? '', p, null)
          if (!call) fail(p, 'AOT @click 当前仅支持具名函数调用: ' + (p.exp?.content ?? ''), 'UNSUPPORTED_SYNTAX')
          actionCall = call
        } else if (key === '@input' || key === '@change') {
          const raw = p.exp?.content?.trim() ?? ''
          if (!raw) fail(p, key + ' 需要表达式')
          const evType = ctrlSpec.attrs[key].payload === 'number' ? 'float'
            : ctrlSpec.attrs[key].payload === 'boolean' ? 'boolean' : 'string'
          const ast = parseExpr(raw, file, p.loc.start.line - 1, p.loc.start.column - 1)
          if (ast.type === 'AssignmentExpression' && ast.operator === '='
              && ast.left.type === 'Identifier' && refs.has(ast.left.name)) {
            const rhs = transpileExpr(ast.right, new Map([['$event', evType]]))
            changeHandler = { kind: 'assign', refName: ast.left.name, rhsCode: rhs.code, evType }
          } else if (ast.type === 'Identifier' && functions.some(f => f.name === ast.name)) {
            const fn = functions.find(f => f.name === ast.name)
            changeHandler = { kind: 'call', callName: fn.name, argsCode: fn.params.length ? 'val' : '', evType }
          } else {
            const call = parseInlineCall(raw, p, new Map([['$event', evType]]))
            if (!call) fail(p, key + ' 仅支持 ref = $event 或具名函数调用', 'UNSUPPORTED_SYNTAX')
            changeHandler = { kind: 'call', callName: call.name, argsCode: call.argsCode.replace(/\$event/g, 'val'), evType }
          }
        }
        seen.add(key)
      }
      if (seen.has('v-model') && (seen.has(':value') || seen.has('@input') || seen.has('@change'))) {
        fail(node, 'v-model 与显式绑定不能混用', 'MODEL_CONFLICT')
      }
      for (const [key, attrSpec] of Object.entries(ctrlSpec.attrs)) {
        if (attrSpec.roots && !attrSpec.roots.includes(rootTag)) continue
        if (seen.has('v-model') && attrSpec.requiredWithoutModel) continue
        if ((attrSpec.required || attrSpec.requiredWithoutModel) && !seen.has(key)) {
          fail(node, '缺少 ' + key, 'MISSING_BINDING')
        }
      }
      if (node.children.some(child => child.type === 1)
          || (!ctrlSpec.allowChildren && node.children.length)) {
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
        modeAttr,
        sizeAttr,
        slotStyleAttr,
        columnsAttr,
        modelRef,
        valueExpr,
        changeHandler,
        disabledExpr, animatedExpr, clickSoundExpr, disabledItems, mutedItems,
        actionCall,
        itemsExpr,
        selectedExpr,
        selectHandler,
        itemExpr,
        showSingleExpr, chromeExpr,
        fluidExpr,
        levelExpr,
        entityExpr,
        yawExpr,
        pitchExpr,
        modelExpr,
        zoomExpr,
        orthoExpr,
        titleText,
        titleExpr,
        seriesExpr,
        axesExpr,
        yMinExpr,
        yMaxExpr,
        deltaExpr,
        toneExpr,
        sparklineExpr,
        baselineExpr,
        leftLabel,
        rightLabel,
        levelsAttr,
        startAngleAttr,
        sweepAngleAttr,
        textExpr,
        unitText,
        vIfCode,
        layout,
        textCode: textInfo.code,
        textDynamic: textInfo.dynamic,
        line: node.loc.start.line,
        column: node.loc.start.column,
        path: [rootTag, ...groups, node.tag + '#' + (id ?? slot)].join(' > ')
      }
      controls.push(item)
      out.push({ kind: 'control', item })
    }
    return out
  }

  const layoutTree = visit(root, [])
  function isCondNode(n) {
    return (n.kind === 'control' && !!n.item.vIfCode)
      || ((n.kind === 'div' || n.kind === 'surface') && !!n.vIfCode)
  }
  function nodeVisSlot(n) {
    return n.kind === 'control' ? n.item.slot : n.slot
  }
  const hasRootCond = layoutTree.some(isCondNode)
  const condDivs = []
  function markCondDivs(nodes) {
    for (const n of nodes) {
      if (n.kind === 'div') {
        if (n.children.some(isCondNode)) {
          n.condSlot = nextSlot++
          condDivs.push(n)
        }
        markCondDivs(n.children)
      } else if (n.kind === 'surface') {
        if (n.sf.children.some(isCondNode)) {
          n.sf.condSlot = nextSlot++
          condDivs.push(n.sf)
        }
        markCondDivs(n.sf.children)
      } else if (n.kind === 'modal') {
        markCondDivs(n.mdl.children)
      } else if (n.kind === 'slot') {
        markCondDivs(n.sl.children)
      }
    }
  }
  markCondDivs(layoutTree)
  const hasConditionals = hasRootCond || condDivs.length > 0
  const hasGrid = grids.length > 0
  const eventDrivenGrid = hasGrid && !readsExternalState && ![...propsInfo.fields.values()].some(isListType)
  const hasTabs = controls.some(c => c.tag === 'tabs' || c.tag === 'segmented')
  const hasToggle = controls.some(c => c.tag === 'toggle')
  const hasInput = controls.some(c => c.tag === 'input')
  const hasButton = controls.some(c => c.tag === 'button')
  const hasSlider = controls.some(c => c.tag === 'slider')
  const hasChoice = controls.some(c => c.tag === 'choice')
  const hasDropdown = controls.some(c => c.tag === 'dropdown')
  const hasItemSlot = controls.some(c => c.tag === 'item-slot')
  const hasItemGrid = controls.some(c => c.tag === 'item-grid')
  const hasFluidSlot = controls.some(c => c.tag === 'fluid-slot')
  const hasEntityPreview = controls.some(c => c.tag === 'entity-preview')
  const hasModelPreview = controls.some(c => c.tag === 'model-preview')
  const hasGameHandle = hasItemSlot || hasItemGrid || hasFluidSlot || hasEntityPreview
    || [...propsInfo.fields.values()].some(t => ['ItemHandle', 'list:ItemHandle', 'FluidHandle', 'EntityHandle'].includes(t))
  const hasModelHandle = hasModelPreview
    || [...propsInfo.fields.values()].some(t => t === 'ModelHandle')
  const hasSurface = surfaces.length > 0
  const hasModal = modals.length > 0
  const hasVirtualList = virtualLists.length > 0
  const hasSlot = slotNodes.length > 0
  const hasVLCard = virtualLists.some(vl => containsRowKind(vl.rowTemplate, 'tool-card'))
  const hasVLButton = virtualLists.some(vl => containsRowKind(vl.rowTemplate, 'button'))
  function containsRowKind(node, kind) {
    return node.kind === kind || (node.children && node.children.some(ch => containsRowKind(ch, kind)))
  }

  const imports = new Set([
    'dev.hiore.components.ComponentContext',
    'dev.hiore.components.ComponentTree',
    'dev.hiore.components.IWidgetFactory',
    'dev.hiore.components.LabelOverflow',
    'dev.hiore.components.LiteralText',
    'dev.hiore.components.OreLabel',
    'dev.hiore.components.OreLineChart',
    'dev.hiore.components.OreMetricCard',
    'dev.hiore.components.OreRadarChart',
    'dev.hiore.components.OreBalanceBar',
    'dev.hiore.components.OreRadialGauge',
    'dev.hiore.components.OreWidget',
    'dev.hiore.components.layout.OreLayoutGroup',
    'dev.hiore.components.scene.SceneModel',
    'dev.hiore.layout.LayoutStyle',
    'dev.hiore.theme.OreTheme',
    'dev.hiore.theme.OreTokens',
    'dev.hiore.theme.SizeToken',
    'dev.hiore.theme.Space',
    'dev.hiore.theme.TypeRole',
    'java.util.ArrayList',
    'java.util.IdentityHashMap',
    'java.util.List',
    'java.util.Map',
    'java.util.Objects'
  ])
  if (usesLocale) imports.add('java.util.Locale')
  if (usesInsets) imports.add('dev.hiore.core.geom.Insets')
  if (isHub) imports.add('dev.hiore.api.FitPolicy')
  if (hasButton || hasVLButton) {
    imports.add('dev.hiore.components.ControlSize')
    imports.add('dev.hiore.components.OreButton')
    imports.add('dev.hiore.theme.ButtonVariant')
  }
  if (hasInput) {
    imports.add('dev.hiore.components.InputValidation')
    imports.add('dev.hiore.components.OreTextField')
  }
  if (hasToggle) imports.add('dev.hiore.components.OreToggle')
  if (hasSlider) {
    imports.add('dev.hiore.components.OreSlider')
    imports.add('dev.hiore.components.SliderMode')
  }
  if (hasChoice) {
    imports.add('dev.hiore.components.ChoiceMode')
    imports.add('dev.hiore.components.OreChoiceBox')
  }
  if (hasDropdown) {
    imports.add('dev.hiore.components.DropdownSize')
    imports.add('dev.hiore.components.OreDropdown')
    imports.add('dev.hiore.components.platform.IText')
  }
  if (hasItemSlot || hasItemGrid) {
    imports.add('dev.hiore.components.SlotStyle')
  }
  if (hasItemSlot) imports.add('dev.hiore.components.OreItemSlot')
  if (hasItemGrid) imports.add('dev.hiore.components.OreItemGrid')
  if (hasFluidSlot) imports.add('dev.hiore.components.OreFluidSlot')
  if (hasEntityPreview) imports.add('dev.hiore.components.OreEntityPreview')
  if (hasModelPreview) {
    imports.add('dev.hiore.components.ModelPreviewMode')
    imports.add('dev.hiore.components.OreModelPreview')
  }
  if (hasGameHandle) imports.add('dev.hiore.components.platform.IGameObjectRenderer')
  if (hasModelHandle) imports.add('dev.hiore.components.platform.IModelPreviewHandle')
  if (hasTabs) {
    imports.add('dev.hiore.components.OreTabs')
    imports.add('dev.hiore.components.OreSegmentedControl')
    imports.add('dev.hiore.components.Orientation')
    imports.add('dev.hiore.components.platform.IText')
  }
  if (hasSurface) {
    imports.add('dev.hiore.components.OreSurface')
    imports.add('dev.hiore.components.SurfaceVariant')
  }
  if ([...controls, ...modals, ...surfaces].some(n => hasPanelStyle(n.layout))) {
    for (const type of ['PanelStyle', 'PanelStates', 'MaterialKey', 'BorderKey', 'ShadowKey', 'Radius']) {
      imports.add('dev.hiore.theme.' + type)
    }
  }
  if (hasModal) {
    imports.add('dev.hiore.components.OreModal')
    imports.add('dev.hiore.components.OverlayManager')
  }
  if (hasVirtualList) {
    imports.add('dev.hiore.components.OreVirtualList')
    imports.add('dev.hiore.components.RowHeightPolicy')
    imports.add('java.util.Objects')
  }
  if (hasSlot) {
    imports.add('java.util.HashMap')
  }
  if (hasVLCard) {
    imports.add('dev.hiore.components.OreToolCard')
  }
  if (hasGrid) {
    imports.add('dev.hiore.components.OreScrollPane')
    imports.add('dev.hiore.components.OreToolCard')
    imports.add('dev.hiore.components.ScrollBarPolicy')
    imports.add('java.util.HashMap')
    imports.add('java.util.HashSet')
    imports.add('java.util.Set')
  }

  const lines = []
  lines.push('package ' + pkgName + ';')
  lines.push('')
  for (const imp of [...imports].sort()) {
    lines.push('import ' + imp + ';')
  }
  lines.push('')
  lines.push('/** Generated by HiOre AOT compiler (compile-java.cjs) from ' + path.basename(file) + '. */')
  lines.push('public final class ' + className + ' {')
  lines.push('    public record SourceMeta(String file, int line, int column, String tag, String id, String path) {')
  lines.push('    }')
  lines.push('')

  for (const [recName, fields] of records) {
    const params = [...fields.entries()].map(([k, v]) => javaTypeOf(v) + ' ' + k).join(', ')
    lines.push('    public record ' + recName + '(' + params + ') {')
    lines.push('    }')
    lines.push('')
  }
  for (const [ifaceName, methods] of interfaces) {
    lines.push('    public interface ' + ifaceName + ' {')
    for (const [mName, sig] of methods) {
      const params = sig.params.map(p => javaTypeOf(p.type) + ' ' + p.name).join(', ')
      lines.push('        ' + javaTypeOf(sig.returnType) + ' ' + mName + '(' + params + ');')
    }
    lines.push('    }')
    lines.push('')
  }

  lines.push('    private static final String SOURCE_FILE = ' + javaString(sourceName) + ';')
  if (hasInput) lines.push('    private static final int INPUT_MAX_LENGTH = 64;')
  for (const [name, c] of consts) {
    lines.push('    private static final ' + javaTypeOf(c.type) + ' ' + name + ' = ' + c.initCode + ';')
  }
  lines.push('')

  for (const [pName, pType] of propsInfo.fields) {
    lines.push('    private final ' + javaTypeOf(pType) + ' ' + pName + ';')
  }
  for (const [name, spec] of refs) {
    lines.push('    private ' + javaTypeOf(spec.type) + ' ' + name + ';')
  }
  lines.push('    private ComponentContext context;')
  lines.push('    private ComponentTree activeTree;')
  if (hasSlot) {
    lines.push('    private final Map<String, IWidgetFactory<? extends OreWidget>> slots = new HashMap<>();')
  }
  for (const c of controls) {
    const cls = c.tag === 'label' ? 'OreLabel'
      : c.tag === 'input' ? 'OreTextField'
      : c.tag === 'toggle' ? 'OreToggle'
      : c.tag === 'slider' ? 'OreSlider'
      : c.tag === 'choice' ? 'OreChoiceBox'
      : c.tag === 'dropdown' ? 'OreDropdown'
      : c.tag === 'tabs' ? 'OreTabs'
      : c.tag === 'segmented' ? 'OreSegmentedControl'
      : c.tag === 'item-slot' ? 'OreItemSlot'
      : c.tag === 'item-grid' ? 'OreItemGrid'
      : c.tag === 'fluid-slot' ? 'OreFluidSlot'
      : c.tag === 'entity-preview' ? 'OreEntityPreview'
      : c.tag === 'model-preview' ? 'OreModelPreview'
      : c.tag === 'line-chart' ? 'OreLineChart'
      : c.tag === 'metric-card' ? 'OreMetricCard'
      : c.tag === 'radar-chart' ? 'OreRadarChart'
      : c.tag === 'balance-bar' ? 'OreBalanceBar'
      : c.tag === 'radial-gauge' ? 'OreRadialGauge'
      : 'OreButton'
    lines.push('    private ' + cls + ' w' + c.slot + ';')
    if (c.tag === 'label' || c.tag === 'button' || c.tag === 'input') {
      lines.push('    private String lastText' + c.slot + ' = "";')
    }
    if (c.tag === 'item-grid') {
      lines.push('    private List<IGameObjectRenderer.IItemHandle> lastGridItems' + c.slot + ' = List.of();')
    }
  }
  for (const sf of surfaces) {
    lines.push('    private OreSurface sf' + sf.slot + ';')
  }
  for (const mdl of modals) {
    lines.push('    private OreModal modal' + mdl.slot + ';')
    lines.push('    private boolean lastOpen' + mdl.slot + ';')
  }
  for (const vl of virtualLists) {
    lines.push('    private OreVirtualList<' + javaTypeOf(vl.elemType) + '> vl' + vl.slot + ';')
    lines.push('    private List<' + javaTypeOf(vl.elemType) + '> lastItems' + vl.slot + ' = List.of();')
  }
  for (const g of grids) {
    lines.push('    private OreScrollPane scroll' + g.slot + ';')
    lines.push('    private OreLayoutGroup gridContent' + g.slot + ';')
    if (g.vForCard) {
      lines.push('    private final Map<String, OreToolCard> cardPool = new HashMap<>();')
      lines.push('    private final List<String> lastCardOrder = new ArrayList<>();')
      lines.push('    private int toolCardsCreated;')
      lines.push('    private int toolCardsMoved;')
      lines.push('    private int toolCardsRemoved;')
    }
    if (g.emptyLabel) {
      lines.push('    private OreLabel emptyLabel' + g.emptyLabel.slot + ';')
      lines.push('    private OreLayoutGroup emptyWrap' + g.emptyLabel.slot + ';')
      lines.push('    private boolean lastEmptyVisible' + g.emptyLabel.slot + ';')
    }
  }
  if (hasRootCond) {
    lines.push('    private OreLayoutGroup rootBody;')
    lines.push('    private final List<OreWidget> rootSlots = new ArrayList<>(' + layoutTree.length + ');')
  }
  for (const dNode of condDivs) {
    lines.push('    private OreLayoutGroup condGroup' + dNode.condSlot + ';')
    lines.push('    private final List<OreWidget> condSlots' + dNode.condSlot + ' = new ArrayList<>(' + dNode.children.length + ');')
  }
  for (const c of controls) {
    if (c.vIfCode) {
      lines.push('    private boolean lastVis' + c.slot + ';')
    }
  }
  for (const dNode of condDivs) {
    if (dNode.vIfCode) {
      lines.push('    private boolean lastVis' + dNode.slot + ';')
    }
  }
  for (const n of layoutTree) {
    if ((n.kind === 'div' || n.kind === 'surface') && n.vIfCode && !condDivs.includes(n) && !condDivs.includes(n.sf)) {
      lines.push('    private boolean lastVis' + nodeVisSlot(n) + ';')
    }
  }
  lines.push('    private final List<OreWidget> widgets = new ArrayList<>(' + controls.length + ');')
  lines.push('    private final Map<OreWidget, SourceMeta> meta = new IdentityHashMap<>();')
  lines.push('    private final Map<OreWidget, String> rawTexts = new IdentityHashMap<>();')
  lines.push('    private final Map<OreWidget, TypeRole> roles = new IdentityHashMap<>();')
  lines.push('')

  const ctorParams = [...propsInfo.fields.entries()].map(([k, v]) => javaTypeOf(v) + ' ' + k).join(', ')
  lines.push('    public ' + className + '(' + ctorParams + ') {')
  for (const [pName] of propsInfo.fields) {
    lines.push('        this.' + pName + ' = ' + pName + ';')
  }
  for (const [name, spec] of refs) {
    lines.push('        this.' + name + ' = ' + spec.initCode + ';')
  }
  lines.push('    }')
  lines.push('')

  if (hasSlot) {
    lines.push('    public ' + className + ' slot(String name, IWidgetFactory<? extends OreWidget> factory) {')
    lines.push('        this.slots.put(name, factory);')
    lines.push('        return this;')
    lines.push('    }')
    lines.push('')
  }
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
    if (comp.isBlock) {
      lines.push(...comp.bodyLines)
    } else {
      lines.push('        return ' + comp.code + ';')
    }
    lines.push('    }')
    lines.push('')
  }
  for (const code of methodCodes) {
    lines.push(code)
    lines.push('')
  }

  if (text.includes('||')) {
    lines.push('    private static String __or(String a, String b) {')
    lines.push('        return a == null || a.isEmpty() ? b : a;')
    lines.push('    }')
    lines.push('')
  }

  for (const recName of neededJsonParsers) {
    emitJsonParser(lines, recName, records.get(recName))
  }

  lines.push('    public SceneModel scene() {')
  lines.push('        return scene(theme());')
  lines.push('    }')
  lines.push('')
  lines.push('    public SceneModel scene(OreTheme activeTheme) {')
  if (hasRootCond) {
    lines.push('        List<IWidgetFactory<? extends OreWidget>> entries = new ArrayList<>(1);')
    lines.push('        entries.add(ctx -> {')
    lines.push('            this.context = ctx;')
    lines.push('            this.rootBody = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM);')
    lines.push('            this.rootBody.style().flexGrow(1);')
    lines.push('            this.rootSlots.clear();')
    for (const node of layoutTree) {
      lines.push('            this.rootSlots.add(' + emitNodeExpr(node, false) + ');')
    }
    lines.push('            syncConditionals(true);')
    lines.push('            return this.rootBody;')
    lines.push('        });')
  } else {
    lines.push('        List<IWidgetFactory<? extends OreWidget>> entries = new ArrayList<>(' + layoutTree.length + ');')
    for (const node of layoutTree) {
      lines.push('        entries.add(ctx -> {')
      lines.push('            this.context = ctx;')
      lines.push('            return ' + emitNodeExpr(node, false) + ';')
      lines.push('        });')
    }
  }
  if (isHub) {
    lines.push('        return new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT,')
    lines.push('                activeTheme, Space.LG, Space.SM, entries).withFit(FitPolicy.CONTAIN, Space.SM);')
  } else {
    lines.push('        return new SceneModel(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH,')
    lines.push(standalone
      ? '                activeTheme, Space.NONE, Space.NONE, entries).withTransparentRoot();'
      : '                activeTheme, Space.MD, Space.SM, entries);')
  }
  lines.push('    }')
  lines.push('')

  function firstRoleInDiv(divNode) {
    for (const ch of divNode.children) {
      if (ch.kind === 'control' && ch.item.role) return ch.item.role
    }
    return ''
  }

  function emitNodeExpr(node, inRow) {
    if (node.kind === 'div') {
      const fRole = isHub ? javaString(firstRoleInDiv(node)) : '""'
      const rowLike = isRowDir(node.direction)
      if (node.condSlot !== undefined) {
        return 'buildCondGroup' + node.condSlot + '(ctx, ' + inRow + ', ' + fRole + ', '
          + javaString(node.direction) + ', List.of('
          + node.children.map(ch => emitNodeExpr(ch, rowLike)).join(', ')
          + '))'
      }
      const baseExpr = 'buildGroup' + (rowLike ? 'Row' : 'Column')
        + '(ctx, ' + inRow + ', ' + fRole + ', List.of('
        + node.children.map(ch => emitNodeExpr(ch, rowLike)).join(', ')
        + '))'
      if (node.layout && Object.keys(node.layout).length > 0) {
        if (node.slot === undefined) node.slot = nextSlot++
        return 'buildStyledDiv' + node.slot + '(ctx, ' + baseExpr + ')'
      }
      return baseExpr
    }
    if (node.kind === 'surface') {
      return 'buildSurface' + node.sf.slot + '(ctx, ' + inRow + ')'
    }
    if (node.kind === 'modal') {
      return 'buildModal' + node.mdl.slot + '(ctx)'
    }
    if (node.kind === 'virtual-list') {
      return 'buildVirtualList' + node.vl.slot + '(ctx)'
    }
    if (node.kind === 'slot') {
      return 'buildSlot' + node.sl.slot + '(ctx)'
    }
    if (node.kind === 'grid') {
      return 'buildGrid' + node.grid.slot + '(ctx)'
    }
    return 'buildControl' + node.item.slot + '(ctx, ' + inRow + ')'
  }

  function hasDivDir(rowTarget) {
    const check = n => {
      if (n.kind === 'div') return (isRowDir(n.direction) === rowTarget) || n.children.some(check)
      if (n.kind === 'surface') return n.sf.children.some(check)
      if (n.kind === 'modal') return n.mdl.children.some(check)
      if (n.kind === 'slot') return n.sl.children.some(check)
      return false
    }
    return check
  }
  const needsRow = layoutTree.some(hasDivDir(true))
  const needsCol = layoutTree.some(hasDivDir(false))

  if (needsRow) {
    lines.push('    private OreLayoutGroup buildGroupRow(ComponentContext ctx, boolean inRow, String firstRole, List<OreWidget> children) {')
    lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);')
    if (isHub) {
      lines.push('        group.style().alignItems(LayoutStyle.Align.CENTER);')
      lines.push('        group.style().height("title".equals(firstRole) ? Space.XXL.value() : SizeToken.TAB_HEIGHT_LG.value());')
    } else {
      lines.push('        if (inRow) group.style().flexGrow(1);')
    }
    lines.push('        for (OreWidget child : children) group.addChild(child);')
    lines.push('        return group;')
    lines.push('    }')
    lines.push('')
  }
  if (needsCol) {
    lines.push('    private OreLayoutGroup buildGroupColumn(ComponentContext ctx, boolean inRow, String firstRole, List<OreWidget> children) {')
    lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM);')
    lines.push('        if (inRow) group.style().flexGrow(1);')
    lines.push('        for (OreWidget child : children) group.addChild(child);')
    lines.push('        return group;')
    lines.push('    }')
    lines.push('')
  }

  // Unprefixed CSS styles the primary part. State overrides inherit the other three tokens.
  function emitPanels(name, tag, layout) {
    if (!hasPanelStyle(layout)) return
    const parts = schema.css.panelParts[tag]
    const ref = (type, value) => value ? 'new ' + type + '(' + javaString(value) + ')' : 'null'
    function fields(part, state) {
      const tokens = {}
      for (const [key, value] of Object.entries(layout)) {
        const [target, variant, family] = key.includes('.') ? key.split('.') : ['', '', key]
        if ((target || parts[0]) === part && variant === state && ['radius', 'material', 'border', 'shadow'].includes(family)) {
          tokens[family] = value
        }
      }
      return tokens
    }
    function stylesFor(part, track = false) {
      const normal = { ...(track ? fields('track', '') : {}), ...fields(part, '') }
      return ['', 'hover', 'pressed', 'disabled', 'focused'].map(state => {
        const overrides = { ...(track ? fields('track', state) : {}), ...fields(part, state) }
        if (!Object.keys(overrides).length && !(track && !state)) return 'null'
        const { radius, material, border, shadow } = { ...normal, ...overrides }
        return 'new PanelStyle(' + [radius ? 'Radius.' + radius.toUpperCase() : 'null',
          ref('MaterialKey', material), ref('BorderKey', border), ref('ShadowKey', shadow)].join(', ') + ')'
      })
    }
    if (tag === 'segmented' && Object.keys(layout).some(key => key.startsWith('label.'))) {
      const defaults = { normal: 'text-muted', selected: 'text-primary', muted: 'text-disabled', disabled: 'text-disabled' }
      const colors = Object.entries(defaults).map(([state, fallback]) =>
        'dev.hiore.theme.ColorRole.' + (layout['label.' + state + '.color'] || fallback).toUpperCase().replaceAll('-', '_'))
      lines.push('        ' + name + '.setLabelColors(' + colors.join(', ') + ');')
    }
    const dual = tag === 'toggle' && Object.keys(layout).some(key => key.startsWith('track-'))
    for (const part of parts) {
      if (part === 'track-on' || part === 'track-off') continue
      if (part === 'track' && dual) {
        const tracks = ['track-off', 'track-on'].map(p => 'new PanelStates(' + stylesFor(p, true).join(', ') + ')')
        lines.push('        ' + name + '.setTrackStates(' + tracks.join(', ') + ');')
        continue
      }
      const styles = stylesFor(part)
      if (styles.every(s => s === 'null')) continue
      const method = name + '.set' + part[0].toUpperCase() + part.slice(1)
      const args = styles.slice(1).every(s => s === 'null') ? 'Style(' + styles[0] : 'States(new PanelStates(' + styles.join(', ') + ')'
      lines.push('        ' + method + args + ');')
    }
  }

  function emitSegmentOptions(c, indent) {
    const widget = indent + 'this.w' + c.slot
    if (c.disabledExpr) lines.push(widget + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
    if (c.animatedExpr) lines.push(widget + '.setAnimated(' + c.animatedExpr.code + ');')
    if (c.clickSoundExpr) lines.push(widget + '.setClickSoundEnabled(' + c.clickSoundExpr.code + ');')
    if (c.disabledItems) lines.push(widget + '.setDisabledItems(' + c.disabledItems.code + ');')
    if (c.mutedItems) lines.push(widget + '.setMutedItems(' + c.mutedItems.code + ');')
  }

  // Emit container layout helpers for styled divs, surfaces, modals, virtual lists, and slots.
  const styledDivs = []
  function collectStyledDivs(nodes) {
    for (const n of nodes) {
      if (n.kind === 'div') {
        if (n.layout && Object.keys(n.layout).length > 0 && n.condSlot === undefined) {
          if (n.slot === undefined) n.slot = nextSlot++
          styledDivs.push(n)
        }
        collectStyledDivs(n.children)
      } else if (n.kind === 'surface') {
        collectStyledDivs(n.sf.children)
      } else if (n.kind === 'modal') {
        collectStyledDivs(n.mdl.children)
      } else if (n.kind === 'slot') {
        collectStyledDivs(n.sl.children)
      }
    }
  }
  collectStyledDivs(layoutTree)
  for (const dNode of styledDivs) {
    lines.push('    private OreLayoutGroup buildStyledDiv' + dNode.slot + '(ComponentContext ctx, OreLayoutGroup group) {')
    emitLayoutStmts(lines, 'group', dNode.layout, '        ', true)
    lines.push('        return group;')
    lines.push('    }')
    lines.push('')
  }

  for (const sf of surfaces) {
    const vEnum = 'SurfaceVariant.' + sf.variant.toUpperCase()
    const dEnum = DIRECTION_MAP[sf.direction] || 'LayoutStyle.Direction.COLUMN'
    lines.push('    private OreWidget buildSurface' + sf.slot + '(ComponentContext ctx, boolean inRow) {')
    lines.push('        OreSurface surface = new OreSurface(ctx, ' + vEnum + ');')
    lines.push('        surface.style().direction(' + dEnum + ').gap(ctx.theme().space(Space.SM));')
    emitPanels('surface', 'surface', sf.layout)
    if (sf.layout && Object.keys(sf.layout).length > 0) {
      emitLayoutStmts(lines, 'surface', sf.layout, '        ', false)
    }
    lines.push('        if (inRow && surface.style().flexGrow() == 0f) surface.style().flexGrow(1);')
    lines.push('        this.sf' + sf.slot + ' = surface;')
    if (sf.condSlot !== undefined) {
      const sfGap = sf.layout?.gap ? SPACE_MAP[sf.layout.gap] : (sf.layout?.gapToken || 'Space.SM')
      lines.push('        this.condGroup' + sf.condSlot + ' = new OreLayoutGroup(ctx, ' + dEnum + ').gap(' + sfGap + ');')
      lines.push('        this.condSlots' + sf.condSlot + '.clear();')
      for (const ch of sf.children) {
        lines.push('        this.condSlots' + sf.condSlot + '.add(' + emitNodeExpr(ch, isRowDir(sf.direction)) + ');')
      }
      lines.push('        surface.addChild(this.condGroup' + sf.condSlot + ');')
    } else {
      for (const ch of sf.children) {
        lines.push('        surface.addChild(' + emitNodeExpr(ch, isRowDir(sf.direction)) + ');')
      }
    }
    lines.push('        return surface;')
    lines.push('    }')
    lines.push('')
  }

  for (const mdl of modals) {
    const wTok = mdl.size === 'sm' ? 'SizeToken.MODAL_W_SM'
      : mdl.size === 'lg' ? 'SizeToken.SCENE_WIDE' : 'SizeToken.MODAL_W_MD'
    const hTok = mdl.size === 'sm' ? 'SizeToken.SCROLL_HEIGHT'
      : mdl.size === 'lg' ? 'SizeToken.HUB_HEIGHT' : 'SizeToken.TAB_STRIP_WIDTH'
    lines.push('    private OreWidget buildModal' + mdl.slot + '(ComponentContext ctx) {')
    lines.push('        OreLayoutGroup body = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM).padding(Space.SM);')
    for (const ch of mdl.children) {
      lines.push('        body.addChild(' + emitNodeExpr(ch, false) + ');')
    }
    lines.push('        this.modal' + mdl.slot + ' = new OreModal(ctx, new LiteralText(' + mdl.titleCode + '), body, ' + wTok + '.value(), ' + hTok + '.value());')
    emitPanels('this.modal' + mdl.slot, 'modal', mdl.layout)
    if (mdl.transition === 'floating') lines.push('        this.modal' + mdl.slot + '.setTransition(dev.hiore.theme.LayerTransition.FLOATING);')
    lines.push('        this.modal' + mdl.slot + '.setOnClose(() -> {')
    if (mdl.closeHandler.kind === 'assign') {
      lines.push('            this.' + mdl.closeHandler.refName + ' = ' + mdl.closeHandler.rhsCode + ';')
      lines.push('            syncBindings();')
    } else {
      lines.push('            ' + mdl.closeHandler.call.name + '(' + mdl.closeHandler.call.argsCode + ');')
    }
    lines.push('        });')
    lines.push('        this.lastOpen' + mdl.slot + ' = false;')
    lines.push('        return this.modal' + mdl.slot + ';')
    lines.push('    }')
    lines.push('')
  }

  function emitVLRowNode(rn, ctxVar, indent) {
    if (rn.kind === 'label') {
      return 'new OreLabel(' + ctxVar + ', new LiteralText(' + rn.textCode + '), TypeRole.LABEL, LabelOverflow.ELLIPSIS, SizeToken.TOOL_WIDTH.value())'
    }
    if (rn.kind === 'button') {
      const vExpr = rn.variant === 'primary' ? 'ButtonVariant.PRIMARY'
        : rn.variant === 'danger' ? 'ButtonVariant.DANGER'
        : rn.variant === 'ghost' ? 'ButtonVariant.GHOST' : 'ButtonVariant.SECONDARY'
      const body = rn.actionCall ? '() -> { flushInputs(); ' + rn.actionCall.name + '(' + rn.actionCall.argsCode + '); }' : '() -> {}'
      return 'new OreButton(' + ctxVar + ', ' + vExpr + ', ControlSize.SM, new LiteralText(' + rn.textCode + '), ' + body + ')'
    }
    if (rn.kind === 'tool-card') {
      const evOpen = rn.events['@open'] ? '() -> { flushInputs(); ' + rn.events['@open'].name + '(' + rn.events['@open'].argsCode + '); }' : 'null'
      const evToggle = rn.events['@toggle'] ? '() -> { flushInputs(); ' + rn.events['@toggle'].name + '(' + rn.events['@toggle'].argsCode + '); }' : 'null'
      return 'new OreToolCard(' + ctxVar + ', ' + rn.binds[':id'].code + ', new LiteralText(' + rn.binds[':name'].code + '), new LiteralText(' + rn.binds[':detail'].code + '), null, ' + rn.binds[':can-open'].code + ', ' + evOpen + ', ' + evToggle + ')'
    }
    if (rn.kind === 'div') {
      const dir = rn.direction === 'row' ? 'ROW' : 'COLUMN'
      return 'new OreLayoutGroup(' + ctxVar + ', LayoutStyle.Direction.' + dir + ').gap(Space.SM)'
    }
    return 'new OreLayoutGroup(' + ctxVar + ', LayoutStyle.Direction.ROW)'
  }

  for (const vl of virtualLists) {
    const policyEnum = vl.policy === 'estimated' ? 'RowHeightPolicy.ESTIMATED' : 'RowHeightPolicy.FIXED'
    const rhTok = ROW_HEIGHT_MAP[vl.rowHeight]
    const elemJava = javaTypeOf(vl.elemType)
    lines.push('    private OreWidget buildVirtualList' + vl.slot + '(ComponentContext ctx) {')
    lines.push('        List<' + elemJava + '> initial = List.copyOf(' + vl.itemsExpr.code + ');')
    lines.push('        this.lastItems' + vl.slot + ' = initial;')
    lines.push('        this.vl' + vl.slot + ' = new OreVirtualList<' + elemJava + '>(ctx, ' + policyEnum + ', ' + rhTok + '.value(), initial, (rowCtx, ' + vl.itemVar + ') -> {')
    if (vl.rowTemplate.kind === 'div') {
      const dir = vl.rowTemplate.direction === 'row' ? 'ROW' : 'COLUMN'
      lines.push('            OreLayoutGroup row = new OreLayoutGroup(rowCtx, LayoutStyle.Direction.' + dir + ').gap(Space.SM);')
      for (const ch of vl.rowTemplate.children) {
        lines.push('            row.addChild(' + emitVLRowNode(ch, 'rowCtx', '            ') + ');')
      }
      lines.push('            return row;')
    } else if (vl.rowTemplate.kind === 'label') {
      lines.push('            OreLayoutGroup row = new OreLayoutGroup(rowCtx, LayoutStyle.Direction.ROW).padding(Space.XS);')
      lines.push('            row.style().alignItems(LayoutStyle.Align.CENTER);')
      lines.push('            row.addChild(' + emitVLRowNode(vl.rowTemplate, 'rowCtx', '            ') + ');')
      lines.push('            return row;')
    } else {
      lines.push('            return ' + emitVLRowNode(vl.rowTemplate, 'rowCtx', '            ') + ';')
    }
    lines.push('        });')
    lines.push('        this.vl' + vl.slot + '.style().height(SizeToken.SCROLL_HEIGHT.value()).flexGrow(1);')
    emitLayoutStmts(lines, 'this.vl' + vl.slot, vl.layout, '        ', false)
    lines.push('        return this.vl' + vl.slot + ';')
    lines.push('    }')
    lines.push('')
  }

  for (const sl of slotNodes) {
    lines.push('    private OreWidget buildSlot' + sl.slot + '(ComponentContext ctx) {')
    lines.push('        IWidgetFactory<? extends OreWidget> factory = this.slots.get(' + javaString(sl.slotName) + ');')
    lines.push('        if (factory != null) {')
    lines.push('            OreWidget provided = factory.create(ctx);')
    lines.push('            if (provided != null) return provided;')
    lines.push('        }')
    if (sl.children.length === 1) {
      lines.push('        return ' + emitNodeExpr(sl.children[0], false) + ';')
    } else {
      lines.push('        OreLayoutGroup fallback = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM);')
      for (const ch of sl.children) {
        lines.push('        fallback.addChild(' + emitNodeExpr(ch, false) + ');')
      }
      lines.push('        return fallback;')
    }
    lines.push('    }')
    lines.push('')
  }

  for (const dNode of condDivs) {
    const dir = DIRECTION_MAP[dNode.direction] || 'LayoutStyle.Direction.COLUMN'
    lines.push('    private OreLayoutGroup buildCondGroup' + dNode.condSlot + '(ComponentContext ctx, boolean inRow, String firstRole, String dirName, List<OreWidget> children) {')
    lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, ' + dir + ').gap(Space.SM);')
    if (isHub && isRowDir(dNode.direction)) {
      lines.push('        group.style().alignItems(LayoutStyle.Align.CENTER);')
      lines.push('        group.style().height("title".equals(firstRole) ? Space.XXL.value() : SizeToken.TAB_HEIGHT_LG.value());')
    } else {
      lines.push('        if (inRow) group.style().flexGrow(1);')
    }
    emitLayoutStmts(lines, 'group', dNode.layout, '        ', true)
    lines.push('        this.condGroup' + dNode.condSlot + ' = group;')
    lines.push('        this.condSlots' + dNode.condSlot + '.clear();')
    lines.push('        this.condSlots' + dNode.condSlot + '.addAll(children);')
    lines.push('        return group;')
    lines.push('    }')
    lines.push('')
  }

  if (hasConditionals) {
    lines.push('    private void syncConditionals(boolean force) {')
    lines.push('        boolean changed = force;')
    const emittedVis = new Set()
    function emitVisCheck(slotNum, code) {
      if (emittedVis.has(slotNum)) return
      emittedVis.add(slotNum)
      lines.push('        boolean vis' + slotNum + ' = ' + code + ';')
      lines.push('        if (vis' + slotNum + ' != this.lastVis' + slotNum + ') { changed = true; this.lastVis' + slotNum + ' = vis' + slotNum + '; }')
    }
    for (const c of controls) {
      if (c.vIfCode) emitVisCheck(c.slot, c.vIfCode)
    }
    for (const n of layoutTree) {
      if ((n.kind === 'div' || n.kind === 'surface') && n.vIfCode) emitVisCheck(nodeVisSlot(n), n.vIfCode)
    }
    for (const dNode of condDivs) {
      if (dNode.vIfCode) emitVisCheck(dNode.slot, dNode.vIfCode)
      for (const ch of dNode.children || []) {
        if ((ch.kind === 'div' || ch.kind === 'surface') && ch.vIfCode) emitVisCheck(nodeVisSlot(ch), ch.vIfCode)
      }
    }
    lines.push('        if (!changed) return;')
    if (hasRootCond) {
      lines.push('        if (this.rootBody != null) {')
      lines.push('            for (OreWidget existing : List.copyOf(this.rootBody.children())) this.rootBody.removeChild(existing);')
      layoutTree.forEach((n, idx) => {
        if (isCondNode(n)) {
          lines.push('            if (vis' + nodeVisSlot(n) + ') this.rootBody.addChild(this.rootSlots.get(' + idx + '));')
        } else {
          lines.push('            this.rootBody.addChild(this.rootSlots.get(' + idx + '));')
        }
      })
      lines.push('            this.rootBody.markDirty();')
      lines.push('        }')
    }
    for (const dNode of condDivs) {
      lines.push('        if (this.condGroup' + dNode.condSlot + ' != null) {')
      lines.push('            for (OreWidget existing : List.copyOf(this.condGroup' + dNode.condSlot + '.children())) this.condGroup' + dNode.condSlot + '.removeChild(existing);')
      dNode.children.forEach((n, idx) => {
        if (isCondNode(n)) {
          lines.push('            if (vis' + nodeVisSlot(n) + ') this.condGroup' + dNode.condSlot + '.addChild(this.condSlots' + dNode.condSlot + '.get(' + idx + '));')
        } else {
          lines.push('            this.condGroup' + dNode.condSlot + '.addChild(this.condSlots' + dNode.condSlot + '.get(' + idx + '));')
        }
      })
      lines.push('            this.condGroup' + dNode.condSlot + '.markDirty();')
      lines.push('        }')
    }
    lines.push('        if (this.activeTree != null) this.activeTree.invalidate();')
    lines.push('    }')
    lines.push('')
  }

  for (const g of grids) {
    const metaExpr = 'new SourceMeta(SOURCE_FILE, ' + g.line + ', ' + g.column + ', "grid", '
      + javaString(g.id) + ', ' + javaString(g.path) + ')'
    lines.push('    private OreWidget buildGrid' + g.slot + '(ComponentContext ctx) {')
    lines.push('        this.gridContent' + g.slot + ' = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM).padding(Space.XS);')
    lines.push('        this.scroll' + g.slot + ' = new OreScrollPane(ctx, this.gridContent' + g.slot + ', ScrollBarPolicy.AUTO);')
    lines.push('        this.scroll' + g.slot + '.style().height(0).flexGrow(1);')
    lines.push('        this.meta.put(this.scroll' + g.slot + ', ' + metaExpr + ');')
    lines.push('        syncGrid' + g.slot + '(true);')
    lines.push('        return this.scroll' + g.slot + ';')
    lines.push('    }')
    lines.push('')
    emitSyncGrid(lines, g)
  }

  for (const c of controls) {
    const idLit = c.id === null ? '""' : javaString(c.id)
    const metaExpr = 'new SourceMeta(SOURCE_FILE, ' + c.line + ', ' + c.column + ', '
      + javaString(c.tag) + ', ' + idLit + ', ' + javaString(c.path) + ')'
    lines.push('    private OreWidget buildControl' + c.slot + '(ComponentContext ctx, boolean inRow) {')
    if (c.tag === 'label') {
      const roleExpr = c.role === 'display' ? 'TypeRole.DISPLAY'
        : c.role === 'title' ? 'TypeRole.TITLE'
        : c.role === 'heading' ? 'TypeRole.HEADING'
        : isHub ? 'TypeRole.LABEL' : 'TypeRole.BODY'
      lines.push('        String initText = ' + c.textCode + ';')
      lines.push('        this.lastText' + c.slot + ' = initText;')
      if (isHub) {
        if (c.role === 'title' || c.role === 'display') {
          lines.push('        int width = SizeToken.MODAL_OK_W.value();')
        } else if (c.role === 'heading') {
          lines.push('        int width = SizeToken.TOOL_WIDTH.value();')
        } else {
          lines.push('        int width = SizeToken.SCENE_EXTRA_WIDE.value();')
        }
      } else {
        lines.push('        int width = Math.max(SizeToken.MODAL_OK_W.value(),')
        lines.push('                SizeToken.TABVIEW_DEFAULT_WIDTH.value() - Space.MD.value() * 2);')
      }
      lines.push('        this.w' + c.slot + ' = new OreLabel(ctx, new LiteralText(initText), ' + roleExpr
        + ', LabelOverflow.ELLIPSIS, width);')
      if (isHub && c.role === 'heading') {
        lines.push('        this.w' + c.slot + '.style().flexGrow(1);')
      }
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.rawTexts.put(this.w' + c.slot + ', initText);')
      lines.push('        this.roles.put(this.w' + c.slot + ', ' + roleExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'input') {
      lines.push('        this.lastText' + c.slot + ' = this.' + c.modelRef + ';')
      lines.push('        this.w' + c.slot + ' = new OreTextField(ctx, InputValidation.TEXT, INPUT_MAX_LENGTH);')
      lines.push('        this.w' + c.slot + '.setText(this.' + c.modelRef + ');')
      if (isHub) {
        lines.push('        this.w' + c.slot + '.style().width(0).flexGrow(1);')
      }
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'toggle') {
      lines.push('        this.w' + c.slot + ' = new OreToggle(ctx);')
      if (c.modelRef) {
        lines.push('        this.w' + c.slot + '.setOn(this.' + c.modelRef + ');')
        lines.push('        this.w' + c.slot + '.setOnChanged(on -> {')
        lines.push('            this.' + c.modelRef + ' = on;')
        lines.push('            syncBindings();')
        lines.push('        });')
      } else {
        lines.push('        this.w' + c.slot + '.setOn(' + toBooleanExpr(c.valueExpr) + ');')
        lines.push('        this.w' + c.slot + '.setOnChanged(val -> {')
        lines.push('            flushInputs();')
        if (c.changeHandler.kind === 'assign') {
          lines.push('            this.' + c.changeHandler.refName + ' = ' + c.changeHandler.rhsCode.replace(/\$event/g, 'val') + ';')
          lines.push('            syncBindings();')
        } else {
          lines.push('            ' + c.changeHandler.callName + '(' + c.changeHandler.argsCode + ');')
        }
        lines.push('        });')
      }
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      }
      emitPanels('this.w' + c.slot, c.tag, c.layout)
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'slider') {
      const modeExpr = c.modeAttr === 'discrete' ? 'SliderMode.DISCRETE_TICKS' : 'SliderMode.CONTINUOUS'
      lines.push('        this.w' + c.slot + ' = new OreSlider(ctx, ' + modeExpr + ');')
      const initVal = c.modelRef ? 'this.' + c.modelRef : c.valueExpr.code
      const initKind = c.modelRef ? refs.get(c.modelRef).type : c.valueExpr.type
      const toFloat = expr => initKind === 'float' ? expr : '(float) (' + expr + ')'
      lines.push('        this.w' + c.slot + '.setValue(' + toFloat(initVal) + ');')
      lines.push('        this.w' + c.slot + '.setOnChanged(val -> {')
      lines.push('            flushInputs();')
      if (c.modelRef) {
        const refKind = refs.get(c.modelRef).type
        const cast = refKind === 'int' ? 'Math.round(val)' : refKind === 'double' ? '(double) val' : 'val'
        lines.push('            this.' + c.modelRef + ' = ' + cast + ';')
        lines.push('            syncBindings();')
      } else if (c.changeHandler.kind === 'assign') {
        lines.push('            this.' + c.changeHandler.refName + ' = ' + c.changeHandler.rhsCode.replace(/\$event/g, 'val') + ';')
        lines.push('            syncBindings();')
      } else {
        lines.push('            ' + c.changeHandler.callName + '(' + c.changeHandler.argsCode + ');')
      }
      lines.push('        });')
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      }
      emitPanels('this.w' + c.slot, c.tag, c.layout)
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'choice') {
      const modeExpr = c.modeAttr === 'radio' ? 'ChoiceMode.RADIO_SINGLE' : 'ChoiceMode.CHECKBOX_MULTI'
      lines.push('        this.w' + c.slot + ' = new OreChoiceBox(ctx, ' + modeExpr + ');')
      const initVal = c.modelRef ? 'this.' + c.modelRef : toBooleanExpr(c.valueExpr)
      lines.push('        this.w' + c.slot + '.setSelected(' + initVal + ');')
      lines.push('        this.w' + c.slot + '.setOnChanged(val -> {')
      lines.push('            flushInputs();')
      if (c.modelRef) {
        lines.push('            this.' + c.modelRef + ' = val;')
        lines.push('            syncBindings();')
      } else if (c.changeHandler.kind === 'assign') {
        lines.push('            this.' + c.changeHandler.refName + ' = ' + c.changeHandler.rhsCode.replace(/\$event/g, 'val') + ';')
        lines.push('            syncBindings();')
      } else {
        lines.push('            ' + c.changeHandler.callName + '(' + c.changeHandler.argsCode + ');')
      }
      lines.push('        });')
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      }
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'dropdown') {
      const sizeExpr = c.sizeAttr === 'compact' ? 'DropdownSize.COMPACT'
        : c.sizeAttr === 'full' ? 'DropdownSize.FULL_WIDTH' : 'DropdownSize.STANDARD'
      lines.push('        List<String> items = ' + c.itemsExpr.code + ';')
      lines.push('        List<IText> labels = new ArrayList<>(items.size());')
      lines.push('        for (String item : items) labels.add(new LiteralText(item));')
      lines.push('        this.w' + c.slot + ' = new OreDropdown(ctx, ' + sizeExpr + ', labels);')
      lines.push('        int sel = ' + c.selectedExpr.code + ';')
      lines.push('        if (sel >= 0 && sel < labels.size()) this.w' + c.slot + '.select(sel);')
      lines.push('        this.w' + c.slot + '.setOnSelect(idx -> {')
      lines.push('            flushInputs();')
      if (c.selectHandler.kind === 'assign') {
        lines.push('            this.' + c.selectHandler.refName + ' = ' + c.selectHandler.rhsCode.replace(/\$event/g, 'idx') + ';')
        lines.push('            syncBindings();')
      } else {
        lines.push('            ' + c.selectHandler.callName + '(' + c.selectHandler.argsCode + ');')
      }
      lines.push('        });')
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      }
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'tabs' || c.tag === 'segmented') {
      lines.push('        List<String> items = ' + c.itemsExpr.code + ';')
      lines.push('        List<IText> labels = new ArrayList<>(items.size());')
      lines.push('        for (String item : items) labels.add(new LiteralText(item));')
      if (c.tag === 'segmented') {
        lines.push('        this.w' + c.slot + ' = new OreSegmentedControl(ctx, Orientation.HORIZONTAL, labels);')
        emitSegmentOptions(c, '        ')
      } else {
        lines.push('        this.w' + c.slot + ' = new OreTabs(ctx, Orientation.HORIZONTAL, labels);')
        lines.push('        this.w' + c.slot + '.setSizing(OreTabs.TabSizing.EQUAL);')
        lines.push('        this.w' + c.slot + '.style().width(SizeToken.PANEL_MIN_WIDTH.value()).height(SizeToken.TAB_HEIGHT_LG.value()).flexShrink(0);')
      }
      lines.push('        int sel = ' + c.selectedExpr.code + ';')
      lines.push('        if (sel >= 0 && sel < labels.size()) this.w' + c.slot + '.select(sel);')
      lines.push('        this.w' + c.slot + '.setOnSelect(idx -> {')
      lines.push('            flushInputs();')
      if (c.selectHandler.kind === 'assign') {
        lines.push('            this.' + c.selectHandler.refName + ' = ' + c.selectHandler.rhsCode.replace(/\$event/g, 'idx') + ';')
        lines.push('            syncBindings();')
      } else {
        lines.push('            ' + c.selectHandler.callName + '(' + c.selectHandler.argsCode + ');')
      }
      lines.push('        });')
      emitPanels('this.w' + c.slot, c.tag, c.layout)
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'button') {
      const variantExpr = c.variant === 'primary' ? 'ButtonVariant.PRIMARY'
        : c.variant === 'danger' ? 'ButtonVariant.DANGER'
        : c.variant === 'ghost' ? 'ButtonVariant.GHOST'
        : 'ButtonVariant.SECONDARY'
      lines.push('        String initText = ' + c.textCode + ';')
      lines.push('        this.lastText' + c.slot + ' = initText;')
      lines.push('        this.w' + c.slot + ' = new OreButton(ctx, ' + variantExpr
        + ', ControlSize.MD, new LiteralText(initText), () -> {')
      lines.push('            flushInputs();')
      if (c.actionCall) lines.push('            ' + c.actionCall.name + '(' + c.actionCall.argsCode + ');')
      lines.push('        });')
      if (c.disabledExpr) {
        lines.push('        this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      }
      if (isHub) {
        lines.push('        this.w' + c.slot + '.style().width(SizeToken.TAB_WIDTH_SM.value());')
      } else {
        lines.push('        if (inRow) this.w' + c.slot + '.style().flexGrow(1);')
      }
      emitPanels('this.w' + c.slot, c.tag, c.layout)
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.rawTexts.put(this.w' + c.slot + ', initText);')
      lines.push('        this.roles.put(this.w' + c.slot + ', TypeRole.LABEL);')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'line-chart') {
      lines.push('        this.w' + c.slot + ' = new OreLineChart(ctx);')
      if (c.seriesExpr) lines.push('        this.w' + c.slot + '.setSeries(' + c.seriesExpr.code + ');')
      if (c.yMinExpr && c.yMaxExpr) lines.push('        this.w' + c.slot + '.yRange(' + c.yMinExpr.code + ', ' + c.yMaxExpr.code + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'metric-card') {
      const title = c.titleExpr ? c.titleExpr.code : javaString(c.titleText || '')
      const value = c.valueExpr ? c.valueExpr.code : '""'
      lines.push('        this.w' + c.slot + ' = new OreMetricCard(ctx, new LiteralText(' + title + '), new LiteralText(' + value + '));')
      if (c.deltaExpr || c.toneExpr) {
        const delta = c.deltaExpr ? 'new LiteralText(' + c.deltaExpr.code + ')' : 'null'
        const tone = c.toneExpr ? 'dev.hiore.components.DeltaTone.valueOf(String.valueOf(' + c.toneExpr.code + ').toUpperCase())' : 'dev.hiore.components.DeltaTone.NEUTRAL'
        lines.push('        this.w' + c.slot + '.update(new LiteralText(' + value + '), ' + delta + ', ' + tone + ');')
      }
      if (c.sparklineExpr) lines.push('        this.w' + c.slot + '.setSparkline(' + c.sparklineExpr.code + ', ctx.theme().color(dev.hiore.theme.ColorRole.ACCENT_DEFAULT));')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'radar-chart') {
      lines.push('        this.w' + c.slot + ' = new OreRadarChart(ctx);')
      if (c.seriesExpr) lines.push('        this.w' + c.slot + '.setSeries(' + c.seriesExpr.code + ');')
      if (c.levelsAttr) lines.push('        this.w' + c.slot + '.setLevels(' + c.levelsAttr + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'balance-bar') {
      lines.push('        this.w' + c.slot + ' = new OreBalanceBar(ctx);')
      if (c.valueExpr) lines.push('        this.w' + c.slot + '.setValue((float) (' + c.valueExpr.code + '));')
      if (c.baselineExpr) lines.push('        this.w' + c.slot + '.setBaseline((float) (' + c.baselineExpr.code + '));')
      if (c.leftLabel || c.rightLabel) lines.push('        this.w' + c.slot + '.setLabels(' + (c.leftLabel ? 'new LiteralText(' + javaString(c.leftLabel) + ')' : 'null') + ', ' + (c.rightLabel ? 'new LiteralText(' + javaString(c.rightLabel) + ')' : 'null') + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'radial-gauge') {
      lines.push('        this.w' + c.slot + ' = new OreRadialGauge(ctx);')
      if (c.valueExpr) lines.push('        this.w' + c.slot + '.setValue((float) (' + c.valueExpr.code + '));')
      if (c.startAngleAttr || c.sweepAngleAttr) lines.push('        this.w' + c.slot + '.setAngles(' + (c.startAngleAttr || '180') + 'f, ' + (c.sweepAngleAttr || '180') + 'f);')
      if (c.textExpr || c.unitText) lines.push('        this.w' + c.slot + '.setText(' + (c.textExpr ? 'new LiteralText(' + c.textExpr.code + ')' : 'null') + ', ' + (c.unitText ? 'new LiteralText(' + javaString(c.unitText) + ')' : 'null') + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'item-slot') {
      const styleExpr = SLOT_STYLE_MAP[c.slotStyleAttr || 'standard']
      lines.push('        this.w' + c.slot + ' = new OreItemSlot(ctx, ' + styleExpr + ');')
      if (c.itemExpr) lines.push('        this.w' + c.slot + '.setItem(' + c.itemExpr.code + ');')
      if (c.actionCall) {
        lines.push('        this.w' + c.slot + '.setOnClick(() -> {')
        lines.push('            flushInputs();')
        lines.push('            ' + c.actionCall.name + '(' + c.actionCall.argsCode + ');')
        lines.push('        });')
      }
      if (c.chromeExpr) lines.push('        this.w' + c.slot + '.setChromeVisible(' + toBooleanExpr(c.chromeExpr) + ');')
      if (c.showSingleExpr) lines.push('        this.w' + c.slot + '.setShowSingleCount(' + toBooleanExpr(c.showSingleExpr) + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'item-grid') {
      const cols = c.columnsAttr || '9'
      const styleExpr = SLOT_STYLE_MAP[c.slotStyleAttr || 'standard']
      lines.push('        this.w' + c.slot + ' = new OreItemGrid(ctx, ' + cols + ', ' + styleExpr + ');')
      lines.push('        List<IGameObjectRenderer.IItemHandle> initItems = ' + c.itemsExpr.code + ';')
      lines.push('        this.lastGridItems' + c.slot + ' = initItems == null ? List.of() : List.copyOf(initItems);')
      lines.push('        this.w' + c.slot + '.setItems(this.lastGridItems' + c.slot + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'fluid-slot') {
      const lvl = c.levelExpr.type === 'float' || c.levelExpr.type === 'Float'
        ? c.levelExpr.code : '(float) (' + c.levelExpr.code + ')'
      lines.push('        this.w' + c.slot + ' = new OreFluidSlot(ctx);')
      if (c.fluidExpr) lines.push('        this.w' + c.slot + '.setFluid(' + c.fluidExpr.code + ');')
      lines.push('        this.w' + c.slot + '.setLevel(' + lvl + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'entity-preview') {
      lines.push('        this.w' + c.slot + ' = new OreEntityPreview(ctx);')
      if (c.entityExpr) lines.push('        this.w' + c.slot + '.setEntity(' + c.entityExpr.code + ');')
      if (c.yawExpr || c.pitchExpr) {
        const y = c.yawExpr ? (c.yawExpr.type === 'float' || c.yawExpr.type === 'Float' ? c.yawExpr.code : '(float) (' + c.yawExpr.code + ')') : '0f'
        const p = c.pitchExpr ? (c.pitchExpr.type === 'float' || c.pitchExpr.type === 'Float' ? c.pitchExpr.code : '(float) (' + c.pitchExpr.code + ')') : '0f'
        lines.push('        this.w' + c.slot + '.setView(' + y + ', ' + p + ');')
      }
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    } else if (c.tag === 'model-preview') {
      const mExpr = MODEL_MODE_MAP[c.modeAttr || 'free']
      lines.push('        this.w' + c.slot + ' = new OreModelPreview(ctx);')
      lines.push('        this.w' + c.slot + '.setMode(' + mExpr + ');')
      if (c.modelExpr) lines.push('        this.w' + c.slot + '.setModel(' + c.modelExpr.code + ');')
      if (c.zoomExpr) {
        const z = c.zoomExpr.type === 'float' || c.zoomExpr.type === 'Float' ? c.zoomExpr.code : '(float) (' + c.zoomExpr.code + ')'
        lines.push('        this.w' + c.slot + '.setZoom(' + z + ');')
      }
      if (c.orthoExpr) lines.push('        this.w' + c.slot + '.setOrthographic(' + toBooleanExpr(c.orthoExpr) + ');')
      emitLayoutStmts(lines, 'this.w' + c.slot, c.layout, '        ', false)
      lines.push('        this.meta.put(this.w' + c.slot + ', ' + metaExpr + ');')
      lines.push('        this.widgets.add(this.w' + c.slot + ');')
      lines.push('        return this.w' + c.slot + ';')
    }
    lines.push('    }')
    lines.push('')
  }

  lines.push('    private ' + (eventDrivenGrid ? 'boolean' : 'void') + ' flushInputs() {')
  if (eventDrivenGrid) lines.push('        boolean changed = false;')
  for (const c of controls) {
    if (c.tag === 'input' && c.modelRef) {
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            String next = this.w' + c.slot + '.text();')
      lines.push('            if (!next.equals(this.lastText' + c.slot + ')) {')
      lines.push('                this.lastText' + c.slot + ' = next;')
      lines.push('                this.' + c.modelRef + ' = next;')
      if (eventDrivenGrid) lines.push('                changed = true;')
      lines.push('            }')
      lines.push('        }')
    }
  }
  if (eventDrivenGrid) lines.push('        return changed;')
  lines.push('    }')
  lines.push('')
  lines.push('    public void sync(ComponentTree tree) {')
  lines.push('        this.activeTree = tree;')
  if (eventDrivenGrid) {
    lines.push('        syncBindings(flushInputs());')
  } else {
    lines.push('        flushInputs();')
    lines.push('        syncBindings();')
  }
  lines.push('    }')
  lines.push('')
  lines.push('    private void syncBindings() {')
  if (eventDrivenGrid) {
    lines.push('        syncBindings(true);')
    lines.push('    }')
    lines.push('')
    lines.push('    private void syncBindings(boolean refreshGrids) {')
  }
  for (const c of controls) {
    if (c.tag === 'input' && c.modelRef) {
      lines.push('        if (this.w' + c.slot + ' != null && !this.w' + c.slot + '.text().equals(this.' + c.modelRef + ')) {')
      lines.push('            this.w' + c.slot + '.setText(this.' + c.modelRef + ');')
      lines.push('            this.lastText' + c.slot + ' = this.' + c.modelRef + ';')
      lines.push('        }')
    } else if (c.tag === 'toggle') {
      const current = c.modelRef ? 'this.' + c.modelRef : toBooleanExpr(c.valueExpr)
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            this.w' + c.slot + '.setOn(' + current + ');')
      if (c.disabledExpr) lines.push('            this.w' + c.slot + '.setEnabled(!(' + toBooleanExpr(c.disabledExpr) + '));')
      lines.push('        }')
    } else if (c.tag === 'slider') {
      const valExpr = c.modelRef ? 'this.' + c.modelRef : c.valueExpr.code
      const valKind = c.modelRef ? refs.get(c.modelRef).type : c.valueExpr.type
      const valFloat = valKind === 'float' ? valExpr : '(float) (' + valExpr + ')'
      lines.push('        if (this.w' + c.slot + ' != null && Math.abs(this.w' + c.slot + '.value() - ' + valFloat + ') > 0.0001f) {')
      lines.push('            this.w' + c.slot + '.setValue(' + valFloat + ');')
      lines.push('        }')
      if (c.disabledExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        lines.push('            boolean active = !(' + toBooleanExpr(c.disabledExpr) + ');')
        lines.push('            if (this.w' + c.slot + '.isEnabled() != active) this.w' + c.slot + '.setEnabled(active);')
        lines.push('        }')
      }
    } else if (c.tag === 'choice') {
      const valExpr = c.modelRef ? 'this.' + c.modelRef : toBooleanExpr(c.valueExpr)
      lines.push('        if (this.w' + c.slot + ' != null && this.w' + c.slot + '.isSelected() != (' + valExpr + ')) {')
      lines.push('            this.w' + c.slot + '.setSelected(' + valExpr + ');')
      lines.push('        }')
      if (c.disabledExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        lines.push('            boolean active = !(' + toBooleanExpr(c.disabledExpr) + ');')
        lines.push('            if (this.w' + c.slot + '.isEnabled() != active) this.w' + c.slot + '.setEnabled(active);')
        lines.push('        }')
      }
    } else if (c.tag === 'dropdown') {
      lines.push('        if (this.w' + c.slot + ' != null && this.w' + c.slot + '.selected() != ' + c.selectedExpr.code + ') {')
      lines.push('            this.w' + c.slot + '.select(' + c.selectedExpr.code + ');')
      lines.push('        }')
      if (c.disabledExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        lines.push('            boolean active = !(' + toBooleanExpr(c.disabledExpr) + ');')
        lines.push('            if (this.w' + c.slot + '.isEnabled() != active) this.w' + c.slot + '.setEnabled(active);')
        lines.push('        }')
      }
    } else if (c.tag === 'segmented') {
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            this.w' + c.slot + '.setItems(' + c.itemsExpr.code + ');')
      emitSegmentOptions(c, '            ')
      lines.push('            this.w' + c.slot + '.select(' + c.selectedExpr.code + ');')
      lines.push('        }')
    } else if (c.tag === 'tabs') {
      lines.push('        if (this.w' + c.slot + ' != null && this.w' + c.slot + '.selected() != ' + c.selectedExpr.code + ') {')
      lines.push('            this.w' + c.slot + '.select(' + c.selectedExpr.code + ');')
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
        lines.push('            boolean active = !(' + toBooleanExpr(c.disabledExpr) + ');')
        lines.push('            if (!active && this.activeTree != null && this.activeTree.focused() == this.w' + c.slot + ') {')
        lines.push('                this.activeTree.clearFocus();')
        lines.push('            }')
        lines.push('            if (this.w' + c.slot + '.isEnabled() != active) {')
        lines.push('                this.w' + c.slot + '.setEnabled(active);')
        lines.push('            }')
        lines.push('        }')
      }
    } else if (c.tag === 'item-slot') {
      if (c.itemExpr || c.showSingleExpr || c.chromeExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        if (c.itemExpr) lines.push('            this.w' + c.slot + '.setItem(' + c.itemExpr.code + ');')
        if (c.chromeExpr) lines.push('            this.w' + c.slot + '.setChromeVisible(' + toBooleanExpr(c.chromeExpr) + ');')
        if (c.showSingleExpr) lines.push('            this.w' + c.slot + '.setShowSingleCount(' + toBooleanExpr(c.showSingleExpr) + ');')
        lines.push('        }')
      }
    } else if (c.tag === 'item-grid') {
      lines.push('        if (this.w' + c.slot + ' != null) {')
      lines.push('            List<IGameObjectRenderer.IItemHandle> nextItems = ' + c.itemsExpr.code + ';')
      lines.push('            List<IGameObjectRenderer.IItemHandle> snap = nextItems == null ? List.of() : List.copyOf(nextItems);')
      lines.push('            if (!Objects.equals(snap, this.lastGridItems' + c.slot + ')) {')
      lines.push('                this.lastGridItems' + c.slot + ' = snap;')
      lines.push('                this.w' + c.slot + '.setItems(snap);')
      lines.push('            }')
      lines.push('        }')
    } else if (c.tag === 'fluid-slot') {
      const lvl = c.levelExpr.type === 'float' || c.levelExpr.type === 'Float'
        ? c.levelExpr.code : '(float) (' + c.levelExpr.code + ')'
      lines.push('        if (this.w' + c.slot + ' != null) {')
      if (c.fluidExpr) lines.push('            this.w' + c.slot + '.setFluid(' + c.fluidExpr.code + ');')
      lines.push('            this.w' + c.slot + '.setLevel(' + lvl + ');')
      lines.push('        }')
    } else if (c.tag === 'entity-preview') {
      if (c.entityExpr || c.yawExpr || c.pitchExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        if (c.entityExpr) lines.push('            this.w' + c.slot + '.setEntity(' + c.entityExpr.code + ');')
        if (c.yawExpr || c.pitchExpr) {
          const y = c.yawExpr ? (c.yawExpr.type === 'float' || c.yawExpr.type === 'Float' ? c.yawExpr.code : '(float) (' + c.yawExpr.code + ')') : 'this.w' + c.slot + '.yaw()'
          const p = c.pitchExpr ? (c.pitchExpr.type === 'float' || c.pitchExpr.type === 'Float' ? c.pitchExpr.code : '(float) (' + c.pitchExpr.code + ')') : 'this.w' + c.slot + '.pitch()'
          lines.push('            this.w' + c.slot + '.setView(' + y + ', ' + p + ');')
        }
        lines.push('        }')
      }
    } else if (c.tag === 'model-preview') {
      if (c.modelExpr || c.zoomExpr || c.orthoExpr) {
        lines.push('        if (this.w' + c.slot + ' != null) {')
        if (c.modelExpr) lines.push('            this.w' + c.slot + '.setModel(' + c.modelExpr.code + ');')
        if (c.zoomExpr) {
          const z = c.zoomExpr.type === 'float' || c.zoomExpr.type === 'Float' ? c.zoomExpr.code : '(float) (' + c.zoomExpr.code + ')'
          lines.push('            this.w' + c.slot + '.setZoom(' + z + ');')
        }
        if (c.orthoExpr) lines.push('            this.w' + c.slot + '.setOrthographic(' + toBooleanExpr(c.orthoExpr) + ');')
        lines.push('        }')
      }
    }
  }
  for (const mdl of modals) {
    lines.push('        if (this.modal' + mdl.slot + ' != null) {')
    if (mdl.windowBackdrop) lines.push('            this.modal' + mdl.slot + '.setWindowBackdrop(' + mdl.windowBackdrop.code + ');')
    if (mdl.blurExpr) {
      const blur = mdl.blurExpr.type === 'double' ? '(float) (' + mdl.blurExpr.code + ')' : mdl.blurExpr.code
      lines.push('            this.modal' + mdl.slot + '.setBlurProgress(' + blur + ');')
    }
    lines.push('            boolean shouldOpen = ' + toBooleanExpr(mdl.openExpr) + ';')
    lines.push('            if (shouldOpen != this.lastOpen' + mdl.slot + ') {')
    lines.push('                this.lastOpen' + mdl.slot + ' = shouldOpen;')
    lines.push('                if (shouldOpen) {')
    lines.push('                    if (this.activeTree != null && !this.modal' + mdl.slot + '.isOpen()) this.activeTree.overlayManager().push(this.modal' + mdl.slot + ', OverlayManager.Layer.MODAL);')
    lines.push('                    this.modal' + mdl.slot + '.setOpen(true);')
    lines.push('                } else {')
    lines.push('                    this.modal' + mdl.slot + '.setOpen(false);')
    lines.push('                }')
    lines.push('            }')
    lines.push('        }')
  }
  for (const vl of virtualLists) {
    lines.push('        if (this.vl' + vl.slot + ' != null) {')
    lines.push('            List<' + javaTypeOf(vl.elemType) + '> nextItems = ' + vl.itemsExpr.code + ';')
    lines.push('            if (!Objects.equals(nextItems, this.lastItems' + vl.slot + ')) {')
    lines.push('                this.lastItems' + vl.slot + ' = List.copyOf(nextItems);')
    lines.push('                this.vl' + vl.slot + '.setItems(this.lastItems' + vl.slot + ');')
    lines.push('            }')
    lines.push('        }')
  }
  for (const g of grids) {
    lines.push('        ' + (eventDrivenGrid ? 'if (refreshGrids) ' : '') + 'syncGrid' + g.slot + '(false);')
  }
  if (hasConditionals) {
    lines.push('        syncConditionals(false);')
  }
  lines.push('    }')
  lines.push('')

  lines.push('    public OreWidget control(String id) {')
  for (const c of controls) {
    if (c.id) {
      lines.push('        if (' + javaString(c.id) + '.equals(id)) return this.w' + c.slot + ';')
    }
  }
  for (const g of grids) {
    lines.push('        if (' + javaString(g.id) + '.equals(id)) return this.scroll' + g.slot + ';')
  }
  for (const vl of virtualLists) {
    lines.push('        if (' + javaString(vl.id) + '.equals(id)) return this.vl' + vl.slot + ';')
  }
  for (const sf of surfaces) {
    if (sf.id) lines.push('        if (' + javaString(sf.id) + '.equals(id)) return this.sf' + sf.slot + ';')
  }
  for (const mdl of modals) {
    if (mdl.id) lines.push('        if (' + javaString(mdl.id) + '.equals(id)) return this.modal' + mdl.slot + ';')
  }
  lines.push('        throw new IllegalArgumentException("Unknown control id: " + id);')
  lines.push('    }')
  lines.push('')

  if (hasButton) {
    lines.push('    public OreButton button(boolean primary) {')
    for (const c of controls) {
      if (c.tag === 'button') {
        lines.push('        if (' + (c.variant === 'primary') + ' == primary) return this.w' + c.slot + ';')
      }
    }
    lines.push('        throw new IllegalArgumentException("Missing button primary=" + primary);')
    lines.push('    }')
    lines.push('')
  }

  lines.push('    public List<OreLabel> labels() {')
  lines.push('        List<OreLabel> out = new ArrayList<>();')
  for (const c of controls) {
    if (c.tag === 'label') lines.push('        if (this.w' + c.slot + ' != null && this.w' + c.slot + '.parent() != null) out.add(this.w' + c.slot + ');')
  }
  for (const g of grids) {
    if (g.emptyLabel) {
      lines.push('        if (this.emptyLabel' + g.emptyLabel.slot + ' != null && this.emptyLabel' + g.emptyLabel.slot + '.parent() != null) out.add(this.emptyLabel' + g.emptyLabel.slot + ');')
    }
  }
  lines.push('        return out;')
  lines.push('    }')
  lines.push('')

  if (hasGrid) {
    const primaryGrid = grids[0]
    const tabsCtrl = controls.find(c => c.tag === 'tabs')
    const inputCtrl = controls.find(c => c.tag === 'input')
    lines.push('    public OreToolCard cardFor(String id) {')
    lines.push('        return this.cardPool.get(id);')
    lines.push('    }')
    lines.push('')
    lines.push('    public int visibleCardCount() {')
    lines.push('        return this.cardPool.size();')
    lines.push('    }')
    lines.push('')
    lines.push('    public List<String> cardOrder() {')
    lines.push('        return List.copyOf(this.lastCardOrder);')
    lines.push('    }')
    lines.push('')
    if (tabsCtrl) {
      lines.push('    public OreTabs filterTabs() {')
      lines.push('        return this.w' + tabsCtrl.slot + ';')
      lines.push('    }')
      lines.push('')
    }
    if (inputCtrl) {
      lines.push('    public OreTextField searchInput() {')
      lines.push('        return this.w' + inputCtrl.slot + ';')
      lines.push('    }')
      lines.push('')
    }
    lines.push('    public int toolCardsCreated() {')
    lines.push('        return this.toolCardsCreated;')
    lines.push('    }')
    lines.push('')
    lines.push('    public int toolCardsMoved() {')
    lines.push('        return this.toolCardsMoved;')
    lines.push('    }')
    lines.push('')
    lines.push('    public int toolCardsRemoved() {')
    lines.push('        return this.toolCardsRemoved;')
    lines.push('    }')
    lines.push('')
    lines.push('    public void resetCounters() {')
    lines.push('        this.toolCardsCreated = 0;')
    lines.push('        this.toolCardsMoved = 0;')
    lines.push('        this.toolCardsRemoved = 0;')
    lines.push('    }')
    lines.push('')
    for (const event of ['toggle', 'open']) {
      const ev = primaryGrid.vForCard?.events['@' + event]
      if (!ev) continue
      lines.push('    public void ' + event + 'Card(String key) {')
      lines.push('        OreToolCard card = this.cardPool.get(key);')
      lines.push('        if (card == null' + (event === 'open' ? ' || !card.isEnabled()' : '') + ') return;')
      lines.push('        flushInputs();')
      lines.push('        ' + ev.name + '(' + (ev.argsCode ? 'card.toolId()' : '') + ');')
      lines.push('    }')
      lines.push('')
    }
  }

  lines.push('    public List<OreWidget> controls() {')
  lines.push('        return List.copyOf(this.widgets);')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, SourceMeta> sourceLocations() {')
  lines.push('        Map<OreWidget, SourceMeta> active = new IdentityHashMap<>();')
  lines.push('        for (var entry : this.meta.entrySet()) {')
  if (hasGrid) {
    lines.push('            if (entry.getKey().parent() != null && !"grid".equals(entry.getValue().tag())) {')
  } else {
    lines.push('            if (entry.getKey().parent() != null) {')
  }
  lines.push('                active.put(entry.getKey(), entry.getValue());')
  lines.push('            }')
  lines.push('        }')
  lines.push('        return active;')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, String> rawTexts() {')
  lines.push('        Map<OreWidget, String> active = new IdentityHashMap<>();')
  lines.push('        for (var entry : this.rawTexts.entrySet()) {')
  lines.push('            if (entry.getKey().parent() != null) {')
  lines.push('                active.put(entry.getKey(), entry.getValue());')
  lines.push('            }')
  lines.push('        }')
  lines.push('        return active;')
  lines.push('    }')
  lines.push('')
  lines.push('    public Map<OreWidget, TypeRole> roles() {')
  lines.push('        Map<OreWidget, TypeRole> active = new IdentityHashMap<>();')
  lines.push('        for (var entry : this.roles.entrySet()) {')
  lines.push('            if (entry.getKey().parent() != null) {')
  lines.push('                active.put(entry.getKey(), entry.getValue());')
  lines.push('            }')
  lines.push('        }')
  lines.push('        return active;')
  lines.push('    }')
  lines.push('')
  lines.push('    public ComponentContext context() {')
  lines.push('        return this.context;')
  lines.push('    }')
  lines.push('}')
  return lines.join('\n') + '\n'
}

function emitSyncGrid(lines, g) {
  const card = g.vForCard
  const empty = g.emptyLabel
  lines.push('    private void syncGrid' + g.slot + '(boolean force) {')
  lines.push('        if (this.gridContent' + g.slot + ' == null) return;')
  if (card) {
    lines.push('        List<' + javaTypeOf(card.elemType) + '> items = ' + card.listExpr + ';')
    lines.push('        List<String> nextKeys = new ArrayList<>(items.size());')
    lines.push('        Set<String> keep = new HashSet<>(items.size() * 2 + 1);')
    lines.push('        Map<String, Integer> prevIdx = new HashMap<>(this.lastCardOrder.size() * 2 + 1);')
    lines.push('        for (int i = 0; i < this.lastCardOrder.size(); i++) {')
    lines.push('            prevIdx.put(this.lastCardOrder.get(i), i);')
    lines.push('        }')
    lines.push('        List<OreToolCard> orderedCards = new ArrayList<>(items.size());')
    lines.push('        for (int i = 0; i < items.size(); i++) {')
    lines.push('            ' + javaTypeOf(card.elemType) + ' ' + card.itemVar + ' = items.get(i);')
    lines.push('            String key = ' + card.binds[':key'].code + ';')
    lines.push('            nextKeys.add(key);')
    lines.push('            if (!keep.add(key)) throw new IllegalArgumentException("Duplicate card key: " + key);')
    lines.push('            OreToolCard widget = this.cardPool.get(key);')
    lines.push('            String __cardId = ' + card.binds[':id'].code + ';')
    lines.push('            LiteralText __title = new LiteralText(' + card.binds[':name'].code + ');')
    lines.push('            LiteralText __detail = new LiteralText(' + card.binds[':detail'].code + ');')
    lines.push('            boolean __pinned = ' + card.binds[':pinned'].code + ';')
    const openCall = card.events['@open']
    const toggleCall = card.events['@toggle']
    const action = call => '() -> { flushInputs(); ' + call.name + '(' + call.argsCode + '); }'
    lines.push('            Runnable __open = (' + card.binds[':can-open'].code + ') ? ' + action(openCall) + ' : null;')
    lines.push('            Runnable __toggle = ' + action(toggleCall) + ';')
    lines.push('            if (widget != null && !widget.toolId().equals(__cardId)) {')
    lines.push('                this.meta.remove(widget);')
    lines.push('                widget.updateActions(null, null);')
    lines.push('                this.toolCardsRemoved++;')
    lines.push('                widget = null;')
    lines.push('                force = true;')
    lines.push('            }')
    lines.push('            if (widget == null) {')
    lines.push('                widget = new OreToolCard(this.context, __cardId, __title, __detail, null, __pinned, __open, __toggle);')
    lines.push('                this.cardPool.put(key, widget);')
    lines.push('                this.meta.put(widget, new SourceMeta(SOURCE_FILE, ' + card.line + ', ' + card.column
      + ', "tool-card", __cardId, ' + javaString(card.path) + ' + "#" + __cardId));')
    lines.push('                this.toolCardsCreated++;')
    lines.push('            } else {')
    lines.push('                widget.updateContent(__title, __detail);')
    lines.push('                widget.setPinned(__pinned);')
    lines.push('                widget.updateActions(__open, __toggle);')
    lines.push('                Integer old = prevIdx.get(key);')
    lines.push('                if (old != null && old != i) this.toolCardsMoved++;')
    lines.push('            }')
    lines.push('            orderedCards.add(widget);')
    lines.push('        }')
    lines.push('        for (String oldKey : List.copyOf(this.cardPool.keySet())) {')
    lines.push('            if (!keep.contains(oldKey)) {')
    lines.push('                OreToolCard removed = this.cardPool.remove(oldKey);')
    lines.push('                this.meta.remove(removed);')
    lines.push('                removed.updateActions(null, null);')
    lines.push('                if (removed.parent() != null) removed.parent().removeChild(removed);')
    lines.push('                this.toolCardsRemoved++;')
    lines.push('            }')
    lines.push('        }')
  }
  if (empty) {
    lines.push('        boolean emptyNow = ' + empty.condCode + ';')
  }
  const changeExpr = card && empty
    ? 'force || !nextKeys.equals(this.lastCardOrder) || emptyNow != this.lastEmptyVisible' + empty.slot
    : card ? 'force || !nextKeys.equals(this.lastCardOrder)'
    : 'force || emptyNow != this.lastEmptyVisible' + empty.slot
  lines.push('        if (!(' + changeExpr + ')) return;')
  if (card) {
    lines.push('        this.lastCardOrder.clear();')
    lines.push('        this.lastCardOrder.addAll(nextKeys);')
  }
  if (empty) {
    lines.push('        this.lastEmptyVisible' + empty.slot + ' = emptyNow;')
  }
  lines.push('        for (var child : List.copyOf(this.gridContent' + g.slot + '.children())) {')
  lines.push('            if (child instanceof OreLayoutGroup row) {')
  lines.push('                for (var item : List.copyOf(row.children())) row.removeChild(item);')
  lines.push('            }')
  lines.push('            this.gridContent' + g.slot + '.removeChild(child);')
  lines.push('        }')
  if (card) {
    lines.push('        OreLayoutGroup row = null;')
    lines.push('        for (OreToolCard widget : orderedCards) {')
    lines.push('            if (widget.parent() != null) widget.parent().removeChild(widget);')
    lines.push('            if (row == null || row.children().size() == 2) {')
    lines.push('                row = new OreLayoutGroup(this.context, LayoutStyle.Direction.ROW).gap(Space.SM);')
    lines.push('                row.style().height(SizeToken.TOOL_HEIGHT.value()).flexShrink(0);')
    lines.push('                this.gridContent' + g.slot + '.addChild(row);')
    lines.push('            }')
    lines.push('            row.addChild(widget);')
    lines.push('        }')
  }
  if (empty) {
    lines.push('        if (emptyNow) {')
    lines.push('            if (this.emptyLabel' + empty.slot + ' == null) {')
    lines.push('                String emptyText = ' + empty.textCode + ';')
    lines.push('                this.emptyLabel' + empty.slot + ' = new OreLabel(this.context, new LiteralText(emptyText), TypeRole.LABEL, LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_MD.value());')
    lines.push('                this.emptyWrap' + empty.slot + ' = new OreLayoutGroup(this.context, LayoutStyle.Direction.COLUMN).padding(Space.LG);')
    lines.push('                this.meta.put(this.emptyLabel' + empty.slot + ', new SourceMeta(SOURCE_FILE, ' + empty.line + ', ' + empty.column + ', "label", "", ' + javaString(empty.path) + '));')
    lines.push('                this.rawTexts.put(this.emptyLabel' + empty.slot + ', emptyText);')
    lines.push('                this.roles.put(this.emptyLabel' + empty.slot + ', TypeRole.LABEL);')
    lines.push('            }')
    lines.push('            this.emptyWrap' + empty.slot + '.addChild(this.emptyLabel' + empty.slot + ');')
    lines.push('            this.gridContent' + g.slot + '.addChild(this.emptyWrap' + empty.slot + ');')
    lines.push('        }')
  }
  lines.push('        this.gridContent' + g.slot + '.markDirty();')
  lines.push('        if (this.activeTree != null) this.activeTree.invalidate();')
  lines.push('    }')
  lines.push('')
}

function emitJsonParser(lines, recName, fields) {
  const m = 'parse' + capFirst(recName) + 'List'
  lines.push('    private static List<' + recName + '> ' + m + '(String json) {')
  lines.push('        List<' + recName + '> out = new ArrayList<>();')
  lines.push('        if (json == null) return out;')
  lines.push('        int[] p = {0};')
  lines.push('        int len = json.length();')
  lines.push('        jsonSkipWs(json, p, len);')
  lines.push('        if (p[0] >= len || json.charAt(p[0]) != \'[\') {')
  lines.push('            throw new IllegalArgumentException("Expected JSON array");')
  lines.push('        }')
  lines.push('        p[0]++;')
  lines.push('        jsonSkipWs(json, p, len);')
  lines.push('        if (p[0] < len && json.charAt(p[0]) == \']\') return out;')
  lines.push('        while (p[0] < len) {')
  lines.push('            jsonSkipWs(json, p, len);')
  lines.push('            if (p[0] >= len || json.charAt(p[0]) != \'{\') {')
  lines.push('                throw new IllegalArgumentException("Expected JSON object at " + p[0]);')
  lines.push('            }')
  lines.push('            p[0]++;')
  for (const [fName, fType] of fields) {
    const def = fType === 'string' ? '""' : fType === 'boolean' ? 'false' : '0'
    lines.push('            ' + javaTypeOf(fType) + ' f_' + fName + ' = ' + def + ';')
  }
  lines.push('            while (p[0] < len) {')
  lines.push('                jsonSkipWs(json, p, len);')
  lines.push('                if (p[0] < len && json.charAt(p[0]) == \'}\') { p[0]++; break; }')
  lines.push('                String key = jsonReadString(json, p, len);')
  lines.push('                jsonSkipWs(json, p, len);')
  lines.push('                if (p[0] >= len || json.charAt(p[0]) != \':\') {')
  lines.push('                    throw new IllegalArgumentException("Expected \':\' at " + p[0]);')
  lines.push('                }')
  lines.push('                p[0]++;')
  lines.push('                jsonSkipWs(json, p, len);')
  lines.push('                switch (key) {')
  for (const [fName, fType] of fields) {
    if (fType === 'string') {
      lines.push('                    case ' + javaString(fName) + ' -> f_' + fName + ' = jsonReadString(json, p, len);')
    } else if (fType === 'boolean') {
      lines.push('                    case ' + javaString(fName) + ' -> f_' + fName + ' = jsonReadBoolean(json, p, len);')
    } else if (fType === 'int') {
      lines.push('                    case ' + javaString(fName) + ' -> f_' + fName + ' = jsonReadInt(json, p, len);')
    }
  }
  lines.push('                    default -> jsonSkipValue(json, p, len);')
  lines.push('                }')
  lines.push('                jsonSkipWs(json, p, len);')
  lines.push('                if (p[0] < len && json.charAt(p[0]) == \',\') { p[0]++; continue; }')
  lines.push('                if (p[0] < len && json.charAt(p[0]) == \'}\') { p[0]++; break; }')
  lines.push('                throw new IllegalArgumentException("Expected \',\' or \'}\' at " + p[0]);')
  lines.push('            }')
  lines.push('            out.add(new ' + recName + '(' + [...fields.keys()].map(k => 'f_' + k).join(', ') + '));')
  lines.push('            jsonSkipWs(json, p, len);')
  lines.push('            if (p[0] < len && json.charAt(p[0]) == \',\') { p[0]++; continue; }')
  lines.push('            if (p[0] < len && json.charAt(p[0]) == \']\') break;')
  lines.push('            throw new IllegalArgumentException("Expected \',\' or \']\' at " + p[0]);')
  lines.push('        }')
  lines.push('        return out;')
  lines.push('    }')
  lines.push('')
  lines.push('    private static void jsonSkipWs(String s, int[] p, int len) {')
  lines.push('        while (p[0] < len) {')
  lines.push('            char c = s.charAt(p[0]);')
  lines.push('            if (c == \' \' || c == \'\\t\' || c == \'\\r\' || c == \'\\n\') p[0]++;')
  lines.push('            else break;')
  lines.push('        }')
  lines.push('    }')
  lines.push('')
  lines.push('    private static String jsonReadString(String s, int[] p, int len) {')
  lines.push('        if (p[0] >= len || s.charAt(p[0]) != \'"\') {')
  lines.push('            throw new IllegalArgumentException("Expected JSON string at " + p[0]);')
  lines.push('        }')
  lines.push('        p[0]++;')
  lines.push('        StringBuilder sb = new StringBuilder();')
  lines.push('        while (p[0] < len) {')
  lines.push('            char c = s.charAt(p[0]++);')
  lines.push('            if (c == \'"\') return sb.toString();')
  lines.push('            if (c == \'\\\\\' && p[0] < len) {')
  lines.push('                char e = s.charAt(p[0]++);')
  lines.push('                switch (e) {')
  lines.push('                    case \'"\' -> sb.append(\'"\');')
  lines.push('                    case \'\\\\\' -> sb.append(\'\\\\\');')
  lines.push('                    case \'/\' -> sb.append(\'/\');')
  lines.push('                    case \'b\' -> sb.append(\'\\b\');')
  lines.push('                    case \'f\' -> sb.append(\'\\f\');')
  lines.push('                    case \'n\' -> sb.append(\'\\n\');')
  lines.push('                    case \'r\' -> sb.append(\'\\r\');')
  lines.push('                    case \'t\' -> sb.append(\'\\t\');')
  lines.push('                    case \'u\' -> {')
  lines.push('                        if (p[0] + 4 > len) throw new IllegalArgumentException("Truncated unicode escape");')
  lines.push('                        sb.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16));')
  lines.push('                        p[0] += 4;')
  lines.push('                    }')
  lines.push('                    default -> sb.append(e);')
  lines.push('                }')
  lines.push('            } else {')
  lines.push('                sb.append(c);')
  lines.push('            }')
  lines.push('        }')
  lines.push('        throw new IllegalArgumentException("Unterminated JSON string");')
  lines.push('    }')
  lines.push('')
  lines.push('    private static boolean jsonReadBoolean(String s, int[] p, int len) {')
  lines.push('        if (s.startsWith("true", p[0])) { p[0] += 4; return true; }')
  lines.push('        if (s.startsWith("false", p[0])) { p[0] += 5; return false; }')
  lines.push('        throw new IllegalArgumentException("Expected boolean at " + p[0]);')
  lines.push('    }')
  lines.push('')
  lines.push('    private static int jsonReadInt(String s, int[] p, int len) {')
  lines.push('        int start = p[0];')
  lines.push('        if (p[0] < len && s.charAt(p[0]) == \'-\') p[0]++;')
  lines.push('        while (p[0] < len && s.charAt(p[0]) >= \'0\' && s.charAt(p[0]) <= \'9\') p[0]++;')
  lines.push('        if (p[0] == start) throw new IllegalArgumentException("Expected integer at " + start);')
  lines.push('        return Integer.parseInt(s.substring(start, p[0]));')
  lines.push('    }')
  lines.push('')
  lines.push('    private static void jsonSkipValue(String s, int[] p, int len) {')
  lines.push('        if (p[0] >= len) return;')
  lines.push('        char c = s.charAt(p[0]);')
  lines.push('        if (c == \'"\') { jsonReadString(s, p, len); return; }')
  lines.push('        if (c == \'t\') { p[0] += 4; return; }')
  lines.push('        if (c == \'f\') { p[0] += 5; return; }')
  lines.push('        if (c == \'n\') { p[0] += 4; return; }')
  lines.push('        while (p[0] < len) {')
  lines.push('            char ch = s.charAt(p[0]);')
  lines.push('            if (ch == \',\' || ch == \'}\' || ch == \']\') break;')
  lines.push('            p[0]++;')
  lines.push('        }')
  lines.push('    }')
  lines.push('')
}

function main() {
  assert.equal(version, '3.5.22')
  const arg1 = process.argv[2]
  if (arg1 === '--test') {
    const presetPath = path.join(exampleProbeDir, 'Preset.vue')
    const presetSrc = fs.readFileSync(presetPath, 'utf8')
    const java = compileToJava(presetSrc, presetPath, 'dev.hiore.testmod.generated', 'PresetAotScene')
    assert.ok(java.includes('private String name;'))
    assert.ok(java.includes('this.name = "";'))
    assert.ok(java.includes('this.enabled = true;'))
    assert.ok(java.includes('this.saved = "尚未保存";'))
    assert.ok(java.includes('this.name.trim().isEmpty()'))
    assert.ok(java.includes('OreTokens.DARK'))
    assert.ok(!java.includes('org.graalvm'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(java))

    const hubPath = path.join(exampleProbeDir, 'ModHub.vue')
    const hubSrc = fs.readFileSync(hubPath, 'utf8')
    for (const [src, file] of [[presetSrc, presetPath], [hubSrc, hubPath]]) {
      const defaults = compileToJava(src.replace(/ theme="[^"]+"/, ''), file, 'p', 'DefaultScene')
      assert.ok(defaults.includes('return OreTokens.DARK;'))
      assert.ok(!defaults.includes(javaString(file)))
    }
    const hubJava = compileToJava(hubSrc, hubPath, 'dev.hiore.testmod.generated', 'ModHubAotScene')
    assert.ok(hubJava.includes('public record ModEntry('))
    assert.ok(hubJava.includes('public interface HubHost {'))
    assert.ok(hubJava.includes('cardPool'))
    assert.ok(hubJava.includes('parseModEntryList'))
    assert.ok(hubJava.includes('withFit(FitPolicy.CONTAIN, Space.SM)'))
    assert.ok(!hubJava.includes('org.graalvm'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(hubJava))

    const badAttr = '<script setup lang="ts">import { ref } from \'vue\'; const x = ref(\'\')</script>'
      + '<template><form><input typo="x" v-model="x" /></form></template>'
    assert.throws(() => compileToJava(badAttr, 'bad.vue', 'p', 'C'), { code: 'UNKNOWN_ATTRIBUTE' })

    const badSyntax = '<script setup lang="ts">import { ref } from \'vue\'; const x = ref(\'\')\nfunction f() { eval("1") }</script>'
      + '<template><form><label>Hi</label></form></template>'
    assert.throws(() => compileToJava(badSyntax, 'bad.vue', 'p', 'C'), { code: 'UNSUPPORTED_SYNTAX' })

    const blindFixSfc = `<script setup lang="ts">
import { ref, computed } from 'vue'
interface BrowserEntry { id: string; name: string; detail: string; favorite: boolean; canOpen: boolean }
const props = defineProps<{
  initialJson: string
  host: { toggleFavorite(id: string): string; openMod(id: string): boolean; closeHub(): void }
}>()
const filterLabels = ['全部', '已星标', '可启用']
const filter = ref(0)
const query = ref('')
const items = ref(JSON.parse(props.initialJson) as BrowserEntry[])
const status = ref('初始状态')
const filtered = computed(() => {
  const needle = query.value.trim().toLowerCase()
  return items.value.filter(item => {
    if (filter.value === 1 && !item.favorite) return false
    if (filter.value === 2 && !item.canOpen) return false
    if (!needle) return true
    return item.name.toLowerCase().includes(needle) || item.id.toLowerCase().includes(needle)
  })
})
function onFilter(idx: number) { filter.value = idx }
function onOpen(id: string) {
  const ok = props.host.openMod(id)
  if (ok) {
    status.value = '已打开 ' + id
  } else {
    status.value = '不可打开 ' + id
  }
}
function onToggle(id: string) { items.value = JSON.parse(props.host.toggleFavorite(id)) as BrowserEntry[]; status.value = '已切换星标 ' + id }
function onClose() { props.host.closeHub() }
</script>
<template>
  <hub theme="ore">
    <div direction="row">
      <label role="title">HIORE</label>
      <label role="heading">资源包中心</label>
      <button @click="onClose">返回</button>
    </div>
    <div direction="row">
      <tabs id="filter" :items="filterLabels" :selected="filter" @select="onFilter" />
      <input id="search" v-model="query" />
    </div>
    <grid id="cards">
      <tool-card v-for="item in filtered" :key="item.id" :id="item.id" :name="item.name" :detail="item.detail" :pinned="item.favorite" :can-open="item.canOpen" @open="onOpen(item.id)" @toggle="onToggle(item.id)" />
    </grid>
    <label v-if="filtered.length === 0">没有找到匹配的条目</label>
    <label>{{ status }}</label>
  </hub>
</template>`
    const blindFixJava = compileToJava(blindFixSfc, 'blind-fix.vue', 'dev.hiore.testmod.generated', 'BlindFixAotScene')
    assert.ok(blindFixJava.includes('public interface HostProp {'))
    assert.ok(blindFixJava.includes('parseBrowserEntryList('))
    assert.ok(blindFixJava.includes('boolean ok = this.host.openMod(id);'))
    assert.ok(blindFixJava.includes('if (ok) {'))
    assert.ok(blindFixJava.includes('if (needle.isEmpty()) { __out.add(item); continue; }'))
    assert.ok(blindFixJava.includes('onFilter(idx);'))
    assert.ok(blindFixJava.includes('syncConditionals('))
    assert.ok(blindFixJava.includes('private OreLayoutGroup rootBody;'))
    assert.ok(!blindFixJava.includes('org.graalvm'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(blindFixJava))

    // Stage 1 regression: slider, choice, dropdown, modal, surface, virtual-list, slot, layout tokens
    const allControlsSfc = `<script setup lang="ts">
import { ref } from 'vue'
const rows = ['Alpha', 'Beta', 'Gamma']
const opts = ['低', '中', '高']
const volume = ref(0.5)
const agreed = ref(false)
const quality = ref(1)
const modalOpen = ref(false)
const status = ref('就绪')
function onOpenModal() { modalOpen.value = true }
function onCloseModal() { modalOpen.value = false }
function onPick(i: number) { quality.value = i; status.value = '档位 ' + i }
function onReset() { volume.value = 0.5; agreed.value = false; quality.value = 1; status.value = '已重置' }
</script>
<template>
  <form theme="modern">
    <surface id="panel" variant="card" direction="column" gap="sm" padding="md">
      <slot name="header">
        <label role="title">扩展控件回归</label>
      </slot>
      <div direction="row" align="center" gap="sm">
        <label>音量</label>
        <slider id="vol" mode="discrete" v-model="volume" width="slider" />
      </div>
      <div direction="row" align="center" gap="sm">
        <choice id="agree" mode="checkbox" v-model="agreed" />
        <label>同意协议</label>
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
      <label>确定继续吗？</label>
      <button variant="danger" @click="onCloseModal">关闭</button>
    </modal>
  </form>
</template>`
    const styles = allControlsSfc.replace('<slider ', '<slider class="bar" ')
      .replace('<button variant="primary"', '<button class="primary" variant="primary"')
      .replace('<choice ', '<item-slot :chrome-visible="false" :show-single="true" /><toggle class="switch" v-model="agreed" /><choice ')
      .replace('<dropdown id="qual" size="standard"', '<segmented class="picker" :click-sound="false"')
      .replace('<modal ', '<modal class="primary" transition="floating" :blur-progress="volume" ')
      + `<style scoped>
      .bar { background:var(--material-glass); --hiore-fill-background:var(--material-fill); --hiore-knob-border-radius:var(--radius-pill); }
      .switch { --hiore-track-border:var(--border-glass); --hiore-thumb-background:var(--material-light); }
      .picker { --hiore-label-selected-color:var(--color-text-on-light); --hiore-base-background:var(--material-glass); --hiore-selection-background:var(--material-light); }
      .primary { background:var(--material-glass); border:var(--border-glass); }
      .action { --hiore-hover-background:var(--material-lit); }
      </style>`
    const styledSfc = styles.replace('<button class="primary"', '<button class="primary action"')
    const styledJava = compileToJava(styledSfc, 'Styled.vue', 'dev.hiore.testmod.generated', 'Styled')
    assert.ok(styledJava.includes('.setClickSoundEnabled(false);'))
    assert.throws(() => compileToJava(styledSfc.replace(':click-sound="false"', ':click-sound="42"'), 'Bad.vue', 'p', 'Bad'),
      { code: 'INVALID_TOKEN' })
    for (const method of ['setPanelStates', 'setFillStyle', 'setKnobStyle', 'setThumbStyle', 'setBaseStyle',
      'setSelectionStyle', 'setTransition', 'setBlurProgress', 'setChromeVisible', 'setShowSingleCount']) {
      assert.ok(styledJava.includes('.' + method + '('), method)
    }
    assert.throws(() => compileToJava(styles.replace('--hiore-fill-', '--hiore-thumb-'), 'Bad.vue', 'p', 'Bad'),
      { code: 'CSS_PANEL_TARGET' })
    assert.ok(styledJava.includes('.setLabelColors(dev.hiore.theme.ColorRole.TEXT_MUTED, dev.hiore.theme.ColorRole.TEXT_ON_LIGHT,'))
    assert.throws(() => compileToJava(styles.replace('text-on-light', 'unknown-role'), 'Bad.vue', 'p', 'Bad'),
      { code: 'CSS_INVALID_VALUE' })
    assert.throws(() => compileToJava(styles.replace('.bar {', '.bar { --hiore-label-normal-color:var(--color-text-primary);'), 'Bad.vue', 'p', 'Bad'),
      { code: 'CSS_PANEL_TARGET' })
    const allJava = compileToJava(allControlsSfc, 'all-controls.vue', 'dev.hiore.testmod.generated', 'AllControlsAotScene')
    assert.ok(allJava.includes('new OreSurface(ctx, SurfaceVariant.CARD)'))
    assert.ok(allJava.includes('new OreSlider(ctx, SliderMode.DISCRETE_TICKS)'))
    assert.ok(allJava.includes('new OreChoiceBox(ctx, ChoiceMode.CHECKBOX_MULTI)'))
    assert.ok(allJava.includes('new OreDropdown(ctx, DropdownSize.STANDARD'))
    assert.ok(allJava.includes('new OreModal(ctx,'))
    assert.ok(allJava.includes('new OreVirtualList<String>('))
    assert.ok(allJava.includes('public AllControlsAotScene slot(String name,'))
    assert.ok(allJava.includes('ctx.theme().size(SizeToken.SLIDER_WIDTH)'))
    assert.ok(allJava.includes('OverlayManager.Layer.MODAL'))
    assert.ok(!allJava.includes('org.graalvm'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(allJava))

    // Bad token rejected with INVALID_TOKEN
    const badToken = '<script setup lang="ts">import { ref } from \'vue\'; const x = ref(\'\')</script>'
      + '<template><form><div direction="row" gap="huge"><input v-model="x" /></div></form></template>'
    assert.throws(() => compileToJava(badToken, 'bad-token.vue', 'p', 'C'), { code: 'INVALID_TOKEN' })

    // Concise computed arrow .filter() regression (Stage 3 Blind Test Round 2)
    const conciseFilterSfc = `<script setup lang="ts">
import { ref, computed } from 'vue'
interface Pack { id: string; name: string; ok: boolean }
const props = defineProps<{ initialJson: string }>()
const packs = ref<Pack[]>(JSON.parse(props.initialJson) as Pack[])
const q = ref<string>('')
const filtered = computed(() =>
  packs.value.filter(item => {
    const k = q.value.trim().toLowerCase()
    if (!k) return true
    return item.name.toLowerCase().includes(k)
  })
)
</script>
<template>
  <hub theme="modern">
    <div direction="row" gap="md" align="center">
      <div direction="column" gap="xxs" grow="1">
        <input id="q" v-model="q" />
        <label>{{ filtered.length }}</label>
      </div>
    </div>
  </hub>
</template>`
    const conciseJava = compileToJava(conciseFilterSfc, 'concise.vue', 'p', 'ConciseScene')
    assert.ok(conciseJava.includes('List<Pack> __out = new ArrayList<>();'))
    // Every referenced buildStyledDivN must have a matching method definition
    const called = [...conciseJava.matchAll(/\b(buildStyledDiv\d+)\(/g)].map(m => m[1])
    for (const fn of new Set(called)) {
      assert.ok(conciseJava.includes('private OreLayoutGroup ' + fn + '('), 'missing method ' + fn)
    }

    // Restricted <style scoped> CSS subset regressions (B2)
    const cssSfc = `<script setup lang="ts">
import { ref } from 'vue'
const name = ref('HiOre')
</script>
<template>
  <form theme="soft">
    <div class="toolbar">
      <div class="pad-x pad-y grow">
        <input id="n" v-model="name" class="field" gap="xs" />
      </div>
      <label class="grow">OK</label>
    </div>
  </form>
</template>
<style scoped>
.toolbar {
  display: flex;
  flex-direction: row-reverse;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  row-gap: var(--space-xs);
  column-gap: var(--space-md);
}
.pad-x {
  flex-direction: column;
  padding: 0 var(--space-lg);
  margin-top: var(--space-sm);
}
.pad-y {
  padding-top: var(--space-xs);
  padding-bottom: var(--space-xxl);
}
.grow {
  flex-grow: 2;
  flex-shrink: 0;
}
.field {
  width: var(--size-lg);
  min-width: var(--size-sm);
  max-width: var(--size-scene-wide);
  height: var(--size-control-md);
  min-height: 0;
  max-height: var(--size-control-lg);
}
</style>`
    const cssJava = compileToJava(cssSfc, 'css-ok.vue', 'p', 'CssOkScene')
    assert.ok(cssJava.includes('LayoutStyle.Direction.ROW_REVERSE'))
    assert.ok(cssJava.includes('LayoutStyle.Align.CENTER'))
    assert.ok(cssJava.includes('LayoutStyle.Justify.SPACE_BETWEEN'))
    assert.ok(cssJava.includes('LayoutStyle.Wrap.WRAP'))
    assert.ok(cssJava.includes('.style().rowGap(ctx.theme().space(Space.XS))'))
    assert.ok(cssJava.includes('.style().columnGap(ctx.theme().space(Space.MD))'))
    assert.ok(cssJava.includes('new Insets(ctx.theme().space(Space.XS), ctx.theme().space(Space.LG), ctx.theme().space(Space.XXL), ctx.theme().space(Space.LG))'))
    assert.ok(cssJava.includes('new Insets(ctx.theme().space(Space.SM), ctx.theme().space(Space.NONE), ctx.theme().space(Space.NONE), ctx.theme().space(Space.NONE))'))
    assert.ok(cssJava.includes('.style().flexGrow(2)'))
    assert.ok(cssJava.includes('.style().flexShrink(0)'))
    assert.ok(cssJava.includes('.style().width(ctx.theme().size(SizeToken.TAB_WIDTH_LG))'))
    assert.ok(cssJava.includes('.style().minWidth(ctx.theme().size(SizeToken.TAB_WIDTH_SM))'))
    assert.ok(cssJava.includes('.style().maxWidth(ctx.theme().size(SizeToken.SCENE_WIDE))'))
    assert.ok(cssJava.includes('.style().height(ctx.theme().size(SizeToken.CONTROL_HEIGHT_MD))'))
    assert.ok(cssJava.includes('.style().minHeight(ctx.theme().space(Space.NONE))'))
    assert.ok(cssJava.includes('.style().maxHeight(ctx.theme().size(SizeToken.CONTROL_HEIGHT_LG))'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(cssJava))

    const glass = `<template><surface class="base glass"><label role="title">载具展厅</label></surface></template>
<style scoped>
.base { background: var(--material-none); border: var(--border-glass); }
.glass { border-radius: var(--radius-lg); background: var(--material-mod-lake); box-shadow: var(--shadow-floating); }
</style>`
    const glassJava = compileToJava(glass, 'Glass.vue', 'p', 'Glass')
    assert.ok(glassJava.includes('.withTransparentRoot()'))
    assert.ok(glassJava.includes('new PanelStyle(Radius.LG, new MaterialKey("mod-lake"), new BorderKey("glass"), new ShadowKey("floating"))'))
    assert.ok(glassJava.includes('scene(OreTheme activeTheme)'))
    for (const [from, to, code] of [
      ['var(--material-mod-lake)', '#fff', 'CSS_FORBIDDEN_COLOR'],
      ['var(--material-mod-lake)', 'linear-gradient(red, blue)', 'CSS_INVALID_VALUE'],
      ['--border-glass', '--material-glass', 'CSS_INVALID_VALUE'],
      ['--radius-lg', '--radius-unknown', 'CSS_INVALID_VALUE'],
      ['--shadow-floating', '--shadow-bad--name', 'CSS_INVALID_VALUE'],
      ['<label role=', '<label class="glass" role=', 'CSS_PANEL_TARGET']
    ]) {
      assert.throws(() => compileToJava(glass.replace(from, to), 'Glass.vue', 'p', 'Glass'), { code })
    }

    // CSS error codes with exact line/column
    const cssErrCases = [
      ['CSS_HARDCODED_VALUE', 8, '<style scoped>\n.a {\n  flex-direction: row;\n  gap: 8px;\n}\n</style>'],
      ['CSS_FORBIDDEN_COLOR', 8, '<style scoped>\n.a {\n  flex-direction: row;\n  background-color: #112233;\n}\n</style>'],
      ['CSS_UNSUPPORTED_PROPERTY', 8, '<style scoped>\n.a {\n  flex-direction: row;\n  position: fixed;\n}\n</style>'],
      ['CSS_UNSUPPORTED_SELECTOR', 6, '<style scoped>\ndiv > .a {\n  gap: var(--space-sm);\n}\n</style>'],
      ['CSS_UNSUPPORTED_LANG', 5, '<style lang="scss">\n.a { gap: var(--space-sm); }\n</style>']
    ]
    for (const [expectedCode, expectedLine, styleBlock] of cssErrCases) {
      const badSfc = `<script setup lang="ts">\nimport { ref } from 'vue'; const x = ref('')\n</script>\n<template><form><div class="a"><input v-model="x" /></div></form></template>\n${styleBlock}`
      assert.throws(() => compileToJava(badSfc, expectedCode + '.vue', 'p', 'Bad'), err => {
        return err.code === expectedCode && err.loc?.line === expectedLine
      }, 'Expected ' + expectedCode + ' at line ' + expectedLine)
    }
    const missingClassSfc = `<script setup lang="ts">\nimport { ref } from 'vue'; const x = ref('')\n</script>\n<template><form><div direction="row" class="nope"><input v-model="x" /></div></form></template>`
    assert.throws(() => compileToJava(missingClassSfc, 'missing.vue', 'p', 'Bad'), { code: 'UNKNOWN_CSS_CLASS' })

    // Game widgets Vue -> pure Java AOT regression (B3-a)
    const gameWidgetsSfc = `<script setup lang="ts">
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
    const gameJava = compileToJava(gameWidgetsSfc, 'game-widgets.vue', 'p', 'GameWidgetsScene')
    assert.ok(gameJava.includes('new OreItemSlot(ctx, SlotStyle.LARGE_26)'))
    assert.ok(gameJava.includes('new OreItemGrid(ctx, 3, SlotStyle.STANDARD_18)'))
    assert.ok(gameJava.includes('new OreFluidSlot(ctx)'))
    assert.ok(gameJava.includes('new OreEntityPreview(ctx)'))
    assert.ok(gameJava.includes('new OreModelPreview(ctx)'))
    assert.ok(gameJava.includes('ModelPreviewMode.AUTO_ORBIT'))
    assert.ok(gameJava.includes('IGameObjectRenderer.IItemHandle'))
    assert.ok(gameJava.includes('IModelPreviewHandle'))
    assert.ok(!gameJava.includes('net.minecraft'))
    assert.ok(!gameJava.includes('org.graalvm'))
    assert.ok(!/\b0x[0-9a-fA-F]+/.test(gameJava))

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
  const sourceName = process.argv[6] || path.basename(input)
  if (path.isAbsolute(sourceName) || path.win32.isAbsolute(sourceName) || sourceName.split(/[\\/]/).includes('..')) {
    throw Error('Expected a source-root-relative Vue file name')
  }
  const java = compileToJava(src, path.resolve(input), pkgName, className, sourceName.replaceAll('\\', '/'))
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
