// ============================================================
// demo_udp.js — Puente UDP <-> WebSocket (sin dependencias)
// ------------------------------------------------------------
// 1. Servidor HTTP en http://localhost:3000 que entrega una página.
// 2. La página abre un WebSocket: el navegador envía "Upgrade: websocket"
//    y el servidor responde "HTTP/1.1 101 Switching Protocols".
// 3. Lo que escribes en la página viaja: navegador -WS-> Node -UDP-> socket
//    UDP (puerto 41234) -> Node -WS-> navegador.
// 4. Cada 5 s se envía un datagrama UDP "heartbeat" que también llega a la página.
//
// Ejecutar:  node demo_udp.js
// ============================================================
const http = require('http');
const crypto = require('crypto');
const dgram = require('dgram');

const HTTP_PORT = 3000;
const UDP_PORT = 41234;
const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11'; // constante del RFC 6455

const clientes = new Set();

// ---------------- UDP ----------------
const udp = dgram.createSocket('udp4');

udp.on('message', (msg, rinfo) => {
  const texto = msg.toString();
  console.log(`[UDP] <- ${rinfo.address}:${rinfo.port}  "${texto}"`);
  for (const sock of clientes) enviarTexto(sock, `UDP recibido de ${rinfo.address}:${rinfo.port} -> ${texto}`);
});

udp.bind(UDP_PORT, () => console.log(`[UDP] Escuchando en udp://0.0.0.0:${UDP_PORT}`));

function enviarUdp(texto) {
  udp.send(Buffer.from(texto), UDP_PORT, '127.0.0.1', (err) => {
    if (err) console.error('[UDP] Error al enviar:', err.message);
    else console.log(`[UDP] -> 127.0.0.1:${UDP_PORT}  "${texto}"`);
  });
}

let contador = 0;
setInterval(() => enviarUdp(`heartbeat #${++contador}`), 5000);

// ---------------- HTTP ----------------
const PAGINA = `<!doctype html>
<html lang="es"><head><meta charset="utf-8"><title>Demo UDP + WebSocket</title>
<style>
 body{font-family:system-ui,sans-serif;max-width:720px;margin:40px auto;padding:0 16px;background:#f6f7f9;color:#1d2330}
 h1{font-size:22px} #log{background:#111827;color:#a7f3d0;padding:12px;border-radius:8px;height:320px;overflow:auto;font:13px monospace}
 input{padding:8px;width:70%} button{padding:8px 14px} .estado{font-weight:600}
</style></head><body>
<h1>Demo UDP ⇄ WebSocket (HTTP 101)</h1>
<p>Estado: <span id="estado" class="estado">conectando…</span></p>
<p>Abre <b>DevTools → Network → filtro "WS"</b> y recarga para ver el <b>101 Switching Protocols</b>.</p>
<input id="txt" placeholder="Mensaje para enviar por UDP"> <button id="btn">Enviar</button>
<pre id="log"></pre>
<script>
 const log = m => { const l = document.getElementById('log'); l.textContent += m + '\\n'; l.scrollTop = l.scrollHeight; };
 const ws = new WebSocket('ws://' + location.host + '/ws');
 ws.onopen = () => { document.getElementById('estado').textContent = 'conectado (101 OK)'; log('WebSocket abierto'); };
 ws.onmessage = e => log('<- ' + e.data);
 ws.onclose = () => { document.getElementById('estado').textContent = 'desconectado'; log('WebSocket cerrado'); };
 const enviar = () => { const t = document.getElementById('txt'); if (!t.value) return; ws.send(t.value); log('-> ' + t.value); t.value=''; };
 document.getElementById('btn').onclick = enviar;
 document.getElementById('txt').onkeydown = e => { if (e.key === 'Enter') enviar(); };
</script></body></html>`;

const server = http.createServer((req, res) => {
  console.log(`[HTTP] ${req.method} ${req.url}`);
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(PAGINA);
});

