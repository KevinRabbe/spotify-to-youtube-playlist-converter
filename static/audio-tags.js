(function (root, factory) {
    const api = factory();
    if (typeof module === "object" && module.exports) module.exports = api;
    if (root) root.MusicAudioTags = api;
})(typeof globalThis === "undefined" ? this : globalThis, function () {
    "use strict";

    const MAX_PREVIEW_BYTES = 1024 * 1024;
    const FIELD_NAMES = Object.freeze({ TIT2: "title", TPE1: "artist", TALB: "album" });

    function clean(value) {
        return String(value || "").replace(/[\u0000-\u001f\u007f]+/g, " ").replace(/\s+/g, " ").trim().slice(0, 200);
    }
    function text(bytes, encoding = 3) {
        try {
            let input = bytes;
            let charset = "utf-8";
            if (encoding === 0) charset = "windows-1252";
            else if (encoding === 1) charset = "utf-16";
            else if (encoding === 2) {
                charset = "utf-16le";
                input = new Uint8Array(bytes.length + (bytes.length % 2));
                for (let i = 0; i + 1 < bytes.length; i += 2) { input[i] = bytes[i + 1]; input[i + 1] = bytes[i]; }
            }
            return clean(new TextDecoder(charset).decode(input));
        } catch (_) { return ""; }
    }
    function syncSafe(bytes, offset) {
        return ((bytes[offset] & 0x7f) << 21) | ((bytes[offset + 1] & 0x7f) << 14) | ((bytes[offset + 2] & 0x7f) << 7) | (bytes[offset + 3] & 0x7f);
    }
    function big32(bytes, offset) {
        return bytes[offset] * 0x1000000 + (bytes[offset + 1] << 16) + (bytes[offset + 2] << 8) + bytes[offset + 3];
    }
    function little32(bytes, offset) {
        return bytes[offset] + (bytes[offset + 1] << 8) + (bytes[offset + 2] << 16) + bytes[offset + 3] * 0x1000000;
    }
    function put(tags, name, value) { const result = clean(value); if (name && result && !tags[name]) tags[name] = result; }
    function parseId3(bytes, base = 0, limit = bytes.length) {
        const tags = {};
        if (base + 10 > limit || String.fromCharCode(...bytes.subarray(base, base + 3)) !== "ID3") return tags;
        const version = bytes[base + 3];
        if (version < 2 || version > 4) return tags;
        const flags = bytes[base + 5];
        let offset = base + 10;
        const declared = syncSafe(bytes, base + 6);
        const end = Math.min(limit, offset + declared);
        if ((flags & 0x40) && offset + 4 <= end) {
            const extension = version === 4 ? syncSafe(bytes, offset) : big32(bytes, offset);
            offset += Math.min(end - offset, extension + (version === 3 ? 4 : 0));
        }
        while (offset + 10 <= end) {
            const id = String.fromCharCode(...bytes.subarray(offset, offset + 4));
            if (!/^[A-Z0-9]{4}$/.test(id)) break;
            const size = version === 4 ? syncSafe(bytes, offset + 4) : big32(bytes, offset + 4);
            const frameStart = offset + 10;
            const frameEnd = frameStart + size;
            if (size < 1 || frameEnd > end) break;
            const tagName = FIELD_NAMES[id];
            const formatFlags = bytes[offset + 9];
            if (tagName && !(version === 3 ? (formatFlags & 0xc0) : (formatFlags & 0x0c))) {
                let payload = bytes.subarray(frameStart, frameEnd);
                if (flags & 0x80) {
                    const decoded = [];
                    for (let i = 0; i < payload.length; i++) { decoded.push(payload[i]); if (payload[i] === 0xff && payload[i + 1] === 0) i++; }
                    payload = Uint8Array.from(decoded);
                }
                const value = text(payload.subarray(1), payload[0]);
                put(tags, tagName, value.split("\u0000")[0]);
            }
            offset = frameEnd;
        }
        return tags;
    }
    function parseVorbisComment(bytes, start, end) {
        const tags = {};
        let offset = start;
        if (offset + 8 > end) return tags;
        const vendorLength = little32(bytes, offset); offset += 4 + vendorLength;
        if (offset + 4 > end) return tags;
        const count = Math.min(little32(bytes, offset), 10000); offset += 4;
        const names = { TITLE: "title", ARTIST: "artist", ALBUM: "album" };
        for (let i = 0; i < count && offset + 4 <= end; i++) {
            const length = little32(bytes, offset); offset += 4;
            if (length < 0 || offset + length > end) break;
            const entry = text(bytes.subarray(offset, offset + length), 3); offset += length;
            const equals = entry.indexOf("=");
            if (equals > 0) put(tags, names[entry.slice(0, equals).toUpperCase()], entry.slice(equals + 1));
        }
        return tags;
    }
    function parseFlac(bytes) {
        const tags = {};
        if (bytes.length < 8 || String.fromCharCode(...bytes.subarray(0, 4)) !== "fLaC") return tags;
        let offset = 4;
        for (let block = 0; block < 64 && offset + 4 <= bytes.length; block++) {
            const header = bytes[offset];
            const type = header & 0x7f;
            const length = (bytes[offset + 1] << 16) | (bytes[offset + 2] << 8) | bytes[offset + 3];
            const start = offset + 4, end = start + length;
            if (end > bytes.length) break;
            if (type === 4) Object.assign(tags, parseVorbisComment(bytes, start, end));
            offset = end;
            if (header & 0x80) break;
        }
        return tags;
    }
    function parseWave(bytes) {
        const tags = {};
        if (bytes.length < 12 || String.fromCharCode(...bytes.subarray(0, 4)) !== "RIFF" || String.fromCharCode(...bytes.subarray(8, 12)) !== "WAVE") return tags;
        const infoNames = { INAM: "title", TITL: "title", IART: "artist", IPRD: "album" };
        let offset = 12;
        for (let chunks = 0; chunks < 256 && offset + 8 <= bytes.length; chunks++) {
            const id = String.fromCharCode(...bytes.subarray(offset, offset + 4));
            const size = little32(bytes, offset + 4), start = offset + 8, end = start + size;
            if (end > bytes.length) break;
            if (id === "LIST" && size >= 4 && String.fromCharCode(...bytes.subarray(start, start + 4)) === "INFO") {
                let child = start + 4;
                while (child + 8 <= end) {
                    const childId = String.fromCharCode(...bytes.subarray(child, child + 4));
                    const childSize = little32(bytes, child + 4), valueStart = child + 8, valueEnd = valueStart + childSize;
                    if (valueEnd > end) break;
                    put(tags, infoNames[childId], text(bytes.subarray(valueStart, valueEnd), 0));
                    child = valueEnd + (childSize % 2);
                }
            } else if (id === "ID3 ") Object.assign(tags, parseId3(bytes, start, end));
            offset = end + (size % 2);
        }
        return tags;
    }
    function supportedName(name) { return /\.(?:mp3|wav|flac)$/i.test(String(name || "")); }
    async function read(file) {
        const supported = supportedName(file?.name);
        if (!supported || !file?.slice || !Number(file.size)) return { supported, tags: {} };
        const bytes = new Uint8Array(await file.slice(0, Math.min(Number(file.size), MAX_PREVIEW_BYTES)).arrayBuffer());
        const tags = parseId3(bytes);
        if (!Object.keys(tags).length) Object.assign(tags, parseFlac(bytes), parseWave(bytes));
        return { supported, tags };
    }
    return Object.freeze({ read, parseId3, parseFlac, parseWave, supportedName });
});
