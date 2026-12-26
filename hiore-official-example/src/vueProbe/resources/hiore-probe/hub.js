((Vue, component, props, bridge) => {
  let nextId = 1
  const nodes = new Map()
  const root = { kind: 'root', nid: 0, children: [], parent: null }
  let theme = 'modern'

  function detach(node) {
    const parent = node.parent
    if (!parent) return
    const idx = parent.children.indexOf(node)
    if (idx >= 0) parent.children.splice(idx, 1)
    node.parent = null
  }

  function drop(node) {
    if (node.kind === 'element') {
      for (const child of node.children.slice()) drop(child)
      nodes.delete(node.nid)
      node.children.length = 0
    }
    node.parent = null
  }

  function nextElementId(parent, startIndex) {
    for (let i = startIndex; i < parent.children.length; i++) {
      const candidate = parent.children[i]
      if (candidate.kind === 'element') return candidate.nid
    }
    return -1
  }

  const renderer = Vue.createRenderer({
    createElement(tag) {
      const nid = nextId++
      const node = { kind: 'element', nid, tag, props: {}, handlers: {}, text: '', children: [], parent: null }
      nodes.set(nid, node)
      bridge.createNode(nid, tag)
      return node
    },
    createText(text) {
      return { kind: 'text', nid: -1, text, parent: null }
    },
    createComment(text) {
      return { kind: 'comment', nid: -1, text, parent: null }
    },
    setText(node, text) {
      node.text = text
    },
    setElementText(node, text) {
      node.text = text
      bridge.setText(node.nid, text)
    },
    patchProp(node, key, prev, next) {
      if (/^on[A-Z]/.test(key)) {
        node.handlers[key] = next
        return
      }
      node.props[key] = next
      if (node.tag === 'hub' && key === 'theme') theme = next ?? 'modern'
      bridge.setProp(node.nid, key, next === undefined ? null : next)
    },
    insert(node, parent, anchor) {
      detach(node)
      node.parent = parent
      const anchorIndex = anchor ? parent.children.indexOf(anchor) : -1
      const insertAt = anchorIndex >= 0 ? anchorIndex : parent.children.length
      parent.children.splice(insertAt, 0, node)
      if (node.kind === 'element') {
        const anchorElementId = nextElementId(parent, insertAt + 1)
        bridge.insertNode(node.nid, parent.nid, anchorElementId)
      }
    },
    remove(node) {
      detach(node)
      const isElement = node.kind === 'element'
      const nid = node.nid
      drop(node)
      if (isElement) bridge.removeNode(nid)
    },
    parentNode(node) {
      return node.parent
    },
    nextSibling(node) {
      if (!node.parent) return null
      const idx = node.parent.children.indexOf(node)
      return idx >= 0 && idx + 1 < node.parent.children.length ? node.parent.children[idx + 1] : null
    }
  })

  const comp = component(Vue)
  const app = renderer.createApp(comp, props)
  app.mount(root)
  return {
    theme,
    file: comp.__hioreFile ?? '',
    locations: comp.__hioreLocs ?? [],
    emit(nid, event, payload) {
      const node = nodes.get(nid)
      if (!node) return false
      if (node.tag === 'button' && 'disabled' in node.props && node.props.disabled !== false) return false
      const handler = node.handlers[event]
      if (typeof handler !== 'function') return false
      handler(payload)
      return true
    },
    nodeCount() {
      return nodes.size
    },
    close() {
      app.unmount()
      if (nodes.size !== 0) throw Error('hub nodes retained after unmount: ' + nodes.size)
    }
  }
})
