#!/usr/bin/env python3
"""A5 — simula un SII que acepta la conexión TCP y nunca responde (servidor "tarpit").
Uso: python3 -I 05-sii-sin-respuesta.py <puerto>
Se apuntan SII_URL_* del backend a http://127.0.0.1:<puerto>/... para ver qué hacen los jobs
programados cuando el SII no contesta. Nunca toca el SII real."""
import socket, sys, threading, time
port = int(sys.argv[1])
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("127.0.0.1", port)); s.listen(64)
print(f"tarpit escuchando en 127.0.0.1:{port}", flush=True)
conns = []
while True:
    c, a = s.accept(); conns.append(c)
    print(time.strftime("%H:%M:%S"), "conexión aceptada desde", a, "(no se responde)", flush=True)