// ---------------- Handshake WebSocket (HTTP 101) ----------------
server.on('upgrade', (req, socket) => {
  if (req.url !== '/ws' || (req.headers.upgrade || '').toLowerCase() !== 'websocket') {
    socket.end('HTTP/1.1 400 Bad Request\r\n\r\n');
    return;
  }
  const key = req.headers['sec-websocket-key'];
  const accept = crypto.createHash('sha1').update(key + WS_GUID).digest('base64');

  socket.write(
    'HTTP/1.1 101 Switching Protocols\r\n' +
    'Upgrade: websocket\r\n' +
    'Connection: Upgrade\r\n' +
    `Sec-WebSocket-Accept: ${accept}\r\n\r\n`
  );
  console.log('[WS] Petición GET /ws con "Upgrade: websocket"');
  console.log(`[WS]   Sec-WebSocket-Key:    ${key}`);
  console.log(`[WS]   Sec-WebSocket-Accept: ${accept}`);
  console.log('[WS] -> Respondido HTTP/1.1 101 Switching Protocols');

  clientes.add(socket);
  enviarTexto(socket, 'Bienvenido: conexión WebSocket establecida tras HTTP 101');

  let buffer = Buffer.alloc(0);
  socket.on('data', (chunk) => {
    buffer = Buffer.concat([buffer, chunk]);
    let frame;
    while ((frame = leerFrame(buffer))) {
      buffer = buffer.subarray(frame.longitudTotal);
      if (frame.opcode === 0x8) { socket.end(); return; }          // close
      if (frame.opcode === 0x9) { socket.write(crearFrame(frame.payload, 0xA)); continue; } // ping -> pong
      if (frame.opcode === 0x1) {
        const texto = frame.payload.toString();
        console.log(`[WS] <- navegador: "${texto}"`);
        enviarUdp(texto); // reenviar por UDP
      }
    }
  });
  const quitar = () => { clientes.delete(socket); console.log('[WS] Cliente desconectado'); };
  socket.on('close', quitar);
  socket.on('error', quitar);
});

// ---------------- Frames WebSocket (RFC 6455, mínimo) ----------------
function leerFrame(buf) {
  if (buf.length < 2) return null;
  const opcode = buf[0] & 0x0f;
  const enmascarado = (buf[1] & 0x80) !== 0;
  let len = buf[1] & 0x7f;
  let offset = 2;
  if (len === 126) { if (buf.length < 4) return null; len = buf.readUInt16BE(2); offset = 4; }
  else if (len === 127) { if (buf.length < 10) return null; len = Number(buf.readBigUInt64BE(2)); offset = 10; }
  const mascara = enmascarado ? buf.subarray(offset, offset + 4) : null;
  if (enmascarado) offset += 4;
  if (buf.length < offset + len) return null;
  const payload = Buffer.from(buf.subarray(offset, offset + len));
  if (mascara) for (let i = 0; i < payload.length; i++) payload[i] ^= mascara[i % 4];
  return { opcode, payload, longitudTotal: offset + len };
}

function crearFrame(payload, opcode = 0x1) {
  const len = payload.length;
  let cabecera;
  if (len < 126) cabecera = Buffer.from([0x80 | opcode, len]);
  else if (len < 65536) { cabecera = Buffer.alloc(4); cabecera[0] = 0x80 | opcode; cabecera[1] = 126; cabecera.writeUInt16BE(len, 2); }
  else { cabecera = Buffer.alloc(10); cabecera[0] = 0x80 | opcode; cabecera[1] = 127; cabecera.writeBigUInt64BE(BigInt(len), 2); }
  return Buffer.concat([cabecera, payload]);
}

function enviarTexto(socket, texto) {
  if (!socket.destroyed) socket.write(crearFrame(Buffer.from(texto)));
}

server.listen(HTTP_PORT, () => {
  console.log(`[HTTP] Servidor en http://localhost:${HTTP_PORT}`);
  console.log('Abre esa URL en Chrome, F12 -> Network -> filtro WS, y recarga.');
});
