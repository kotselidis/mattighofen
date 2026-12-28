{ // as long as a page holds this line, the server stays
  const hold = () => { new WebSocket(`ws://${location.host}/here`).onclose = () => setTimeout(hold, 1000) }
  hold()
}

const $ = id => document.getElementById(id)
const WIDTH = 1600, HEIGHT = 896
const picture = $('picture'), pen = picture.getContext('2d', { alpha: false })
let socket, waits = 0, asked = 0, soon = null, state = null, wish = {}, held = false
const arrived = []

// ---- the line to the server
function ask() {
  while (asked < 2 && socket?.readyState === WebSocket.OPEN) { asked++; socket.send(JSON.stringify(wish)); wish = {} }
}
function connect() {
  socket = new WebSocket(`ws://${location.host}/town`)
  socket.binaryType = 'arraybuffer'
  socket.onopen = () => { asked = 0; arrived.length = 0; ask() }
  socket.onmessage = e => {
    if (typeof e.data !== 'string') { arrived.push({ bytes: e.data, state: soon }); return }
    const news = JSON.parse(e.data)
    if (news.ready) soon = news.state
    else { $('loading').textContent = news.doing; setTimeout(() => { asked = 0; ask() }, 400) }
  }
  socket.onclose = () => {
    $('loading').hidden = false
    $('loading').textContent = 'The server is gone, calling again'
    setTimeout(connect, Math.min(5000, 500 * 2 ** waits++))
  }
}

let wide = 0, high = 0, scale = 1
function tick() {
  requestAnimationFrame(tick)
  const { clientWidth, clientHeight } = document.documentElement
  if (wide !== clientWidth || high !== clientHeight) {
    wide = clientWidth; high = clientHeight
    scale = Math.max(wide / WIDTH, high / HEIGHT)
    picture.style.width = WIDTH * scale + 'px'
  }
  const next = arrived.shift()
  if (!next) return
  asked--; waits = 0
  ask()
  pen.putImageData(new ImageData(new Uint8ClampedArray(next.bytes), WIDTH, HEIGHT), 0, 0)
  $('loading').hidden = true
  state = next.state
  tell()
}

// ---- what the page says
const set = (id, text) => { if ($(id).textContent !== text) $(id).textContent = text }
const PARTS = [
  [0.06, '1721', 'This is Mattighofen in 1721. Michael Wening engraved it.', ['drawn']],
  [0.62, '1721', 'His houses and his pond now lie in the real valley. The church and the castle behind them are measured, in the shape they have today.', ['drawn', 'measured']],
  [1.2, '1820s', 'About a hundred years later, the emperor has every field and house measured for a tax. Red houses are stone, yellow ones are wood. Their height is a guess.', ['mapped', 'measured', 'guess']],
  [1.88, 'Growing', 'Today’s houses come. First those that stand where the old map has a house. The order of the others is a guess.', ['measured', 'guess', 'mapped']],
  [3, 'Today', 'Mattighofen today, with Schalchen next to it: 4,028 buildings, each measured by laser from a plane.', ['measured']]]
function tell() {
  const [, year, caption, real] = PARTS.find(p => state.time < p[0])
  set('year', year); set('caption', line?.at ? line.text : caption)
  for (const id of ['drawn', 'mapped', 'measured', 'guess']) $(id).classList.toggle('on', real.includes(id))
  document.body.classList.toggle('paper', state.time < 0.72)
  if (!held) $('at').value = state.at
  set('play', state.playing ? 'Pause' : state.at > 0.5 && state.at < state.of - 0.5 ? 'Go on' : 'Start the journey')
  narrate(); pins(); house()
  set('gpu', `Drawn by Java on ${state.gpu.split(',')[0]}`)
}

// ---- the narrator. Her lines were recorded before, and browsers let her speak after a first click
const narrator = new Audio()
let lines = [], line = null, before = 0
fetch('voice/lines.json').then(r => r.json()).then(all => { lines = all }).catch(() => {}) // without her, one can still read
const loud = () => $('voice').ariaPressed === 'true'
function hush() { narrator.pause(); line = null }
function say(next) {
  hush()
  if (!next || !loud()) return
  line = next
  narrator.src = `voice/${next.id}.mp3`
  narrator.play().catch(() => { if (line === next) line = null })
}
narrator.onended = () => { line = null }
/** In the journey, each line has its second. */
function narrate() {
  const { at, playing } = state
  if (playing) {
    const next = lines.find(l => l.at > before && l.at <= at && at - l.at < 1)
    if (next) say(next)
    else if (line?.at && narrator.paused && !narrator.ended && narrator.readyState > 1) narrator.play().catch(hush)
  } else if (line?.at && at < state.of - 0.1) {
    if (held || Math.abs(at - before) > 0.2) hush()
    else narrator.pause()
  }
  before = at < before ? at - 0.01 : at
}
$('voice').onclick = () => {
  const on = !loud()
  $('voice').ariaPressed = on
  $('voice').textContent = on ? 'Voice on' : 'Voice off'
  if (!on) hush()
}

