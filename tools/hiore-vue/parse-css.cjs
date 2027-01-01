const postcss = require('postcss')

const SPACE_VAR_REGEX = /^var\(\s*(--space-[a-z0-9-]+)\s*\)$/
const SIZE_VAR_REGEX = /^var\(\s*(--size-[a-z0-9-]+)\s*\)$/
const CLASS_SELECTOR_REGEX = /^\.[A-Za-z_][A-Za-z0-9_-]*$/
const RAW_UNIT_REGEX = /(?:^|\s|,|\()-?\d+(?:\.\d+)?(?:px|rem|em|pt|vh|vw|%)(?=$|\s|,|\))/i
const COLOR_VALUE_REGEX = /#[0-9a-fA-F]{3,8}\b|\b(?:rgba?|hsla?|oklch|oklab|lab|lch)\s*\(/i

const FORBIDDEN_COLOR_PROPS = new Set([
  'color', 'background-color', 'border-color',
  'border-top-color', 'border-right-color', 'border-bottom-color', 'border-left-color',
  'outline', 'outline-color', 'fill', 'stroke', 'text-shadow'
])

const SPACE_SUGGESTIONS = [
  [0, '0'],
  [2, 'var(--space-xxs)'],
  [4, 'var(--space-xs)'],
  [8, 'var(--space-sm)'],
  [12, 'var(--space-md)'],
  [16, 'var(--space-lg)'],
  [24, 'var(--space-xl)'],
  [32, 'var(--space-xxl)']
]

const DIRECTION_MAP = {
  row: 'row',
  column: 'column',
  'row-reverse': 'row-reverse',
  'column-reverse': 'column-reverse'
}

const ALIGN_VALUE_MAP = {
  'flex-start': 'start',
  start: 'start',
  center: 'center',
  'flex-end': 'end',
  end: 'end',
  stretch: 'stretch'
}

const JUSTIFY_VALUE_MAP = {
  'flex-start': 'start',
  start: 'start',
  center: 'center',
  'flex-end': 'end',
  end: 'end',
  'space-between': 'space-between'
}

function suggestSpaceToken(raw) {
  const m = String(raw).match(/(-?\d+(?:\.\d+)?)px/i)
  if (!m) return 'var(--space-xs | --space-sm | --space-md | --space-lg | --space-xl | --space-xxl)'
  const num = Number(m[1])
  let best = SPACE_SUGGESTIONS[0]
  let bestDiff = Math.abs(num - best[0])
  for (const cand of SPACE_SUGGESTIONS) {
    const diff = Math.abs(num - cand[0])
    if (diff < bestDiff) {
      best = cand
      bestDiff = diff
    }
  }
  return best[1]
}

function expandFourSides(tokens, declNode, locFail) {
  if (tokens.length === 1) return [tokens[0], tokens[0], tokens[0], tokens[0]]
  if (tokens.length === 2) return [tokens[0], tokens[1], tokens[0], tokens[1]]
  if (tokens.length === 3) return [tokens[0], tokens[1], tokens[2], tokens[1]]
  if (tokens.length === 4) return [tokens[0], tokens[1], tokens[2], tokens[3]]
  locFail(declNode, declNode.prop + ' 仅支持 1 到 4 个间距 Token', 'CSS_INVALID_VALUE')
}

function mergeSides(target, source) {
  if (!source) return target
  const out = target ? target.slice() : [null, null, null, null]
  for (let i = 0; i < 4; i++) {
    if (source[i] !== null && source[i] !== undefined) out[i] = source[i]
  }
  return out
}

function mergeLayout(base, override) {
  const out = Object.assign({}, base)
  for (const [k, v] of Object.entries(override || {})) {
    if (k === 'paddingInsets') {
      out.paddingInsets = mergeSides(out.paddingInsets, v)
      delete out.padding
    } else if (k === 'marginInsets') {
      out.marginInsets = mergeSides(out.marginInsets, v)
    } else if (k === 'gapToken') {
      out.gapToken = v
      delete out.gap
      delete out.rowGapToken
      delete out.columnGapToken
    } else if (k === 'widthToken') {
      out.widthToken = v
      delete out.width
    } else {
      out[k] = v
    }
  }
  return out
}

