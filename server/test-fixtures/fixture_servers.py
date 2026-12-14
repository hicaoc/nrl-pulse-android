import base64
import hashlib
import json
import socket
import struct
import threading


class FixtureError(RuntimeError):
    pass


class _BaseFixture:
    def __init__(self):
        self.received = None
        self.port = None
        self._socket = None
        self._thread = None
        self._stop = threading.Event()
        self._error = None

    def __enter__(self):
        self._socket = self._make_socket()
        self.port = self._socket.getsockname()[1]
        self._socket.settimeout(0.2)
        self._thread = threading.Thread(target=self._run_guard, daemon=True)
        self._thread.start()
        return self

    def _run_guard(self):
        try:
            self._run()
        except OSError as error:
            if not self._stop.is_set():
                self._error = error
        except Exception as error:
            self._error = error

    def __exit__(self, exc_type, exc_value, traceback):
        self._stop.set()
        try:
            self._socket.close()
        finally:
            self._thread.join(timeout=2)
        if self._thread.is_alive():
            raise FixtureError("Fixture thread did not stop")
        if self._error:
            raise FixtureError(str(self._error)) from self._error


class NrlUdpFixture(_BaseFixture):
    def _make_socket(self):
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.bind(("127.0.0.1", 0))
        return sock

    def _run(self):
        while not self._stop.is_set():
            try:
                data, address = self._socket.recvfrom(65_507)
            except socket.timeout:
                continue
            self.received = data
            self._socket.sendto(data, address)
            return


class HomebrewFixture(NrlUdpFixture):
    salt = b"\x01\x02\x03\x04"

    def _run(self):
        while not self._stop.is_set():
            try:
                data, address = self._socket.recvfrom(65_507)
            except socket.timeout:
                continue
            if not data.startswith(b"RPTL") or len(data) != 8:
                raise FixtureError("Expected an eight-byte RPTL packet")
            self.received = data
            self._socket.sendto(b"RPTACK" + self.salt, address)
            return


class _TcpFixture(_BaseFixture):
    def _make_socket(self):
        sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind(("127.0.0.1", 0))
        sock.listen(1)
        return sock

    def _run(self):
        while not self._stop.is_set():
            try:
                connection, _ = self._socket.accept()
            except socket.timeout:
                continue
            with connection:
                connection.settimeout(2)
                self.handle(connection)
            return

    def handle(self, connection):
        raise NotImplementedError


class MqttFixture(_TcpFixture):
    def handle(self, connection):
        header = _read_exact(connection, 2)
        remaining = header[1]
        if header[0] >> 4 != 1 or remaining & 0x80:
            raise FixtureError("Fixture only accepts a simple one-byte-length CONNECT")
        payload = _read_exact(connection, remaining)
        self.received = header + payload
        connection.sendall(b"\x20\x02\x00\x00")


class AprsFixture(_TcpFixture):
    position = b"BG4HAM-7>APNRL,TCPIP*:=3203.62N/11847.81E>NRL fixture\r\n"

    def handle(self, connection):
        data = bytearray()
        while not data.endswith(b"\n"):
            chunk = connection.recv(1024)
            if not chunk:
                raise FixtureError("APRS login ended before newline")
            data.extend(chunk)
            if len(data) > 4096:
                raise FixtureError("APRS login is too long")
        self.received = bytes(data)
        connection.sendall(b"# logresp N0CALL verified\r\n" + self.position)


class WebSocketFixture(_TcpFixture):
    def handle(self, connection):
        request = bytearray()
        while b"\r\n\r\n" not in request:
            chunk = connection.recv(4096)
            if not chunk:
                raise FixtureError("WebSocket handshake ended early")
            request.extend(chunk)
            if len(request) > 16_384:
                raise FixtureError("WebSocket handshake is too large")
        lines = bytes(request).decode("latin-1").split("\r\n")
        headers = {}
        for line in lines[1:]:
            if ":" in line:
                key, value = line.split(":", 1)
                headers[key.strip().lower()] = value.strip()
        key = headers.get("sec-websocket-key")
        if not key or headers.get("upgrade", "").lower() != "websocket":
            raise FixtureError("Invalid WebSocket Upgrade request")
        accept = base64.b64encode(hashlib.sha1(
            (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode("ascii")
        ).digest()).decode("ascii")
        connection.sendall(
            b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"
            b"Connection: Upgrade\r\nSec-WebSocket-Accept: " + accept.encode("ascii") + b"\r\n\r\n"
        )
        opcode, payload = _read_websocket_frame(connection)
        if opcode != 1:
            raise FixtureError("Expected a text WebSocket frame")
        self.received = payload
        message = json.loads(payload.decode("utf-8"))
        if message.get("action") != "ping":
            raise FixtureError("Expected application-level ping")
        response = b'{"action":"pong"}'
        connection.sendall(_websocket_frame(1, response))


def _read_websocket_frame(connection):
    header = _read_exact(connection, 2)
    opcode = header[0] & 0x0F
    masked = bool(header[1] & 0x80)
    length = header[1] & 0x7F
    if length == 126:
        length = struct.unpack("!H", _read_exact(connection, 2))[0]
    elif length == 127:
        length = struct.unpack("!Q", _read_exact(connection, 8))[0]
    if length > 1_048_576:
        raise FixtureError("WebSocket frame is too large")
    if not masked:
        raise FixtureError("Client WebSocket frame must be masked")
    mask = _read_exact(connection, 4)
    payload = _read_exact(connection, length)
    return opcode, bytes(value ^ mask[index % 4] for index, value in enumerate(payload))


def _websocket_frame(opcode, payload):
    first = 0x80 | opcode
    if len(payload) < 126:
        header = bytes([first, len(payload)])
    elif len(payload) <= 0xFFFF:
        header = bytes([first, 126]) + struct.pack("!H", len(payload))
    else:
        header = bytes([first, 127]) + struct.pack("!Q", len(payload))
    return header + payload


def _read_exact(connection, count):
    result = bytearray()
    while len(result) < count:
        chunk = connection.recv(count - len(result))
        if not chunk:
            raise FixtureError("Unexpected end of TCP stream")
        result.extend(chunk)
    return bytes(result)