// ---- the houses
const BUILT = ['', 'stone', 'wood']
function place(node, pin) {
  node.style.transform = `translate(${(wide - WIDTH * scale) / 2 + pin.x * WIDTH * scale}px, ${(high - HEIGHT * scale) / 2 + pin.y * HEIGHT * scale}px)`
}
function pins() {
  const box = $('pins'), all = state.mark ? [...state.pins, state.mark] : state.pins
  for (const pin of all) {
    let node = box.querySelector(`[data-key="${pin.key}"]`)
    if (!node) {
      node = document.createElement('button')
      node.dataset.key = pin.key
      if (pin.key) { node.append(Object.assign(document.createElement('span'), { textContent: pin.name })); node.onclick = () => { wish.story = pin.key } }
      else { node.disabled = true; node.ariaHidden = true }
      box.append(node)
    }
    place(node, pin)
    node.classList.toggle('on', state.found?.story?.key === pin.key || !pin.key)
  }
  for (const node of [...box.children]) if (!all.some(p => p.key === node.dataset.key)) node.remove()
}
let read = ''
function house() {
  const { found } = state, now = JSON.stringify(found)
  if (now === read) return
  read = now
  if (found?.story) say(lines.find(l => l.id === found.story.key))
  else if (line && !line.at) hush()
  $('house').hidden = !found
  if (!found) return
  const { today, old, story } = found
  $('who').textContent = story?.name || today?.name || today?.address || (today ? 'A house without an address' : `A house of ${BUILT[old]}`)
  const address = story?.address || (today?.name && today.address)
  $('where').textContent = [address && `${address}.`, today && `Today its roof is ${today.height.toFixed(0)} m above the ground, and it covers ${today.area.toLocaleString('en')} m².`].filter(Boolean).join(' ')
  $('lines').replaceChildren(...(story?.lines ?? []).flatMap(l => [['dt', l.when], ['dd', l.what]].map(([tag, textContent]) => Object.assign(document.createElement(tag), { textContent }))))
  const then = !today ? 'It is on the map of 1824–1830. No house stands in this place today.'
    : ['We find no house here on the map of 1824–1830.', 'The map of 1824–1830 already has a house of stone here.', 'The map of 1824–1830 already has a house of wood here.', 'The map of 1824–1830 has a house on a part of this place.'][today.old]
  $('then').textContent = then + (story?.number ? ` Its number there is ${story.number}, and it still has this number in the land register.` : '')
  $('source').replaceChildren()
  if (story) $('source').append('Source: ', Object.assign(document.createElement('a'), { href: story.link, textContent: 'Wikipedia', target: '_blank', rel: 'noopener' }), ' (German), CC BY-SA 4.0')
}
$('shut').onclick = () => { wish.close = true }

// ---- what the visitor does
$('play').onclick = () => { wish.play = !state?.playing }
$('at').oninput = e => { held = true; wish.at = +e.target.value }
$('at').onchange = () => { setTimeout(() => { held = false }, 600) }
for (const b of document.querySelectorAll('[data-go]')) b.onclick = () => { wish.go = b.dataset.go }
for (const b of document.querySelectorAll('[data-at]')) b.onclick = () => { wish.at = +b.dataset.at }
$('about').onclick = () => $('more').showModal()

const fingers = new Map()
let moved = 0
const spread = () => { const [a, b] = [...fingers.values()]; return Math.hypot(a.x - b.x, a.y - b.y) }
picture.onpointerdown = e => { picture.setPointerCapture(e.pointerId); moved = fingers.size ? 99 : 0; fingers.set(e.pointerId, { x: e.clientX, y: e.clientY }) }
picture.onpointermove = e => {
  const f = fingers.get(e.pointerId)
  if (!f) return
  const dx = e.clientX - f.x, dy = e.clientY - f.y, before = fingers.size === 2 ? spread() : 0
  moved += Math.abs(dx) + Math.abs(dy)
  if (moved < 5) return
  f.x = e.clientX; f.y = e.clientY
  if (fingers.size === 2) wish.zoom = (wish.zoom ?? 1) * spread() / Math.max(1, before)
  else if (e.shiftKey || e.buttons === 2) { const m = wish.move ?? [0, 0]; wish.move = [m[0] - dx / high, m[1] + dy / high] }
  else { const t = wish.turn ?? [0, 0]; wish.turn = [t[0] + dx * 0.22, t[1] + dy * 0.15] }
}
picture.onpointerup = e => {
  if (fingers.delete(e.pointerId) && moved < 5 && e.button === 0) {
    const box = picture.getBoundingClientRect()
    wish.look = [(e.clientX - box.left) / box.width, (e.clientY - box.top) / box.height]
  }
}
picture.onpointercancel = e => fingers.delete(e.pointerId)
picture.oncontextmenu = e => e.preventDefault()
picture.addEventListener('wheel', e => { e.preventDefault(); wish.zoom = (wish.zoom ?? 1) * Math.exp(-e.deltaY * 0.0015) }, { passive: false })
onkeydown = e => {
  if (e.target.matches('input, button') || $('more').open) return
  const turn = { ArrowLeft: [-6, 0], ArrowRight: [6, 0], ArrowUp: [0, 4], ArrowDown: [0, -4] }[e.key]
  if (turn) wish.turn = turn
  else if (e.key === 'Escape') wish.close = true
  else if (e.key === '+') wish.zoom = 1.25
  else if (e.key === '-') wish.zoom = 0.8
  else if (e.key === ' ') { e.preventDefault(); $('play').click() }
}

connect()
tick()