function parseStyles(styleBlocks, schema, file, fail) {
  const cssMap = new Map()
  if (!styleBlocks || styleBlocks.length === 0) return cssMap

  const cssSpec = schema.css || {}
  const allowedProps = new Set(cssSpec.properties || [])
  const spaceTokens = cssSpec.spaceTokens || {}
  const sizeTokens = cssSpec.sizeTokens || {}

  function parseSpaceValue(raw, declNode, locFail) {
    const trimmed = raw.trim()
    if (trimmed === '0') return 'Space.NONE'
    const m = trimmed.match(SPACE_VAR_REGEX)
    if (m && Object.hasOwn(spaceTokens, m[1])) return spaceTokens[m[1]]
    if (RAW_UNIT_REGEX.test(trimmed)) {
      locFail(declNode, '禁止硬编码尺寸 "' + trimmed + '"，建议改为 ' + suggestSpaceToken(trimmed), 'CSS_HARDCODED_VALUE')
    }
    locFail(declNode, declNode.prop + ' 仅支持 0 或 ' + Object.keys(spaceTokens).map(k => 'var(' + k + ')').join(' / '), 'CSS_INVALID_VALUE')
  }

  function parseSizeValue(raw, allowZero, allowAuto, declNode, locFail) {
    const trimmed = raw.trim()
    if (allowAuto && trimmed === 'auto') return null
    if (allowZero && trimmed === '0') return 'Space.NONE'
    const m = trimmed.match(SIZE_VAR_REGEX)
    if (m && Object.hasOwn(sizeTokens, m[1])) return sizeTokens[m[1]]
    const sm = trimmed.match(SPACE_VAR_REGEX)
    if (sm && Object.hasOwn(spaceTokens, sm[1])) return spaceTokens[sm[1]]
    if (RAW_UNIT_REGEX.test(trimmed)) {
      locFail(declNode, '禁止硬编码尺寸 "' + trimmed + '"，请使用 var(--size-*) 或 var(--space-*) Token', 'CSS_HARDCODED_VALUE')
    }
    locFail(declNode, declNode.prop + ' 仅支持 ' + (allowAuto ? 'auto / ' : '')
      + (allowZero ? '0 / ' : '') + 'var(--size-*) / var(--space-*)', 'CSS_INVALID_VALUE')
  }

  for (const block of styleBlocks) {
    if (block.lang && block.lang !== 'css') {
      fail(block, 'style 仅支持原生 CSS 子集，不支持 lang="' + block.lang + '"', 'CSS_UNSUPPORTED_LANG')
    }
    if (block.module) {
      fail(block, 'style 暂不支持 CSS Modules（module 属性），请使用 <style scoped> 或 <style>', 'CSS_UNSUPPORTED_ATTR')
    }
    const lineOffset = (block.loc?.start?.line ?? 1) - 1
    const locFail = (astNode, message, code) => {
      const startLine = astNode?.source?.start?.line ?? 1
      const startCol = astNode?.source?.start?.column ?? 1
      const line = startLine + lineOffset
      const column = startCol
      throw Object.assign(Error(file + ':' + line + ':' + column + ' ' + message), {
        code,
        loc: { line, column }
      })
    }

    let root
    try {
      root = postcss.parse(block.content, { from: file })
    } catch (err) {
      const line = (err.line ?? 1) + lineOffset
      const column = err.column ?? 1
      throw Object.assign(Error(file + ':' + line + ':' + column + ' CSS 语法错误: ' + err.reason), {
        code: 'CSS_SYNTAX',
        loc: { line, column }
      })
    }

    for (const node of root.nodes || []) {
      if (node.type === 'comment') continue
      if (node.type === 'atrule') {
        locFail(node, 'CSS 子集暂不支持 @' + node.name + ' 规则', 'CSS_UNSUPPORTED_SELECTOR')
      }
      if (node.type !== 'rule') {
        locFail(node, 'CSS 子集不支持规则类型: ' + node.type, 'CSS_UNSUPPORTED_SELECTOR')
      }
      const selectors = node.selector.split(',').map(s => s.trim()).filter(Boolean)
      if (!selectors.length) {
        locFail(node, '空 CSS 选择器', 'CSS_UNSUPPORTED_SELECTOR')
      }
      for (const sel of selectors) {
        if (!CLASS_SELECTOR_REGEX.test(sel)) {
          locFail(node, 'CSS 仅支持单类选择器（如 .panel），不支持 "' + sel + '"', 'CSS_UNSUPPORTED_SELECTOR')
        }
      }

      const declStyle = {}
      for (const child of node.nodes || []) {
        if (child.type === 'comment') continue
        if (child.type !== 'decl') {
          locFail(child, 'CSS 规则内不支持嵌套块或 @ 规则', 'CSS_UNSUPPORTED_SELECTOR')
        }
        const prop = child.prop.trim().toLowerCase()
        const rawVal = child.value.trim()
        if (child.important) {
          locFail(child, 'CSS 子集不支持 !important', 'CSS_INVALID_VALUE')
        }
        if (FORBIDDEN_COLOR_PROPS.has(prop) || COLOR_VALUE_REGEX.test(rawVal)) {
          locFail(child, '禁止在 CSS 中硬编码颜色（' + prop + ': ' + rawVal + '），请通过主题或组件 variant/role 控制外观', 'CSS_FORBIDDEN_COLOR')
        }
        const label = /^--hiore-label-(normal|selected|muted|disabled)-color$/.exec(prop)
        if (label) {
          const match = /^var\(\s*--color-([a-z][a-z-]*)\s*\)$/.exec(rawVal)
          if (!match || !cssSpec.labelColorRoles.includes(match[1])) {
            locFail(child, prop + ' 仅支持 ColorRole，例如 var(--color-text-on-light)', 'CSS_INVALID_VALUE')
          }
          declStyle['label.' + label[1] + '.color'] = match[1]
          continue
        }
        const part = /^--hiore-(?:(track-on|track-off|track|thumb|fill|knob|base|selection)-)?(?:(hover|pressed|disabled|focused)-)?(border-radius|background|border|box-shadow)$/.exec(prop)
        if (part || Object.hasOwn(cssSpec.panelTokens, prop)) {
          const family = cssSpec.panelTokens[part ? part[3] : prop]
          const match = /^var\(\s*--(radius|material|border|shadow)-([a-z][a-z0-9]*(?:-[a-z0-9]+)*)\s*\)$/.exec(rawVal)
          if (!match || match[1] !== family || (family === 'radius' && !cssSpec.radiusTokens.includes(match[2]))) {
            locFail(child, prop + ' 仅支持 var(--' + family + '-*) 主题 Token', 'CSS_INVALID_VALUE')
          }
          const name = part ? [part[1] || '', part[2] || '', family].join('.') : family
          declStyle[name] = match[2]
          continue
        }
        if (!allowedProps.has(prop)) {
          locFail(child, 'CSS 属性 "' + prop + '" 不在支持子集内，可用: ' + [...allowedProps].join(', '), 'CSS_UNSUPPORTED_PROPERTY')
        }
        if (RAW_UNIT_REGEX.test(rawVal)) {
          locFail(child, '禁止硬编码尺寸 "' + prop + ': ' + rawVal + '"，建议改为 ' + suggestSpaceToken(rawVal), 'CSS_HARDCODED_VALUE')
        }

        switch (prop) {
          case 'display':
            if (rawVal !== 'flex') {
              locFail(child, 'display 仅支持 flex', 'CSS_INVALID_VALUE')
            }
            declStyle.display = 'flex'
            break
          case 'flex-direction':
            if (!Object.hasOwn(DIRECTION_MAP, rawVal)) {
              locFail(child, 'flex-direction 仅支持 row | column | row-reverse | column-reverse', 'CSS_INVALID_VALUE')
            }
            declStyle.direction = DIRECTION_MAP[rawVal]
            break
          case 'align-items':
            if (!Object.hasOwn(ALIGN_VALUE_MAP, rawVal)) {
              locFail(child, 'align-items 仅支持 flex-start | start | center | flex-end | end | stretch', 'CSS_INVALID_VALUE')
            }
            declStyle.align = ALIGN_VALUE_MAP[rawVal]
            break
          case 'justify-content':
            if (!Object.hasOwn(JUSTIFY_VALUE_MAP, rawVal)) {
              locFail(child, 'justify-content 仅支持 flex-start | start | center | flex-end | end | space-between', 'CSS_INVALID_VALUE')
            }
            declStyle.justify = JUSTIFY_VALUE_MAP[rawVal]
            break
          case 'flex-wrap':
            if (rawVal !== 'nowrap' && rawVal !== 'wrap') {
              locFail(child, 'flex-wrap 仅支持 nowrap | wrap', 'CSS_INVALID_VALUE')
            }
            declStyle.wrap = rawVal
            break
          case 'flex-grow':
            if (!['0', '1', '2', '3'].includes(rawVal)) {
              locFail(child, 'flex-grow 仅支持 0 | 1 | 2 | 3', 'CSS_INVALID_VALUE')
            }
            declStyle.grow = rawVal
            break
          case 'flex-shrink':
            if (rawVal !== '0' && rawVal !== '1') {
              locFail(child, 'flex-shrink 仅支持 0 | 1', 'CSS_INVALID_VALUE')
            }
            declStyle.shrink = rawVal
            break
          case 'gap': {
            const parts = rawVal.split(/\s+/)
            if (parts.length === 1) {
              declStyle.gapToken = parseSpaceValue(parts[0], child, locFail)
            } else if (parts.length === 2) {
              declStyle.rowGapToken = parseSpaceValue(parts[0], child, locFail)
              declStyle.columnGapToken = parseSpaceValue(parts[1], child, locFail)
            } else {
              locFail(child, 'gap 仅支持 1 或 2 个间距 Token', 'CSS_INVALID_VALUE')
            }
            break
          }
          case 'row-gap':
            declStyle.rowGapToken = parseSpaceValue(rawVal, child, locFail)
            break
          case 'column-gap':
            declStyle.columnGapToken = parseSpaceValue(rawVal, child, locFail)
            break
          case 'padding': {
            const tokens = rawVal.split(/\s+/).map(part => parseSpaceValue(part, child, locFail))
            declStyle.paddingInsets = expandFourSides(tokens, child, locFail)
            break
          }
          case 'padding-top':
            declStyle.paddingInsets = mergeSides(declStyle.paddingInsets, [parseSpaceValue(rawVal, child, locFail), null, null, null])
            break
          case 'padding-right':
            declStyle.paddingInsets = mergeSides(declStyle.paddingInsets, [null, parseSpaceValue(rawVal, child, locFail), null, null])
            break
          case 'padding-bottom':
            declStyle.paddingInsets = mergeSides(declStyle.paddingInsets, [null, null, parseSpaceValue(rawVal, child, locFail), null])
            break
          case 'padding-left':
            declStyle.paddingInsets = mergeSides(declStyle.paddingInsets, [null, null, null, parseSpaceValue(rawVal, child, locFail)])
            break
          case 'margin': {
            const tokens = rawVal.split(/\s+/).map(part => parseSpaceValue(part, child, locFail))
            declStyle.marginInsets = expandFourSides(tokens, child, locFail)
            break
          }
          case 'margin-top':
            declStyle.marginInsets = mergeSides(declStyle.marginInsets, [parseSpaceValue(rawVal, child, locFail), null, null, null])
            break
          case 'margin-right':
            declStyle.marginInsets = mergeSides(declStyle.marginInsets, [null, parseSpaceValue(rawVal, child, locFail), null, null])
            break
          case 'margin-bottom':
            declStyle.marginInsets = mergeSides(declStyle.marginInsets, [null, null, parseSpaceValue(rawVal, child, locFail), null])
            break
          case 'margin-left':
            declStyle.marginInsets = mergeSides(declStyle.marginInsets, [null, null, null, parseSpaceValue(rawVal, child, locFail)])
            break
          case 'width':
            declStyle.widthToken = parseSizeValue(rawVal, false, true, child, locFail)
            break
          case 'min-width':
            declStyle.minWidthToken = parseSizeValue(rawVal, true, false, child, locFail)
            break
          case 'max-width':
            declStyle.maxWidthToken = parseSizeValue(rawVal, false, false, child, locFail)
            break
          case 'height':
            declStyle.heightToken = parseSizeValue(rawVal, false, true, child, locFail)
            break
          case 'min-height':
            declStyle.minHeightToken = parseSizeValue(rawVal, true, false, child, locFail)
            break
          case 'max-height':
            declStyle.maxHeightToken = parseSizeValue(rawVal, false, false, child, locFail)
            break
          default:
            locFail(child, '未支持的 CSS 属性: ' + prop, 'CSS_UNSUPPORTED_PROPERTY')
        }
      }

      for (const sel of selectors) {
        const className = sel.slice(1)
        const existing = cssMap.get(className) || {}
        cssMap.set(className, mergeLayout(existing, declStyle))
      }
    }
  }

  return cssMap
}

