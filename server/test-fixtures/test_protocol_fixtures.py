import socket
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fixture_servers import AprsFixture, HomebrewFixture, MqttFixture, NrlUdpFixture, WebSocketFixture


class ProtocolFixtureTest(unittest.TestCase):
    def test_nrl_udp_echoes_exact_datagram(self):
        packet = bytes.fromhex("4e524c320030") + bytes(42)
        with NrlUdpFixture() as fixture:
            sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            sock.settimeout(2)
            sock.sendto(packet, ("127.0.0.1", fixture.port))
            response, _ = sock.recvfrom(2048)
            sock.close()
        self.assertEqual(packet, response)
        self.assertEqual(packet, fixture.received)

    def test_homebrew_rptl_receives_salted_ack(self):
        packet = b"RPTL" + (4609999).to_bytes(4, "big")
        with HomebrewFixture() as fixture:
            sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            sock.settimeout(2)
            sock.sendto(packet, ("127.0.0.1", fixture.port))
            response, _ = sock.recvfrom(64)
            sock.close()
        self.assertEqual(b"RPTACK", response[:6])
        self.assertEqual(4, len(response[6:]))
        self.assertEqual(packet, fixture.received)

    def test_mqtt_connect_receives_successful_connack(self):
        connect = b"\x10\x0d\x00\x04MQTT\x04\x02\x00\x3c\x00\x01A"
        with MqttFixture() as fixture:
            with socket.create_connection(("127.0.0.1", fixture.port), timeout=2) as sock:
                sock.sendall(connect)
                response = sock.recv(4)
        self.assertEqual(b"\x20\x02\x00\x00", response)
        self.assertEqual(connect, fixture.received)

    def test_aprs_login_receives_position_line(self):
        with AprsFixture() as fixture:
            with socket.create_connection(("127.0.0.1", fixture.port), timeout=2) as sock:
                sock.sendall(b"user N0CALL pass 12345 vers NRLTest 1.0\r\n")
                response = b""
                while not response.endswith(b"\n"):
                    response += sock.recv(1024)
        self.assertIn(b"BG4HAM", response)
        self.assertTrue(fixture.received.startswith(b"user N0CALL"))
    def test_websocket_upgrade_and_masked_ping_receive_pong(self):
        with WebSocketFixture() as fixture:
            with socket.create_connection(("127.0.0.1", fixture.port), timeout=2) as sock:
                sock.sendall(
                    b"GET /ws/calls HTTP/1.1\r\nHost: localhost\r\n"
                    b"Upgrade: websocket\r\nConnection: Upgrade\r\n"
                    b"Sec-WebSocket-Key: AAECAwQFBgcICQoLDA0ODw==\r\n"
                    b"Sec-WebSocket-Version: 13\r\n\r\n"
                )
                response = b""
                while b"\r\n\r\n" not in response:
                    response += sock.recv(1024)
                self.assertIn(b"HTTP/1.1 101", response)
                payload = b'{"action":"ping"}'
                mask = b"\x01\x02\x03\x04"
                masked = bytes(value ^ mask[index % 4] for index, value in enumerate(payload))
                sock.sendall(bytes([0x81, 0x80 | len(payload)]) + mask + masked)
                header = sock.recv(2)
                length = header[1] & 0x7F
                body = b""
                while len(body) < length:
                    body += sock.recv(length - len(body))
        self.assertEqual(b'{"action":"pong"}', body)
        self.assertEqual(payload, fixture.received)


if __name__ == "__main__":
    unittest.main()
