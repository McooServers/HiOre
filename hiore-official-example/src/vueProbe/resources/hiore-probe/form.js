((Vue, component) => {
  const fields = []
  let layout = []
  let theme = 'modern'
  const renderer = Vue.createRenderer({
    createElement(type) { return { type, text: '', children: [] } },
    setElementText(node, text) { node.text = text },
    patchProp(node, key, old, value) { node[key] = value },
    insert(node, parent) {
      if (node.type === 'form') {
        theme = node.theme ?? 'modern'
        layout = node.children
      } else if (node.type === 'div') {
        parent.children.push({ direction: node.direction, children: node.children })
      } else {
        parent.children.push(fields.push(node) - 1)
      }
      node.parent = parent
    },
    remove() { fields.length = 0 },
    parentNode: node => node.parent,
    nextSibling: () => null
  })
  const comp = component(Vue)
  const app = renderer.createApp(comp)
  app.component('toggle', {
    inheritAttrs: false,
    setup(props, { attrs }) { return () => Vue.h('toggle', attrs) }
  })
  app.mount({})
  return {
    fields, theme, layout,
    file: comp.__hioreFile ?? '',
    locations: comp.__hioreLocs ?? [],
    event(index, value) {
      const node = fields[index]
      if (node.type === 'button' && 'disabled' in node && node.disabled !== false) return
      const handler = { input: 'onInput', toggle: 'onChange', button: 'onClick' }[node.type]
      node[handler](value)
    },
    close() {
      app.unmount()
      if (fields.length) throw Error('form retained after unmount')
    }
  }
})