function resolveClassLayout(classAttrValue, cssMap, node, fail, target) {
  const names = String(classAttrValue ?? '').trim().split(/\s+/).filter(Boolean)
  let merged = {}
  for (const name of names) {
    if (!cssMap.has(name)) {
      fail(node, '未在 <style> 中定义的 CSS 类: .' + name, 'UNKNOWN_CSS_CLASS')
    }
    merged = mergeLayout(merged, cssMap.get(name))
  }
  const parts = panelParts[target]
  for (const key of Object.keys(merged)) {
    if (key.startsWith('label.')) {
      if (target !== 'segmented') fail(node, '文字状态色仅支持 segmented', 'CSS_PANEL_TARGET')
    } else if (key.includes('.')) {
      const [part, state] = key.split('.')
      if (!parts || !parts.includes(part || parts[0]) || (state && ['surface', 'modal'].includes(target))) {
        fail(node, '当前组件不支持指定的面板部件或状态', 'CSS_PANEL_TARGET')
      }
    } else if (['radius', 'material', 'border', 'shadow'].includes(key)) {
      if (!parts) fail(node, '当前组件不支持面板外观', 'CSS_PANEL_TARGET')
    } else if (target === 'modal') {
      fail(node, 'modal 的 class 仅支持面板外观属性', 'CSS_PANEL_TARGET')
    }
  }
  return merged
}

function hasPanelStyle(layout) {
  return !!layout && !!(layout.radius || layout.material || layout.border || layout.shadow ||
    Object.keys(layout).some(key => key.includes('.')))
}

const { panelParts } = require('./hiore-schema.json').css

module.exports = { parseStyles, resolveClassLayout, mergeLayout, hasPanelStyle }
