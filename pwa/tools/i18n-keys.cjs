// Lists the translation keys used in the UI (T('…') and T`…`), as they are looked up at run time.
const ts = require('ts5'), fs = require('fs')
const keys = new Map()
for (const file of process.argv.slice(2)) {
  const src = fs.readFileSync(file, 'utf8')
  const sf = ts.createSourceFile(file, src, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX)
  const visit = (n) => {
    if (ts.isCallExpression(n) && ts.isIdentifier(n.expression) && n.expression.text === 'T' && n.arguments[0] && ts.isStringLiteral(n.arguments[0])) keys.set(n.arguments[0].text, file)
    if (ts.isTaggedTemplateExpression(n) && ts.isIdentifier(n.tag) && n.tag.text === 'T') {
      const tp = n.template
      if (ts.isNoSubstitutionTemplateLiteral(tp)) keys.set(tp.text, file)
      else keys.set(tp.head.text + tp.templateSpans.map((s, i) => `{${i}}` + s.literal.text).join(''), file)
    }
    ts.forEachChild(n, visit)
  }
  visit(sf)
}
console.log(JSON.stringify([...keys.keys()], null, 0))
