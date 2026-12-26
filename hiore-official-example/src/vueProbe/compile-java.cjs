const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const { parse, parseCache, version } = require('@vue/compiler-sfc')
const babel = require('@babel/parser')

const schema = JSON.parse(fs.readFileSync(path.join(__dirname, 'hiore-schema.json'), 'utf8'))
const validThemes = schema.themes

function propsForRoot(rootTag) {
  const rootSpec = schema.roots[rootTag]
  return Object.fromEntries(
    rootSpec.controls.map(tag => [
      tag,
      Object.entries(schema.controls[tag].attrs)
        .filter(([, spec]) => !spec.roots || spec.roots.includes(rootTag))
        .map(([name]) => name)
    ])
  )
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
  if (kind === 'double') return 'double'
  if (kind === 'void') return 'void'
  if (isListType(kind)) return 'List<' + javaTypeOf(listElemType(kind)) + '>'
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
  if (roots.length !== 1 || !Object.hasOwn(schema.roots, roots[0].tag)) {
    fail(d.template, 'AOT 仅支持单个受支持的根节点: ' + Object.keys(schema.roots).join(' / '), 'UNSUPPORTED_ROOT')
  }
  const root = roots[0]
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

  const scriptStartLine = d.scriptSetup.loc.start.line - 1
  const program = babel.parse(d.scriptSetup.content, {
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
          : { code: String(node.value) + 'd', type: 'double' }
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
    if (comp.bodyNode.type === 'BlockStatement') {
      const scope = new Map()
      const linesOut = []
      let retType = null
      for (const s of comp.bodyNode.body) {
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

  const ids = new Set()
  const controls = []
  const grids = []
  let nextSlot = 0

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
      const seen = new Set()
      let id = null
      let role = null
      let variant = null
      let modelRef = null
      let disabledExpr = null
      let actionCall = null
      let itemsExpr = null
      let selectedExpr = null
      let selectHandler = null
      let vIfCode = null
      for (const p of node.props) {
        const key = p.type === 6 ? p.name : p.rawName
        if (!allowed.includes(key)) fail(p, '可用属性 ' + allowed.join(', '), 'UNKNOWN_ATTRIBUTE')
        if (key === 'id') {
          id = p.value?.content ?? ''
          if (!id.trim() || ids.has(id)) fail(p, 'id 不能为空或重复', 'INVALID_ID')
          ids.add(id)
        } else if (key === 'role') {
          if (!rootRoles.includes(p.value?.content)) {
            fail(p, '仅支持 ' + rootRoles.map(r => 'role="' + r + '"').join(' / '))
          }
          role = p.value.content
        } else if (key === 'variant') {
          if (p.value?.content !== 'primary') fail(p, '仅支持 variant="primary"')
          variant = p.value.content
        } else if (key === 'v-if') {
          if (!p.exp?.content?.trim()) fail(p, 'v-if 需要表达式', 'MISSING_BINDING')
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          vIfCode = toBooleanExpr(transpileExpr(ast))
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
        } else if (key === ':items') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          itemsExpr = transpileExpr(ast)
        } else if (key === ':selected') {
          const ast = parseExpr(p.exp.content.trim(), file, p.loc.start.line - 1, p.loc.start.column - 1)
          selectedExpr = transpileExpr(ast)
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
        if (key !== ':disabled' && key !== 'v-if' && /^[:@]/.test(key) && !seen.has(key)) {
          fail(node, '缺少 ' + key, 'MISSING_BINDING')
        }
      }
      if (node.children.some(child => child.type === 1)
          || (['input', 'toggle', 'tabs'].includes(node.tag) && node.children.length)) {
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
        actionCall,
        itemsExpr,
        selectedExpr,
        selectHandler,
        vIfCode,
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
  const hasRootCond = layoutTree.some(n => n.kind === 'control' && n.item.vIfCode)
  const condDivs = []
  function markCondDivs(nodes) {
    for (const n of nodes) {
      if (n.kind === 'div') {
        if (n.children.some(ch => ch.kind === 'control' && ch.item.vIfCode)) {
          n.condSlot = nextSlot++
          condDivs.push(n)
        }
        markCondDivs(n.children)
      }
    }
  }
  markCondDivs(layoutTree)
  const hasConditionals = hasRootCond || condDivs.length > 0
  const hasGrid = grids.length > 0
  const hasTabs = controls.some(c => c.tag === 'tabs')
  const hasToggle = controls.some(c => c.tag === 'toggle')
  const hasInput = controls.some(c => c.tag === 'input')
  const hasButton = controls.some(c => c.tag === 'button')

  const imports = new Set([
    'dev.hiore.components.ComponentContext',
    'dev.hiore.components.ComponentTree',
    'dev.hiore.components.IWidgetFactory',
    'dev.hiore.components.LabelOverflow',
    'dev.hiore.components.LiteralText',
    'dev.hiore.components.OreLabel',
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
  if (isHub) imports.add('dev.hiore.api.FitPolicy')
  if (hasButton) {
    imports.add('dev.hiore.components.ControlSize')
    imports.add('dev.hiore.components.OreButton')
    imports.add('dev.hiore.theme.ButtonVariant')
  }
  if (hasInput) {
    imports.add('dev.hiore.components.InputValidation')
    imports.add('dev.hiore.components.OreTextField')
  }
  if (hasToggle) imports.add('dev.hiore.components.OreToggle')
  if (hasTabs) {
    imports.add('dev.hiore.components.OreTabs')
    imports.add('dev.hiore.components.Orientation')
    imports.add('dev.hiore.components.platform.IText')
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

  lines.push('    private static final String SOURCE_FILE = ' + javaString(file) + ';')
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
  for (const c of controls) {
    const cls = c.tag === 'label' ? 'OreLabel'
      : c.tag === 'input' ? 'OreTextField'
      : c.tag === 'toggle' ? 'OreToggle'
      : c.tag === 'tabs' ? 'OreTabs'
      : 'OreButton'
    lines.push('    private ' + cls + ' w' + c.slot + ';')
    if (c.tag === 'label' || c.tag === 'button' || c.tag === 'input') {
      lines.push('    private String lastText' + c.slot + ' = "";')
    }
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
    lines.push('                theme(), Space.LG, Space.SM, entries).withFit(FitPolicy.CONTAIN, Space.SM);')
  } else {
    lines.push('        return new SceneModel(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH,')
    lines.push('                theme(), Space.MD, Space.SM, entries);')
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
      if (node.condSlot !== undefined) {
        return 'buildCondGroup' + node.condSlot + '(ctx, ' + inRow + ', ' + fRole + ', '
          + javaString(node.direction) + ', List.of('
          + node.children.map(ch => emitNodeExpr(ch, node.direction === 'row')).join(', ')
          + '))'
      }
      return 'buildGroup' + (node.direction === 'row' ? 'Row' : 'Column')
        + '(ctx, ' + inRow + ', ' + fRole + ', List.of('
        + node.children.map(ch => emitNodeExpr(ch, node.direction === 'row')).join(', ')
        + '))'
    }
    if (node.kind === 'grid') {
      return 'buildGrid' + node.grid.slot + '(ctx)'
    }
    return 'buildControl' + node.item.slot + '(ctx, ' + inRow + ')'
  }

  const needsRow = layoutTree.some(hasDivDir('row'))
  const needsCol = layoutTree.some(hasDivDir('column'))
  function hasDivDir(dir) {
    const check = n => n.kind === 'div' && (n.direction === dir || n.children.some(check))
    return check
  }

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

  for (const dNode of condDivs) {
    const dir = dNode.direction === 'row' ? 'ROW' : 'COLUMN'
    lines.push('    private OreLayoutGroup buildCondGroup' + dNode.condSlot + '(ComponentContext ctx, boolean inRow, String firstRole, String dirName, List<OreWidget> children) {')
    lines.push('        OreLayoutGroup group = new OreLayoutGroup(ctx, LayoutStyle.Direction.' + dir + ').gap(Space.SM);')
    if (isHub && dNode.direction === 'row') {
      lines.push('        group.style().alignItems(LayoutStyle.Align.CENTER);')
      lines.push('        group.style().height("title".equals(firstRole) ? Space.XXL.value() : SizeToken.TAB_HEIGHT_LG.value());')
    } else {
      lines.push('        if (inRow) group.style().flexGrow(1);')
    }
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
    for (const c of controls) {
      if (c.vIfCode) {
        lines.push('        boolean vis' + c.slot + ' = ' + c.vIfCode + ';')
        lines.push('        if (vis' + c.slot + ' != this.lastVis' + c.slot + ') { changed = true; this.lastVis' + c.slot + ' = vis' + c.slot + '; }')
      }
    }
    lines.push('        if (!changed) return;')
    if (hasRootCond) {
      lines.push('        if (this.rootBody != null) {')
      lines.push('            for (OreWidget existing : List.copyOf(this.rootBody.children())) this.rootBody.removeChild(existing);')
      layoutTree.forEach((n, idx) => {
        if (n.kind === 'control' && n.item.vIfCode) {
          lines.push('            if (vis' + n.item.slot + ') this.rootBody.addChild(this.rootSlots.get(' + idx + '));')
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
        if (n.kind === 'control' && n.item.vIfCode) {
          lines.push('            if (vis' + n.item.slot + ') this.condGroup' + dNode.condSlot + '.addChild(this.condSlots' + dNode.condSlot + '.get(' + idx + '));')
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
      const roleExpr = c.role === 'title' ? 'TypeRole.TITLE'
        : c.role === 'heading' ? 'TypeRole.HEADING'
        : isHub ? 'TypeRole.LABEL' : 'TypeRole.BODY'
      lines.push('        String initText = ' + c.textCode + ';')
      lines.push('        this.lastText' + c.slot + ' = initText;')
      if (isHub) {
        if (c.role === 'title') {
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
    } else if (c.tag === 'tabs') {
      lines.push('        List<String> items = ' + c.itemsExpr.code + ';')
      lines.push('        List<IText> labels = new ArrayList<>(items.size());')
      lines.push('        for (String item : items) labels.add(new LiteralText(item));')
      lines.push('        this.w' + c.slot + ' = new OreTabs(ctx, Orientation.HORIZONTAL, labels);')
      lines.push('        this.w' + c.slot + '.setSizing(OreTabs.TabSizing.EQUAL);')
      lines.push('        this.w' + c.slot + '.style().width(SizeToken.PANEL_MIN_WIDTH.value()).height(SizeToken.TAB_HEIGHT_LG.value()).flexShrink(0);')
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
    }
  }
  for (const g of grids) {
    lines.push('        syncGrid' + g.slot + '(false);')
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
    if (primaryGrid.vForCard?.events['@toggle']) {
      const ev = primaryGrid.vForCard.events['@toggle']
      lines.push('    public void toggleCard(String id) {')
      lines.push('        flushInputs();')
      lines.push('        ' + ev.name + '(' + (ev.argsCode ? 'id' : '') + ');')
      lines.push('    }')
      lines.push('')
    }
    if (primaryGrid.vForCard?.events['@open']) {
      const ev = primaryGrid.vForCard.events['@open']
      lines.push('    public void openCard(String id) {')
      lines.push('        flushInputs();')
      lines.push('        ' + ev.name + '(' + (ev.argsCode ? 'id' : '') + ');')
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
    lines.push('            keep.add(key);')
    lines.push('            OreToolCard widget = this.cardPool.get(key);')
    lines.push('            if (widget == null) {')
    lines.push('                final String __cardId = ' + card.binds[':id'].code + ';')
    lines.push('                boolean __canOpen = ' + card.binds[':can-open'].code + ';')
    const openCall = card.events['@open']
    const toggleCall = card.events['@toggle']
    const openExpr = '__canOpen ? () -> { flushInputs(); '
      + openCall.name + '(' + openCall.argsCode.replace(new RegExp('\\b' + card.itemVar + '\\.id\\(\\)', 'g'), '__cardId') + '); } : null'
    const toggleExpr = '() -> { flushInputs(); '
      + toggleCall.name + '(' + toggleCall.argsCode.replace(new RegExp('\\b' + card.itemVar + '\\.id\\(\\)', 'g'), '__cardId') + '); }'
    lines.push('                widget = new OreToolCard(this.context, __cardId,')
    lines.push('                        new LiteralText(' + card.binds[':name'].code + '),')
    lines.push('                        new LiteralText(' + card.binds[':detail'].code + '),')
    lines.push('                        null, ' + card.binds[':pinned'].code + ', ' + openExpr + ', ' + toggleExpr + ');')
    lines.push('                this.cardPool.put(key, widget);')
    lines.push('                this.meta.put(widget, new SourceMeta(SOURCE_FILE, ' + card.line + ', ' + card.column
      + ', "tool-card", __cardId, ' + javaString(card.path) + ' + "#" + __cardId));')
    lines.push('                this.toolCardsCreated++;')
    lines.push('            } else {')
    lines.push('                boolean pinned = ' + card.binds[':pinned'].code + ';')
    lines.push('                if (widget.isPinned() != pinned) widget.setPinned(pinned);')
    lines.push('                Integer old = prevIdx.get(key);')
    lines.push('                if (old != null && old != i) this.toolCardsMoved++;')
    lines.push('            }')
    lines.push('            orderedCards.add(widget);')
    lines.push('        }')
    lines.push('        for (String oldKey : List.copyOf(this.cardPool.keySet())) {')
    lines.push('            if (!keep.contains(oldKey)) {')
    lines.push('                OreToolCard removed = this.cardPool.remove(oldKey);')
    lines.push('                this.meta.remove(removed);')
    lines.push('                if (removed != null && removed.parent() != null) removed.parent().removeChild(removed);')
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
    lines.push('                this.emptyWrap' + empty.slot + '.addChild(this.emptyLabel' + empty.slot + ');')
    lines.push('                this.meta.put(this.emptyLabel' + empty.slot + ', new SourceMeta(SOURCE_FILE, ' + empty.line + ', ' + empty.column + ', "label", "", ' + javaString(empty.path) + '));')
    lines.push('                this.rawTexts.put(this.emptyLabel' + empty.slot + ', emptyText);')
    lines.push('                this.roles.put(this.emptyLabel' + empty.slot + ', TypeRole.LABEL);')
    lines.push('            }')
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
    const presetPath = path.join(__dirname, 'Preset.vue')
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

    const hubPath = path.join(__dirname, 'ModHub.vue')
    const hubSrc = fs.readFileSync(hubPath, 'utf8')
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
