// Wraps the user-facing texts of the UI files in t(…) / t`…` (TypeScript AST, so JSX and code are told apart).
const ts = require('ts5'), fs = require('fs')
const files = process.argv.slice(2)
const CSSWORDS = new Set('row click chip on ok no accent card note sub big red green muted v mono l t btn ghost danger block chips wrap full col wide hero section shell inpage dialog items body plain btns sp todo stripe tag empty divider progress nav ic brand pagehead back overlay menu toast slider check f chart budget iconbtn more topbar main spielraum act'.split(' '))
const SKIPATTR = new Set(['class', 'style', 'id', 'key', 'type', 'inputMode', 'viewBox', 'd', 'fill', 'stroke', 'href', 'role', 'autocomplete', 'data-k', 'data-tab', 'data-tx', 'data-rec', 'accept', 'min', 'max', 'step', 'text-anchor', 'font-size', 'font-weight', 'stroke-dasharray', 'stroke-width', 'stroke-linecap', 'stroke-linejoin', 'opacity', 'rx', 'x', 'y', 'cx', 'cy', 'r', 'x1', 'x2', 'y1', 'y2', 'width', 'height', 'value', 'kind', 'color'])
const SKIPCALLS = new Set(['setSetting', 'startsWith', 'endsWith', 'includes', 'getItem', 'setItem', 'removeItem', 'querySelector', 'createElement', 'addEventListener', 'removeEventListener', 'RegExp', 'test', 'split', 'join', 'replace', 'getFileHandle', 'getDirectoryHandle', 'openDB', 'createObjectStore', 'get', 'put', 'delete', 'encode', 'decode', 'TextDecoder', 'select_option', 'evaluate', 'pushState', 'replaceState', 'getAttribute', 'has', 'indexOf', 'warn', 'error', 'log', 'download', 'Blob', 'matchMedia', 'toLocaleString', 'padStart', 'slice'])
function natural(text, loose) {
  const s = text.replace(/\$\{[^}]*\}|\{\d+\}/g, ' ').replace(/&amp;/g, '&').trim()
  if (!/[A-Za-z]/.test(s)) return false
  const words = s.match(/[A-Za-z][A-Za-z'’-]*/g) || []
  if (words.length >= 2 && /\s/.test(s)) {
    if (words.every((w) => CSSWORDS.has(w))) return false
    if (/^[a-z_]+:/.test(s)) return false            // setting keys like "skip:", "rlink:"
    if (/^(width|left|top|height|margin|padding|color|font|display|flex|border|white-space|overflow|background|grid|position)\s*:/.test(s)) return false
    return true
  }
  if (words.length === 1 && /^[A-Z][a-z]{2,}/.test(words[0]) && !/^[A-Z][a-z]+[A-Z]/.test(words[0])) return true // Title-case single words ("Delete")
  // fragments like " / month", "of … income" (loose: templates and JSX runs with values)
  if (loose) return words.some((w) => w.length >= 2 && !CSSWORDS.has(w)) && !/^[a-z_]+:/.test(s) && !/^(px|em|rem|vh|vw)$/.test(words.join(''))
  return /^[^A-Za-z0-9]/.test(text) && words.some((w) => w.length >= 3)
}
function callName(n) { const e = n.expression; return ts.isIdentifier(e) ? e.text : ts.isPropertyAccessExpression(e) ? e.name.text : ts.isNewExpression?.(e) ? '' : '' }
for (const file of files) {
  const src = fs.readFileSync(file, 'utf8')
  const sf = ts.createSourceFile(file, src, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX)
  const edits = [] // [start, end, text]
  const tplText = (node) => { // template literal → its source between the backticks, as written
    return src.slice(node.getStart(sf) + 1, node.getEnd() - 1)
  }
  function skipString(node) {
    const p = node.parent
    if (!p) return true
    if (ts.isImportDeclaration(p) || ts.isExportDeclaration(p) || ts.isLiteralTypeNode(p) || ts.isExternalModuleReference(p)) return true
    if (ts.isPropertyAssignment(p) && p.name === node) return true
    if (ts.isPropertyAssignment(p) && ['id', 'key', 't', 'kind', 'mode', 'type', 'origin', 'tx', 'plan', 'category', 'acc', 'cat', 'from', 'pw'].includes(p.name.getText(sf))) return true
    if (ts.isElementAccessExpression(p)) return true
    if (ts.isBinaryExpression(p) && [ts.SyntaxKind.EqualsEqualsEqualsToken, ts.SyntaxKind.ExclamationEqualsEqualsToken, ts.SyntaxKind.EqualsEqualsToken, ts.SyntaxKind.ExclamationEqualsToken, ts.SyntaxKind.InKeyword].includes(p.operatorToken.kind)) return true
    if (ts.isCaseClause(p)) return true
    if ((ts.isCallExpression(p) || ts.isNewExpression(p)) && SKIPCALLS.has(callName(p))) return true
    if (ts.isTaggedTemplateExpression(p)) return true
    if (ts.isJsxAttribute(p) && SKIPATTR.has(p.name.getText(sf))) return true
    if (ts.isJsxExpression(p) && ts.isJsxAttribute(p.parent) && SKIPATTR.has(p.parent.name.getText(sf))) return true
    // a "t(...)" already
    if (ts.isCallExpression(p) && ts.isIdentifier(p.expression) && ['T', 'tr'].includes(p.expression.text)) return true
    return false
  }
  function visit(node) {
    // JSX children: runs of text and {expressions}
    if (ts.isJsxElement(node) || ts.isJsxFragment(node)) {
      const kids = node.children
      let i = 0
      while (i < kids.length) {
        if (!(ts.isJsxText(kids[i]) || ts.isJsxExpression(kids[i]))) { i++; continue }
        let j = i
        while (j < kids.length && (ts.isJsxText(kids[j]) || ts.isJsxExpression(kids[j]))) j++
        const run = kids.slice(i, j)
        const hasText = run.some((k) => ts.isJsxText(k) && natural(k.getText(sf))) || (run.some((k) => ts.isJsxExpression(k)) && natural(run.map((k) => (ts.isJsxText(k) ? k.getText(sf) : ' {0} ')).join(''), true))
        const exprOk = run.every((k) => ts.isJsxText(k) || (k.expression && !/</.test(k.expression.getText(sf)) && !/[?&|]{1,2}.*\(/.test('') ))
        if (hasText) {
          const exprs = run.filter((k) => ts.isJsxExpression(k) && k.expression)
          const simple = exprs.every((k) => !/<|\bT[`(]/.test(k.expression.getText(sf)))
          if (exprs.length === 0 || simple) {
            const start = run[0].pos, end = run[run.length - 1].end
            let raw = src.slice(start, end)
            const lead = raw.match(/^\s*/)[0], trail = raw.match(/\s*$/)[0]
            let body = raw.slice(lead.length, raw.length - trail.length)
            if (exprs.length === 0) {
              body = body.replace(/\s+/g, ' ').replace(/&amp;/g, '&').replace(/'/g, "\\'")
              edits.push([start, end, `${lead}{T('${body}')}${trail}`])
            } else {
              // {expr} → ${expr}; text collapsed; backticks escaped
              let out = ''
              for (const k of run) {
                if (ts.isJsxText(k)) out += src.slice(k.pos, k.end).replace(/\s+/g, ' ').replace(/&amp;/g, '&').replace(/`/g, '\\`').replace(/\$\{/g, '\\${')
                else if (k.expression) { const x = k.expression; out += '${' + (ts.isBinaryExpression(x) && x.operatorToken.kind === ts.SyntaxKind.AmpersandAmpersandToken ? `(${x.left.getText(sf)}) ? ${x.right.getText(sf)} : ''` : x.getText(sf)) + '}' }
              }
              out = out.trim()
              edits.push([start, end, `${lead}{T\`${out}\`}${trail}`])
            }
            i = j; continue
          }
        }
        i = j
      }
    }
    if (ts.isStringLiteral(node) && natural(node.text) && !skipString(node)) {
      const p = node.parent
      const q = JSON.stringify(node.text).slice(1, -1).replace(/'/g, "\\'")
      if (ts.isJsxAttribute(p)) edits.push([node.getStart(sf), node.getEnd(), `{T('${q}')}`])
      else edits.push([node.getStart(sf), node.getEnd(), `T('${q}')`])
      return
    }
    if ((ts.isTemplateExpression(node) || ts.isNoSubstitutionTemplateLiteral(node)) && !skipString(node)) {
      const raw = tplText(node)
      if (natural(raw, true)) edits.push([node.getStart(sf), node.getStart(sf), 'T'])
      return
    }
    ts.forEachChild(node, visit)
  }
  visit(sf)
  // apply from the end; drop edits nested in an earlier (outer) edit
  edits.sort((a, b) => a[0] - b[0] || b[1] - a[1])
  const kept = []
  let lastEnd = -1
  for (const e of edits) { if (e[0] < lastEnd) continue; kept.push(e); lastEnd = Math.max(lastEnd, e[1]) }
  let out = src
  for (const [s, e, txt] of kept.reverse()) out = out.slice(0, s) + txt + out.slice(e)
  if (kept.length && !/from '\.\.\/i18n'/.test(out)) out = `import { t as T, tr } from '../i18n'\n` + out
  fs.writeFileSync(file, out)
  console.log(file, kept.length)
}
