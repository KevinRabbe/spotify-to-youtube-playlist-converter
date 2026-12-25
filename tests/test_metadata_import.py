import binascii
import hashlib
import io
import os
import struct
import tempfile
import unittest
import wave
import zlib

from fastapi.testclient import TestClient
from mutagen.id3 import APIC, ID3, TALB, TIT2, TPE1

import main
from test_support import AuthenticatedTestClient


def png_fixture() -> bytes:
    def chunk(name: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + name
            + payload
            + struct.pack(">I", binascii.crc32(name + payload) & 0xFFFFFFFF)
        )

    header = struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0)
    pixel = zlib.compress(b"\x00\x14\x8c\xe0\xff")
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", pixel) + chunk(b"IEND", b"")


def tagged_mp3_fixture(cover: bytes, *, title: str = "Synthetic Title") -> bytes:
    tags = ID3()
    tags.add(TIT2(encoding=3, text=[title]))
    tags.add(TPE1(encoding=3, text=["Synthetic Artist"]))
    tags.add(TALB(encoding=3, text=["Synthetic Album"]))
    tags.add(APIC(encoding=3, mime="image/png", type=3, desc="cover", data=cover))
    tag_bytes = io.BytesIO()
    tags.save(tag_bytes)

    # MPEG-1 Layer III, 128 kbps, 44.1 kHz; complete synthetic frames are enough
    # for Mutagen's metadata/duration parser and are never decoded or played.
    frame_header = bytes.fromhex("fffb9064")
    frame_size = 417
    return tag_bytes.getvalue() + (frame_header + bytes(frame_size - len(frame_header))) * 60


def tagged_wav_fixture(*, title: str, artist: str, album: str, seconds: int = 2) -> bytes:
    audio = io.BytesIO()
    with wave.open(audio, "wb") as stream:
        stream.setnchannels(1)
        stream.setsampwidth(2)
        stream.setframerate(8000)
        stream.writeframes(b"\x00\x00" * (8000 * seconds))
    data = bytearray(audio.getvalue())

    def info_field(name: bytes, value: str) -> bytes:
        payload = value.encode("cp1252") + b"\x00"
        field = name + struct.pack("<I", len(payload)) + payload
        return field + (b"\x00" if len(payload) & 1 else b"")

    info = b"INFO" + info_field(b"INAM", title) + info_field(b"IART", artist) + info_field(b"IPRD", album)
    list_chunk = b"LIST" + struct.pack("<I", len(info)) + info
    data.extend(list_chunk + (b"\x00" if len(info) & 1 else b""))
    struct.pack_into("<I", data, 4, len(data) - 8)
    return bytes(data)


def metadata_only_flac_fixture() -> bytes:
    """Return a FLAC metadata stream with no audio frame, which is not playable audio."""
    sample_rate, channels, bits_per_sample, total_samples = 44100, 2, 16, 88200
    packed_stream_info = (
        (sample_rate << 44)
        | ((channels - 1) << 41)
        | ((bits_per_sample - 1) << 36)
        | total_samples
    )
    stream_info = (
        struct.pack(">HH", 4096, 4096)
        + bytes(6)
        + packed_stream_info.to_bytes(8, "big")
        + bytes(16)
    )

    def metadata_block(kind: int, payload: bytes, *, last: bool = False) -> bytes:
        return bytes([(0x80 if last else 0) | kind]) + len(payload).to_bytes(3, "big") + payload

    vendor = b"synthetic metadata-only fixture"
    comments = (b"TITLE=Metadata-only", b"ARTIST=No audio frames", b"ALBUM=Invalid")
    vorbis = (
        len(vendor).to_bytes(4, "little")
        + vendor
        + len(comments).to_bytes(4, "little")
        + b"".join(len(comment).to_bytes(4, "little") + comment for comment in comments)
    )
    return b"fLaC" + metadata_block(0, stream_info) + metadata_block(4, vorbis, last=True)


class MetadataImportTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        self.client = AuthenticatedTestClient(main.app)
        self.assertEqual(self.client.get("/api/library").status_code, 200)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        self.temp.cleanup()

    def test_import_reads_id3_metadata_and_serves_content_addressed_cover_only_to_library_owner(self):
        cover = png_fixture()
        response = self.client.post(
            "/api/library/import",
            files={"files": ("ignored-filename.mp3", tagged_mp3_fixture(cover), "audio/mpeg")},
        )
        self.assertEqual(response.status_code, 200, response.text)
        imported = response.json()["imported"]
        self.assertEqual(len(imported), 1)
        track_id = imported[0]["track_id"]
        track = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(track["title"], "Synthetic Title")
        self.assertEqual(track["artist"], "Synthetic Artist")
        self.assertEqual(track["album"], "Synthetic Album")
        self.assertEqual(track["duration_seconds"], 1)
        self.assertEqual(track["thumbnail_url"], f"/library/artwork/{track_id}")

        cover_hash = hashlib.sha256(cover).hexdigest()
        stored_cover = os.path.join(main.SONGS_DIR, ".artwork", f"{cover_hash}.png")
        self.assertTrue(os.path.isfile(stored_cover))
        with open(stored_cover, "rb") as stream:
            self.assertEqual(stream.read(), cover)

        artwork = self.client.get(track["thumbnail_url"])
        self.assertEqual(artwork.status_code, 200, artwork.text)
        self.assertEqual(artwork.headers["content-type"], "image/png")
        self.assertEqual(artwork.content, cover)

        unauthenticated = TestClient(main.app).get(track["thumbnail_url"])
        self.assertIn(unauthenticated.status_code, (401, 403))
        created = self.client.post(
            "/api/users",
            json={"username": "artwork-reader", "password": "reader-password-123", "role": "user"},
        )
        self.assertEqual(created.status_code, 201, created.text)
        reader = TestClient(main.app)
        login = reader.post("/auth/login", json={"username": "artwork-reader", "password": "reader-password-123"})
        self.assertEqual(login.status_code, 200, login.text)
        self.assertEqual(reader.get(track["thumbnail_url"]).status_code, 404)

    def test_artwork_extraction_ignores_unsupported_image_bytes(self):
        tags = ID3()
        tags.add(TIT2(encoding=3, text=["No valid cover"]))
        tags.add(APIC(encoding=3, mime="image/png", type=3, desc="invalid", data=b"not an image"))
        tag_bytes = io.BytesIO()
        tags.save(tag_bytes)
        path = os.path.join(self.temp.name, "invalid-cover.mp3")
        with open(path, "wb") as stream:
            frame_header = bytes.fromhex("fffb9064")
            stream.write(tag_bytes.getvalue())
            stream.write((frame_header + bytes(413)) * 60)

        self.assertIsNone(main._extract_embedded_artwork(path))

    def test_import_accepts_structurally_valid_wav_when_mutagen_has_no_parser(self):
        fixture = io.BytesIO()
        with wave.open(fixture, "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(b"\x12\x00" * 8000)

        response = self.client.post(
            "/api/library/import",
            files={"files": ("Browser Fixture 01.wav", fixture.getvalue(), "audio/wav")},
        )

        self.assertEqual(response.status_code, 200, response.text)
        imported = response.json()["imported"]
        self.assertEqual(len(imported), 1)
        track = self.client.get("/api/library").json()["songs"][imported[0]["track_id"]]
        self.assertEqual(track["title"], "Browser Fixture 01")
        self.assertEqual(track["duration_seconds"], 1)

    def test_import_reads_wav_info_tags_and_probes_duration_independently(self):
        response = self.client.post(
            "/api/library/import",
            files={"files": (
                "Filename Artist - Filename Title.wav",
                tagged_wav_fixture(title="Embedded WAV Title", artist="Embedded WAV Artist", album="Embedded WAV Album"),
                "audio/wav",
            )},
        )

        self.assertEqual(response.status_code, 200, response.text)
        track_id = response.json()["imported"][0]["track_id"]
        track = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(track["title"], "Embedded WAV Title")
        self.assertEqual(track["artist"], "Embedded WAV Artist")
        self.assertEqual(track["album"], "Embedded WAV Album")
        self.assertEqual(track["duration_seconds"], 2)

    def test_import_rejects_flac_metadata_without_any_audio_frame(self):
        response = self.client.post(
            "/api/library/import",
            files={"files": ("Metadata-only.flac", metadata_only_flac_fixture(), "audio/flac")},
        )

        self.assertEqual(response.status_code, 415, response.text)
        self.assertEqual(response.json()["detail"]["code"], "audio_unreadable")

    def test_import_uses_filename_fallback_for_missing_tags_and_preserves_later_title_separators(self):
        fixture = io.BytesIO()
        with wave.open(fixture, "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(b"\x12\x00" * 8000)

        response = self.client.post(
            "/api/library/import",
            files={"files": ("  Artist Name - Song - Extended Mix.wav", fixture.getvalue(), "audio/wav")},
        )

        self.assertEqual(response.status_code, 200, response.text)
        track_id = response.json()["imported"][0]["track_id"]
        track = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(track["artist"], "Artist Name")
        self.assertEqual(track["title"], "Song - Extended Mix")

    def test_valid_embedded_tags_take_precedence_over_filename_fallback(self):
        response = self.client.post(
            "/api/library/import",
            files={"files": ("Filename Artist - Filename Title.mp3", tagged_mp3_fixture(png_fixture()), "audio/mpeg")},
        )

        self.assertEqual(response.status_code, 200, response.text)
        track_id = response.json()["imported"][0]["track_id"]
        track = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(track["artist"], "Synthetic Artist")
        self.assertEqual(track["title"], "Synthetic Title")

    def test_artwork_extraction_recognizes_each_supported_image_signature(self):
        fixtures = (
            ("jpeg", b"\xff\xd8\xffsynthetic-jpeg", "image/jpeg"),
            ("png", png_fixture(), "image/png"),
            ("gif", b"GIF89a synthetic-gif", "image/gif"),
            ("webp", b"RIFF\x04\x00\x00\x00WEBPsynthetic", "image/webp"),
        )
        for name, cover, expected_mime in fixtures:
            with self.subTest(format=name):
                path = os.path.join(self.temp.name, f"{name}-cover.mp3")
                with open(path, "wb") as stream:
                    stream.write(tagged_mp3_fixture(cover))
                extracted = main._extract_embedded_artwork(path)
                self.assertIsNotNone(extracted)
                self.assertEqual(extracted, (cover, expected_mime))


if __name__ == "__main__":
    unittest.main()
