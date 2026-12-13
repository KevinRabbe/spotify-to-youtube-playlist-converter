"use strict";

// Dependency-free rendered-browser smoke test. Requires the repository's Python
// venv and an installed Brave browser; uses a temporary app data root.
const assert = require("node:assert/strict");
const { spawn, spawnSync } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const net = require("node:net");

const root = path.resolve(__dirname, "..");
const python = process.env.PYTHON || path.join(root, ".venv", "Scripts", "python.exe");
const browserCandidates = [
    process.env.BRAVE_PATH,
    path.join(process.env.LOCALAPPDATA || "", "BraveSoftware", "Brave-Browser", "Application", "brave.exe"),
    "C:\\Program Files\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
    "C:\\Program Files (x86)\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
];
const browserExecutable = browserCandidates.find(candidate => candidate && fs.existsSync(candidate));
const fixtureCount = Math.max(12, Number.parseInt(process.env.UX_FIXTURE_COUNT || "12", 10) || 12);
const fixtureProfile = process.env.UX_FIXTURE_PROFILE || "populated";
const libraryStressCount = Math.max(0, Number.parseInt(process.env.UX_LIBRARY_STRESS_COUNT || "0", 10) || 0);
const screenshotDir = process.env.UX_SNAPSHOT_DIR ? path.resolve(process.env.UX_SNAPSHOT_DIR) : null;
const fixtureTitles = ["Afterglow", "Mile Marker", "Soft Focus", "Northbound", "Blue Hour", "Paper Satellites", "Halfway Home", "Quiet Weather", "Long Way Back", "Open Road", "Distant Lights", "Small Hours", "No Reply", "Wildflowers", "Static Lines", "Golden", "Last Train Home", "Slow Motion"];

function freePort() {
    return new Promise((resolve, reject) => {
        const server = net.createServer();
        server.once("error", reject);
        server.listen(0, "127.0.0.1", () => {
            const port = server.address().port;
            server.close(error => error ? reject(error) : resolve(port));
        });
    });
}

function sleep(ms) { return new Promise(resolve => setTimeout(resolve, ms)); }

async function waitFor(description, check, timeoutMs = 20000) {
    const deadline = Date.now() + timeoutMs;
    let lastError;
    while (Date.now() < deadline) {
        try {
            const result = await check();
            if (result) return result;
        } catch (error) { lastError = error; }
        await sleep(100);
    }
    throw new Error(`Timed out waiting for ${description}${lastError ? `: ${lastError.message}` : ""}`);
}

async function stopProcess(child) {
    if (!child || child.exitCode !== null) return;
    const exited = new Promise(resolve => child.once("exit", resolve));
    child.kill();
    await Promise.race([exited, sleep(3000)]);
}

async function requireStatus(response, expected, description) {
    if (response.status !== expected) throw new Error(`${description}: HTTP ${response.status}: ${await response.text()}`);
}

function wavFixture(seed) {
    const samples = 24000;
    const data = Buffer.alloc(samples * 2);
    for (let index = 0; index < samples; index++) data.writeInt16LE(((index * 37 + seed * 101) % 12000) - 6000, index * 2);
    const header = Buffer.alloc(44);
    header.write("RIFF", 0); header.writeUInt32LE(36 + data.length, 4); header.write("WAVE", 8);
    header.write("fmt ", 12); header.writeUInt32LE(16, 16); header.writeUInt16LE(1, 20);
    header.writeUInt16LE(1, 22); header.writeUInt32LE(8000, 24); header.writeUInt32LE(16000, 28);
    header.writeUInt16LE(2, 32); header.writeUInt16LE(16, 34); header.write("data", 36); header.writeUInt32LE(data.length, 40);
    return Buffer.concat([header, data]);
}

function id3PreviewFixture() {
    const frame=(id,value)=>{const data=Buffer.concat([Buffer.from([3]),Buffer.from(value,"utf8")]);const header=Buffer.alloc(10);header.write(id,0,"ascii");header.writeUInt32BE(data.length,4);return Buffer.concat([header,data]);};
    const body=Buffer.concat([frame("TIT2","Embedded preview title"),frame("TPE1","Embedded preview artist"),frame("TALB","Embedded preview album")]);
    const header=Buffer.from([0x49,0x44,0x33,3,0,0,(body.length>>21)&0x7f,(body.length>>14)&0x7f,(body.length>>7)&0x7f,body.length&0x7f]);
    return Buffer.concat([header,body]);
}

function fixtureFilename(index) {
    if (index < 2) return `Browser Fixture ${String(index + 1).padStart(2, "0")}.wav`;
    return `${fixtureTitles[(index - 2) % fixtureTitles.length]} ${String(index + 1).padStart(3, "0")}.wav`;
}

function seedSyntheticMetadata(databasePath, count, includeLegacyRepairCase = false) {
    const seedScript = [
        "import sqlite3, sys",
        "import json",
        "artists=['Northbound','Mira Sol','The Quiet Hours','Amber Coast','Lena Vale','Parallel Lines','June Static','Orion Park','Mellow Arcade']",
        "albums=['Blue Hour','Small Mercies','City Lights','Long Way Home','Soft Focus','Open Skies','Night Drive','Paper Satellites']",
        "connection=sqlite3.connect(sys.argv[1])",
        "legacy=connection.execute('SELECT state_json FROM legacy_state WHERE id=1').fetchone()",
        "state=json.loads(legacy[0])",
        "songs=state.setdefault('catalog',{}).setdefault('songs',{})",
        "rows=connection.execute(\"SELECT source_ids.source_id, tracks.id FROM tracks JOIN track_source_ids source_ids ON source_ids.track_id=tracks.id AND source_ids.source='legacy' ORDER BY tracks.rowid LIMIT ?\", (int(sys.argv[2]),)).fetchall()",
        "for index,(source_id,track_id) in enumerate(rows):",
        "    artist=artists[index%len(artists)]",
        "    if index==5: artist='Northbound'",
        "    album=albums[(index//5)%len(albums)]",
        "    duration=0 if index==0 else 142+(index*37)%201",
        "    song=songs.get(source_id)",
        "    if isinstance(song,dict): song.update({'artist':artist,'album':album,'duration_seconds':duration})",
        "    connection.execute('UPDATE tracks SET artist=?, album=?, duration_seconds=? WHERE id=?', (artist,album,duration,track_id))",
        "if sys.argv[3]=='1' and rows:",
        "    source_id,track_id=rows[min(20,len(rows)-1)]",
        "    legacy_name='Legacy Artist - Legacy Song - Extended Mix.wav'",
        "    song=songs.get(source_id)",
        "    if isinstance(song,dict): song.update({'title':'Legacy Artist - Legacy Song - Extended Mix','artist':''})",
        "    for track_states in state.get('user_track_states',{}).values():",
        "        if source_id in track_states: track_states[source_id]['original_filename']=legacy_name",
        "    connection.execute(\"UPDATE tracks SET title=?, artist=? WHERE id=?\", ('Legacy Artist - Legacy Song - Extended Mix','',track_id))",
        "connection.execute('UPDATE legacy_state SET state_json=? WHERE id=1', (json.dumps(state,ensure_ascii=False,separators=(',',':')),))",
        "connection.commit()",
        "connection.close()",
        "print(len(rows))",
    ].join("\n");
    const result = spawnSync(python, ["-c", seedScript, databasePath, String(count), includeLegacyRepairCase ? "1" : "0"], { cwd: root, encoding: "utf8", env: process.env });
    if (result.status !== 0) throw new Error(`Synthetic metadata seed failed: ${result.stderr || result.stdout}`);
    return Number(result.stdout.trim());
}

function seedSparseHomeMetadata(databasePath) {
    const seedScript = [
        "import sqlite3,sys,json",
        "connection=sqlite3.connect(sys.argv[1])",
        "legacy=connection.execute('SELECT state_json FROM legacy_state WHERE id=1').fetchone()",
        "state=json.loads(legacy[0])",
        "songs=state.setdefault('catalog',{}).setdefault('songs',{})",
        "rows=connection.execute(\"SELECT source_ids.source_id,tracks.id FROM tracks JOIN track_source_ids source_ids ON source_ids.track_id=tracks.id AND source_ids.source='legacy' ORDER BY tracks.rowid LIMIT 50\").fetchall()",
        "for index,(source_id,track_id) in enumerate(rows):",
        "    title=('Northbound - Voice Memo No. '+str(index+1)+' with Long Filename Style Descriptive Recording Name') if index in (1,8,15,22,29,36) else 'Sparse Recording '+str(index+1).zfill(2)",
        "    artist='Unknown Artist' if index in (1,8,15,22,29,36) else ['Mira Sol','Northbound','The Quiet Hours','Amber Coast'][index%4]",
        "    duration=211 if index==0 else 0",
        "    song=songs.get(source_id)",
        "    if isinstance(song,dict): song.update({'title':title,'artist':artist,'album':'Sparse Home Sessions','duration_seconds':duration})",
        "    for track_states in state.get('user_track_states',{}).values():",
        "        if source_id in track_states: track_states[source_id]['original_filename']=title+'.wav'",
        "    connection.execute('UPDATE tracks SET title=?,artist=?,album=?,duration_seconds=? WHERE id=?',(title,artist,'Sparse Home Sessions',duration,track_id))",
        "connection.execute('UPDATE legacy_state SET state_json=? WHERE id=1',(json.dumps(state,ensure_ascii=False,separators=(',',':')),))",
        "connection.commit()",
        "connection.close()",
        "print(len(rows))",
    ].join("\n");
    const result = spawnSync(python, ["-c", seedScript, databasePath], { cwd: root, encoding: "utf8", env: process.env });
    if (result.status !== 0) throw new Error(`Sparse Home metadata seed failed: ${result.stderr || result.stdout}`);
    return Number(result.stdout.trim());
}

class DevTools {
    constructor(url) {
        this.socket = new WebSocket(url);
        this.sequence = 0;
        this.pending = new Map();
        this.exceptions = [];
        this.loaded = [];
        this.ready = new Promise((resolve, reject) => {
            this.socket.addEventListener("open", resolve, { once: true });
            this.socket.addEventListener("error", reject, { once: true });
        });
        this.socket.addEventListener("message", event => {
            const message = JSON.parse(event.data);
            if (message.id) {
                const pending = this.pending.get(message.id);
                if (!pending) return;
                this.pending.delete(message.id);
                if (message.error) pending.reject(new Error(message.error.message));
                else pending.resolve(message.result || {});
            } else if (message.method === "Runtime.exceptionThrown") {
                const details = message.params.exceptionDetails;
                this.exceptions.push(details.exception?.description || details.text || "JavaScript exception");
            } else if (message.method === "Page.loadEventFired") this.loaded.push(Date.now());
        });
    }

    async send(method, params = {}) {
        await this.ready;
        const id = ++this.sequence;
        const response = new Promise((resolve, reject) => this.pending.set(id, { resolve, reject }));
        this.socket.send(JSON.stringify({ id, method, params }));
        return response;
    }

    async evaluate(expression) {
        const result = await this.send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true });
        if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
        return result.result?.value;
    }

    close() { try { this.socket.close(); } catch (_) {} }
}

async function captureScreenshot(cdp, name) {
    if (!screenshotDir) return;
    fs.mkdirSync(screenshotDir, { recursive: true });
    const toastWasHidden = await cdp.evaluate("document.querySelector('#toast')?.hidden ?? true");
    if (!toastWasHidden) await cdp.evaluate("document.querySelector('#toast').hidden=true");
    try {
        const result = await cdp.send("Page.captureScreenshot", { format: "png", captureBeyondViewport: false, fromSurface: true });
        fs.writeFileSync(path.join(screenshotDir, `${name}.png`), Buffer.from(result.data, "base64"));
    } finally {
        if (!toastWasHidden) await cdp.evaluate("document.querySelector('#toast').hidden=false");
    }
}

const visibleControlNameAudits=[];
async function auditVisibleControlNames(cdp, screen) {
    const audit=await cdp.evaluate(`(()=>{const root=document.querySelector(${JSON.stringify(screen)})||document;const controls=[...root.querySelectorAll('button,a[href],input:not([type=hidden]),select,textarea,summary,[role=button],[role=tab],[tabindex]')].filter(el=>{const rect=el.getBoundingClientRect(),style=getComputedStyle(el),closedDetails=el.closest('details:not([open])');return rect.width>0&&rect.height>0&&style.visibility!=='hidden'&&style.display!=='none'&&!el.closest('[hidden]')&&(!closedDetails||el.tagName==='SUMMARY')&&el.checkVisibility({checkVisibilityCSS:true})});const name=el=>{const labelledby=(el.getAttribute('aria-labelledby')||'').split(/\\s+/).filter(Boolean).map(id=>document.getElementById(id)?.textContent||'').join(' ').trim();return (el.getAttribute('aria-label')||labelledby||[...(el.labels||[])].map(label=>label.textContent).join(' ').trim()||el.title||el.getAttribute('placeholder')||el.innerText||el.value||'').trim()};return {screen:${JSON.stringify(screen)},count:controls.length,missing:controls.filter(el=>!name(el)).map(el=>({tag:el.tagName,type:el.type||'',id:el.id,role:el.getAttribute('role')}))}})()`);
    assert.equal(audit.missing.length,0,`${screen} visible controls should have accessible names: ${JSON.stringify(audit)}`);
    visibleControlNameAudits.push(audit);
    return audit;
}

const keyboardFocusAudits=[];
async function auditKeyboardFocus(cdp, screen, stops=16) {
    await cdp.evaluate("document.activeElement?.blur();document.body.focus()");
    const focused=[];
    for(let index=0;index<stops+4&&focused.filter(item=>item.tag!=="BODY").length<stops;index++){
        await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"Tab",code:"Tab",windowsVirtualKeyCode:9});
        await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"Tab",code:"Tab",windowsVirtualKeyCode:9});
        focused.push(await cdp.evaluate("(()=>{const el=document.activeElement,rect=el.getBoundingClientRect(),style=getComputedStyle(el);return {tag:el.tagName,id:el.id,role:el.getAttribute('role'),name:el.getAttribute('aria-label')||el.getAttribute('title')||el.innerText?.trim().slice(0,60)||el.value||'',focusVisible:el.matches(':focus-visible'),outlineStyle:style.outlineStyle,outlineWidth:style.outlineWidth,onscreen:rect.width>0&&rect.height>0&&rect.right>0&&rect.bottom>0&&rect.left<innerWidth&&rect.top<innerHeight}})()"));
    }
    assert.equal(focused.filter(item=>item.tag!=="BODY").length,stops,`${screen} should expose ${stops} reachable keyboard controls: ${JSON.stringify(focused)}`);
    assert.ok(focused.every(item=>item.tag==="BODY"||(item.focusVisible&&item.outlineStyle!=="none"&&parseFloat(item.outlineWidth)>=1&&item.onscreen)),`${screen} keyboard focus should remain visible on-screen: ${JSON.stringify(focused)}`);
    keyboardFocusAudits.push({
        screen,
        controls:stops,
        keyEvents:focused.length,
        focused:focused.filter(item=>item.tag!=="BODY").length,
        bodyStops:focused.map((item,index)=>item.tag==="BODY"?index+1:null).filter(Boolean),
    });
    return focused;
}

async function main() {
    if (!browserExecutable) throw new Error("Brave was not found. Set BRAVE_PATH to its executable.");
    if (fixtureProfile === "sparse-home" && fixtureCount !== 50) throw new Error("UX_FIXTURE_PROFILE=sparse-home requires UX_FIXTURE_COUNT=50.");
    if (!fs.existsSync(python)) throw new Error(`Python venv not found at ${python}. Set PYTHON to the project's Python executable.`);
    if (typeof WebSocket !== "function") throw new Error("Use Node.js 22 or newer for its built-in WebSocket client.");

    const temp = fs.mkdtempSync(path.join(os.tmpdir(), "personal-music-browser-"));
    const dataRoot = path.join(temp, "data");
    const configuredImportRoot=path.join(temp,"configured-import");
    const braveProfile = path.join(temp, "brave-profile");
    const port = await freePort();
    const base = `http://127.0.0.1:${port}`;
    let server;
    let browser;
    let cdp;
    try {
        fs.mkdirSync(dataRoot, { recursive: true });
        fs.mkdirSync(configuredImportRoot,{recursive:true});
        const configuredImportBytes=wavFixture(208);
        const configuredImportPath=path.join(configuredImportRoot,"Configured folder smoke.wav");
        fs.writeFileSync(configuredImportPath,configuredImportBytes);
        server = spawn(python, ["-m", "uvicorn", "main:app", "--host", "127.0.0.1", "--port", String(port)], {
            cwd: root,
            stdio: "ignore",
            env: { ...process.env, MODE: "local", APP_BIND_HOST: "127.0.0.1", DATA_ROOT: dataRoot,
                MEDIA_ROOT: path.join(dataRoot, "songs"), BACKUP_ROOT: path.join(dataRoot, "backups"), TEMP_ROOT: path.join(dataRoot, "tmp"),
                MUSIC_IMPORT_ROOTS: configuredImportRoot },
        });
        server.once("error", error => { throw error; });
        await waitFor("isolated FastAPI health", async () => (await fetch(`${base}/api/health`)).ok);

        const setup = await fetch(`${base}/auth/setup`, {
            method: "POST", headers: { "content-type": "application/json", accept: "application/json" },
            body: JSON.stringify({ username: "browser-test", password: "browser-test-password", confirm_password: "browser-test-password" }),
        });
        await requireStatus(setup, 200, "initial account setup");
        const cookie = (setup.headers.getSetCookie?.() || []).find(value => value.startsWith("session="))?.split(";", 1)[0];
        assert.ok(cookie, "setup should create an authenticated test session");

        const form = new FormData();
        for (let index = 0; index < fixtureCount; index++) {
            form.append("files", new Blob([wavFixture(index)], { type: "audio/wav" }), fixtureFilename(index));
        }
        const imported = await fetch(`${base}/api/library/import`, { method: "POST", headers: { cookie, accept: "application/json" }, body: form });
        await requireStatus(imported, 200, "synthetic audio import");
        const initialImport = JSON.parse(await imported.text());
        assert.equal(initialImport.imported_count, fixtureCount);
        const linkedTrackId = initialImport.imported[0].track_id;
        const seeded = seedSyntheticMetadata(path.join(dataRoot, "music.sqlite3"), fixtureCount);
        assert.equal(seeded, fixtureCount, "the realistic fixture should receive complete artist/album metadata");
        if (fixtureProfile === "sparse-home") assert.equal(seedSparseHomeMetadata(path.join(dataRoot, "music.sqlite3")), 50);
        let apiLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        assert.equal(Object.keys(apiLibrary.songs || {}).length, fixtureCount, `isolated server should expose all ${fixtureCount} imported tracks`);
        const fixtureTrackIds = Object.keys(apiLibrary.songs);
        if (fixtureCount >= 12) {
            const sparseHome = fixtureProfile === "sparse-home";
            if (!sparseHome) {
            const favoriteIds = fixtureTrackIds.filter((_, index) => index % 5 === 1);
            for (const trackId of favoriteIds) {
                const favorite = await fetch(`${base}/api/songs/${encodeURIComponent(trackId)}/favorite`, {
                    method: "PATCH", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ favorite: true }),
                });
                await requireStatus(favorite, 200, "synthetic favorite setup");
            }
            for (const [tag, stride, offset] of [["Road trip", 6, 0], ["Mellow", 7, 2], ["Late night", 9, 4], ["Acoustic", 11, 6]]) {
                const video_ids = fixtureTrackIds.filter((_, index) => index % stride === offset);
                const tagged = await fetch(`${base}/api/songs/tags/bulk`, {
                    method: "PUT", headers: { cookie, "content-type": "application/json" },
                    body: JSON.stringify({ video_ids, mode: "add", tags: [tag] }),
                });
                await requireStatus(tagged, 200, `synthetic ${tag} tags setup`);
            }
            }
            const historyEvents = [];
            const historyCount = sparseHome ? 14 : Math.min(48, fixtureTrackIds.length);
            for (let index = 0; index < historyCount; index++) {
                historyEvents.push({
                    id: require("node:crypto").randomUUID().replaceAll("-", ""),
                    track_id: fixtureTrackIds[sparseHome ? index : (index * 7) % fixtureTrackIds.length],
                    event_type: "played", listened_ms: 75000 + (index % 7) * 17000,
                    occurred_at: new Date(Date.now() - index * (sparseHome ? 3 : 7) * 86400000).toISOString(),
                });
                if (!sparseHome && index % 5 === 2) historyEvents.push({
                    id: require("node:crypto").randomUUID().replaceAll("-", ""),
                    track_id: fixtureTrackIds[(index * 7 + 3) % fixtureTrackIds.length],
                    event_type: "skipped", listened_ms: 4000 + (index % 3) * 1000,
                    occurred_at: new Date(Date.now() - index * 7 * 86400000 + 90000).toISOString(),
                });
            }
            const seededHistory = await fetch(`${base}/api/listening-events`, {
                method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ events: historyEvents }),
            });
            await requireStatus(seededHistory, 200, "synthetic listening history setup");
            assert.equal((await seededHistory.json()).accepted.length, historyEvents.length, "all synthetic listening events should persist");
        }
        if (fixtureProfile !== "sparse-home") {
            const statsEvent = { id: require("node:crypto").randomUUID().replaceAll("-", ""), track_id: Object.keys(apiLibrary.songs)[0], event_type: "played", listened_ms: 5000, occurred_at: new Date().toISOString() };
            const eventSync = await fetch(`${base}/api/listening-events`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ events: [statsEvent] }) });
            await requireStatus(eventSync, 200, "synthetic listening-event setup");
            assert.deepEqual((await eventSync.json()).accepted, [statsEvent.id]);
        }
        const apiStats = await (await fetch(`${base}/api/stats`, { headers: { cookie } })).json();
        let smartInfo = null;
        if (fixtureProfile !== "sparse-home") {
        const manual = await fetch(`${base}/api/local-playlists`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ name: "Smoke manual" }) });
        await requireStatus(manual, 200, "manual playlist setup");
        const smart = await fetch(`${base}/api/smart-playlists`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ name: "Smoke smart", rules: { logic: "and", rules: [], limit: 500 } }) });
        await requireStatus(smart, 201, "smart playlist setup");
        smartInfo = await smart.json();
        if (fixtureCount >= 12) {
            for (const [name, first, last] of [["Evening rotation", 0, 36], ["Long drives", 22, 72], ["Mellow favorites", 10, 64]]) {
                const created = await fetch(`${base}/api/local-playlists`, {
                    method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ name }),
                });
                await requireStatus(created, 200, `synthetic ${name} setup`);
                const playlist = await created.json();
                const members = fixtureTrackIds.slice(first, Math.min(last, fixtureTrackIds.length));
                const added = await fetch(`${base}/api/local-playlists/${encodeURIComponent(playlist.id)}/tracks`, {
                    method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ video_ids: members }),
                });
                await requireStatus(added, 200, `synthetic ${name} membership setup`);
            }
            const featuredSmart = await fetch(`${base}/api/smart-playlists`, {
                method: "POST", headers: { cookie, "content-type": "application/json" },
                body: JSON.stringify({ name: "Forgotten favorites", rules: { logic: "and", rules: [{ field: "favorite", operator: "eq", value: true }], limit: 50 } }),
            });
            await requireStatus(featuredSmart, 201, "synthetic smart playlist setup");
            apiLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        }
        }

        browser = spawn(browserExecutable, ["--headless=new", "--no-sandbox", "--disable-gpu", "--disable-extensions", "--autoplay-policy=no-user-gesture-required", "--no-first-run", "--no-default-browser-check",
            "--remote-allow-origins=*", "--remote-debugging-port=0", `--user-data-dir=${braveProfile}`, "about:blank"], { stdio: "ignore" });
        browser.once("error", error => { throw error; });
        const activeFile = path.join(braveProfile, "DevToolsActivePort");
        const activePort = await waitFor("headless Chrome DevTools", () => {
            if (browser.exitCode !== null) throw new Error(`Chrome exited with code ${browser.exitCode}`);
            if (!fs.existsSync(activeFile)) return false;
            return Number(fs.readFileSync(activeFile, "utf8").split(/\r?\n/)[0]) || false;
        });
        const newPage = await fetch(`http://127.0.0.1:${activePort}/json/new?about:blank`, { method: "PUT" });
        await requireStatus(newPage, 200, "Chrome DevTools page creation");
        const target = await newPage.json();
        cdp = new DevTools(target.webSocketDebuggerUrl);
        await cdp.ready;
        await cdp.send("Page.enable");
        await cdp.send("Runtime.enable");
        await cdp.send("Network.enable");
        const separator = cookie.indexOf("=");
        const name = cookie.slice(0, separator);
        const value = cookie.slice(separator + 1);
        const cookieSet = await cdp.send("Network.setCookie", { name, value, url: base, httpOnly: true, sameSite: "Lax" });
        assert.equal(cookieSet.success, true);
        if(libraryStressCount>0){
            await cdp.send("Page.addScriptToEvaluateOnNewDocument",{source:`(()=>{const realFetch=window.fetch.bind(window);let synthetic=null;window.fetch=async(input,init)=>{const response=await realFetch(input,init);const url=typeof input==='string'?input:input?.url||'';if(!new URL(url,location.href).pathname.endsWith('/api/library'))return response;if(!synthetic){const library=await response.clone().json(),songs=library.songs||{},seed=Object.values(songs)[0],remaining=Math.max(0,${libraryStressCount}-Object.keys(songs).length);if(!seed)throw Error('The performance fixture needs at least one base song');for(let index=0;index<remaining;index++){const id='library-stress-'+String(index).padStart(6,'0');songs[id]={...seed,title:'PerfTrack '+String(index).padStart(5,'0'),title_override:'',artist:'Synthetic Artist '+(index%40),artist_override:'',album:'Synthetic Album '+Math.floor(index/20),duration_seconds:120+(index%240),health_status:'ok',favorite:false,play_count:index%9,filename:'synthetic-'+index+'.wav',content_sha256:'a'.repeat(64),byte_size:48000,collection_ids:['synthetic:chrome-stress']};}library.songs=songs;window.__libraryStressTrackCount=Object.keys(songs).length;synthetic=library;}return new Response(JSON.stringify(synthetic),{status:response.status,headers:{'Content-Type':'application/json'}});};})()`});
        }
        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 1366, height: 768, deviceScaleFactor: 1, mobile: false });
        await cdp.send("Page.navigate", { url: base });
        await waitFor("authenticated Home render", async () => await cdp.evaluate("document.querySelector('#nav_home') && document.querySelector('#view_home') && !document.querySelector('#view_home').hidden"));
        await waitFor("catalog and Home data load", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelectorAll('#home_added .home-song-row').length>0"));

        if (fixtureProfile === "sparse-home") {
            const sparseTracks = Object.values(apiLibrary.songs || {});
            assert.equal(sparseTracks.length, 50, "sparse Home must contain exactly 50 isolated tracks");
            assert.equal(sparseTracks.filter(track => !(Number(track.duration_seconds) > 0)).length, 49, "sparse Home must contain 49 tracks with unknown duration");
            assert.equal(sparseTracks.filter(track => track.favorite).length, 0, "sparse Home must contain no favorites");
            assert.equal(apiStats.home_collection_counts?.recently_played, 14, "sparse Home must contain 14 recently played tracks");
            const assertRenderedHome = async (label) => {
                const metrics = await cdp.evaluate(`(() => {const quick=document.querySelector('#home_quick_access');return {width:document.documentElement.scrollWidth,viewport:innerWidth,quickWidth:quick.getBoundingClientRect().width,quickColumns:(getComputedStyle(quick).gridTemplateColumns.match(/[0-9.]+px/g)||[]).length,sections:[...document.querySelectorAll('#view_home .home-section')].filter(s=>!s.hidden).map(s=>{const list=s.querySelector('.home-track-list'),rows=[...s.querySelectorAll('.home-song-row')],listRect=list.getBoundingClientRect(),rects=rows.map(r=>r.getBoundingClientRect());return {id:s.dataset.homeSection,rows:rows.length,clientWidth:list.clientWidth,scrollWidth:list.scrollWidth,vertical:rects.every((r,i)=>i===0||r.top>=rects[i-1].bottom-1),within:rects.every(r=>r.left>=listRect.left-1&&r.right<=listRect.right+1),longTitles:rows.filter(r=>r.querySelector('.track-identity-title')?.scrollHeight>20).length}})}})()`);
                assert.ok(metrics.width <= metrics.viewport + 1, `${label} page should not overflow horizontally: ${JSON.stringify(metrics)}`);
                assert.ok(metrics.sections.every(section => section.rows > 0 && section.scrollWidth <= section.clientWidth + 1 && section.vertical && section.within), `${label} should render only non-empty vertical previews within section bounds: ${JSON.stringify(metrics)}`);
                assert.equal(metrics.quickColumns, metrics.quickWidth >= 1050 ? 4 : 2, `${label} quick-access columns should follow central workspace width: ${JSON.stringify(metrics)}`);
                return metrics;
            };
            const captureHomePosition = async (name, scrolled) => {
                await cdp.evaluate(`(()=>{const v=document.querySelector('#view_home');v.scrollTop=${scrolled ? "v.scrollHeight-v.clientHeight" : "0"}})()`);
                await sleep(120);
                const metrics = await assertRenderedHome(name);
                await captureScreenshot(cdp, name);
                return metrics;
            };
            const sparseCaptures = {};
            for (const [width, height] of [[1366,768],[1920,1080]]) {
                await cdp.send("Emulation.setDeviceMetricsOverride", { width, height, deviceScaleFactor: 1, mobile: false });
                await sleep(120);
                await cdp.evaluate("document.querySelector('#view_home').scrollTop=0");
                const panelOpen = await cdp.evaluate("document.querySelector('#inspector').getBoundingClientRect().width>0");
                assert.ok(panelOpen, `${width}x${height} should begin with the playback panel open`);
                const prefix = `desktop-home-sparse-${width}-panel-open`;
                sparseCaptures[`${width}_open_top`] = await captureHomePosition(`${prefix}-top`, false);
                sparseCaptures[`${width}_open_scrolled`] = await captureHomePosition(`${prefix}-scrolled`, true);
                await cdp.evaluate("document.querySelector('#btn_close_inspector').click()");
                await sleep(120);
                assert.equal(await cdp.evaluate("document.querySelector('#inspector').getBoundingClientRect().width"), 0, `${width}x${height} playback panel should close`);
                const closedPrefix = `desktop-home-sparse-${width}-panel-closed`;
                sparseCaptures[`${width}_closed_top`] = await captureHomePosition(`${closedPrefix}-top`, false);
                sparseCaptures[`${width}_closed_scrolled`] = await captureHomePosition(`${closedPrefix}-scrolled`, true);
                if (width === 1366) await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click()");
            }
            await cdp.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
            await sleep(120);
            const mobilePanelWidth = await cdp.evaluate("document.querySelector('#inspector').getBoundingClientRect().width");
            if (mobilePanelWidth > 0) await cdp.evaluate("document.querySelector('#btn_close_inspector').click()");
            sparseCaptures.mobile_top = await captureHomePosition("mobile-home-sparse-390-top", false);
            sparseCaptures.mobile_scrolled = await captureHomePosition("mobile-home-sparse-390-scrolled", true);
            const longTitleEvidence = await cdp.evaluate("({longRows:[...document.querySelectorAll('#view_home .home-song-row')].filter(row=>row.querySelector('.track-identity-title')?.textContent.length>50).length,zeroFavorites:document.querySelector('[data-home-section=favorites]').hidden,emptyPlaylistSection:document.querySelector('[data-home-section=manual_playlists]').hidden,rediscover:document.querySelector('#home_rediscover').dataset.collection,exceptions:window.__appErrors||[]})");
            assert.ok(longTitleEvidence.longRows>0, "the sparse fixture must expose long filename-style titles in Home previews");
            assert.ok(longTitleEvidence.zeroFavorites && longTitleEvidence.emptyPlaylistSection, "empty favorites and playlist sections must be absent");
            assert.ok(longTitleEvidence.rediscover, "sparse Home must retain a populated Rediscover feature");
            assert.equal(cdp.exceptions.length, 0, `sparse Home should not throw JavaScript exceptions: ${cdp.exceptions.join("; ")}`);
            console.log(JSON.stringify({profile:fixtureProfile,tracks:fixtureCount,recentlyPlayed:apiStats.home_collection_counts.recently_played,unknownDurations:49,favorites:0,playlists:0,captures:sparseCaptures,longTitleEvidence,screenshots:screenshotDir},null,2));
            return;
        }

        if(libraryStressCount>0){
            const initialStartedAt=Date.now();
            await cdp.evaluate("document.querySelector('#nav_library').click()");
            try{await waitFor("10k Brave Library initial page",async()=>await cdp.evaluate(`!document.querySelector('#view_library').hidden && document.querySelectorAll('#library_content tbody tr').length===200 && document.querySelector('#view_status').textContent.includes('${libraryStressCount} tracks')`));}
            catch(error){const debug=await cdp.evaluate("({title:document.querySelector('#view_title')?.textContent,status:document.querySelector('#view_status')?.textContent,rows:document.querySelectorAll('#library_content tbody tr').length,phase:document.querySelector('#connection_details')?.dataset.phase,exceptions:window.__libraryStressTrackCount||null})");throw new Error(`${error.message}; stress page state: ${JSON.stringify(debug)}; browser exceptions: ${cdp.exceptions.join('; ')}`)}
            const initialRenderMs=Date.now()-initialStartedAt;
            const firstPerfRows=await cdp.evaluate("[...document.querySelectorAll('#library_content tbody tr .t-title')].slice(0,4).map(row=>row.textContent)");
            const queryStartedAt=Date.now();
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='Browser Fixture 01';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            try{await waitFor("10k Brave local query",async()=>await cdp.evaluate(`document.querySelector('#view_status').textContent.includes('1 of ${libraryStressCount} tracks') && document.querySelectorAll('#library_content tbody tr').length===1`));}
            catch(error){const debug=await cdp.evaluate("({search:document.querySelector('#search').value,status:document.querySelector('#view_status').textContent,rows:[...document.querySelectorAll('#library_content tbody tr .t-title')].map(row=>row.textContent),count:window.__libraryStressTrackCount})");throw new Error(`${error.message}; query page state: ${JSON.stringify(debug)}; initial titles: ${JSON.stringify(firstPerfRows)}`)}
            const queryMs=Date.now()-queryStartedAt;
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            await waitFor("10k Brave full-library result restore",async()=>await cdp.evaluate(`document.querySelectorAll('#library_content tbody tr').length===200 && document.querySelector('#view_status').textContent.includes('${libraryStressCount} tracks')`));
            const scrollMs=await cdp.evaluate("new Promise(resolve=>{const rows=document.querySelectorAll('#library_content tbody tr'),start=performance.now();rows[rows.length-1]?.scrollIntoView({block:'end'});requestAnimationFrame(()=>resolve(performance.now()-start))})");
            const selectStartedAt=Date.now();
            await cdp.evaluate("document.querySelector('#library_select_all').click()");
            await waitFor("10k Brave Select all matching",async()=>await cdp.evaluate(`document.querySelector('#sel_count').textContent.trim()==='${libraryStressCount}'`));
            const selectAllMs=Date.now()-selectStartedAt;
            const overflow=await cdp.evaluate("document.documentElement.scrollWidth-innerWidth");
            assert.ok(overflow<=1,`10k Brave Library overflows horizontally by ${overflow}px`);
            assert.equal(await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length"),200,"the 10k Library must keep rendering bounded after Select all");
            await captureScreenshot(cdp,"brave-library-10k");
            console.log(JSON.stringify({browser:path.basename(browserExecutable),environment:{platform:process.platform,node:process.version,viewport:"1366x768",mode:"headless browser with real FastAPI page and client-injected logical-track fixture"},tracks:libraryStressCount,initialRows:200,initialRenderMs,queryMs,scrollMs,selectAllMs,selected:libraryStressCount,overflow}));
            return;
        }

        const home = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(), addedTracks:document.querySelectorAll('#home_added .home-song-row').length, width:document.body.scrollWidth, viewport:innerWidth}))()`);
        assert.equal(home.title, "Home");
        assert.ok(home.addedTracks > 0, "Home should render imported synthetic tracks");
        assert.ok(home.width <= home.viewport + 1, `desktop page overflows horizontally: ${JSON.stringify(home)}`);
        const homeFeatures=await cdp.evaluate("(()=>{const title=document.querySelector('#view_title').getBoundingClientRect(),subtitle=document.querySelector('#view_status').getBoundingClientRect(),quick=document.querySelector('#home_quick_access');return {subtitleText:document.querySelector('#view_status').textContent.trim(),subtitleBelowTitle:subtitle.top>=title.bottom,welcome:!!document.querySelector('.home-welcome'),shortcuts:document.querySelectorAll('#home_quick_access .home-quick-card').length,quickWidth:quick.getBoundingClientRect().width,quickColumns:getComputedStyle(quick).gridTemplateColumns.split(' ').length,rediscover:document.querySelector('#home_rediscover').dataset.collection,rediscoverEyebrow:document.querySelector('#home_rediscover .home-eyebrow').textContent.trim(),rediscoverHeight:document.querySelector('#home_rediscover').getBoundingClientRect().height,featuredHidden:document.querySelector('#home_rediscover').hidden,homeColumns:getComputedStyle(document.querySelector('.home-columns')).gridTemplateColumns.split(' ').length,visibleSections:[...document.querySelectorAll('[data-home-section]')].filter(section=>!section.hidden).map(section=>section.dataset.homeSection),playlistTiles:document.querySelectorAll('#home_playlists .collection-tile').length}})()");
        assert.equal(homeFeatures.subtitleBelowTitle,true,"the shared PageHeader should stack title and subtitle vertically");
        assert.equal(homeFeatures.subtitleText,"Your personal music collection","Home should use the approved shared PageHeader subtitle");
        assert.equal(homeFeatures.subtitleText,"Your personal music collection","Home should use the approved shared PageHeader subtitle");
        assert.equal(homeFeatures.welcome,false,"Home should not repeat its page header in a second welcome card");
        assert.equal(homeFeatures.shortcuts,4,"the approved Home default should show a two-by-two quick-access grid");
        assert.equal(homeFeatures.quickColumns,homeFeatures.quickWidth>=1050?4:2,"desktop quick access should follow the central workspace width");
        assert.ok(homeFeatures.rediscover&&!homeFeatures.featuredHidden,"Home should feature a non-empty Rediscover collection");
        assert.equal(homeFeatures.rediscoverEyebrow,"Rediscover your music","rediscovery should use the approved feature label");
        assert.ok(homeFeatures.rediscoverHeight<=110,`Home rediscovery should use the compact shared feature band: ${JSON.stringify(homeFeatures)}`);
        assert.equal(homeFeatures.homeColumns,2,"Home previews should retain the approved two-column desktop composition");
        assert.deepEqual(homeFeatures.visibleSections,["recently_played","recently_added","manual_playlists"],"new accounts should start with the reference Home preview and playlist sections while retaining optional sections for customization");
        assert.ok(homeFeatures.playlistTiles>0,"Home playlists should reuse the shared collection tile component");
        await captureScreenshot(cdp, "desktop-home");
        await auditVisibleControlNames(cdp,"#shell");
        await cdp.evaluate("document.activeElement?.blur();document.body.focus()");
        const tabFocusSweep=[];
        for(let index=0;index<24;index++){
            await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"Tab",code:"Tab",windowsVirtualKeyCode:9});
            await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"Tab",code:"Tab",windowsVirtualKeyCode:9});
            const focus=await cdp.evaluate("(()=>{const el=document.activeElement,rect=el.getBoundingClientRect(),style=getComputedStyle(el);return {tag:el.tagName,id:el.id,role:el.getAttribute('role'),name:el.getAttribute('aria-label')||el.getAttribute('title')||el.innerText?.trim().slice(0,60)||el.value||'',focusVisible:el.matches(':focus-visible'),outlineStyle:style.outlineStyle,outlineWidth:style.outlineWidth,onscreen:rect.width>0&&rect.height>0&&rect.right>0&&rect.bottom>0&&rect.left<innerWidth&&rect.top<innerHeight}})()");
            tabFocusSweep.push(focus);
            if(focus.id==="btn_global_search") await captureScreenshot(cdp,"desktop-keyboard-focus-search");
        }
        assert.ok(tabFocusSweep.filter(item=>item.tag!=="BODY").length>=20,"the desktop shell should expose a usable keyboard tab order");
        assert.ok(tabFocusSweep.every(item=>item.tag==="BODY"||(item.focusVisible&&item.outlineStyle!=="none"&&parseFloat(item.outlineWidth)>=1&&item.onscreen)),`keyboard focus should be visibly indicated on reachable shell controls: ${JSON.stringify(tabFocusSweep)}`);
        assert.ok(tabFocusSweep.some(item=>item.id==="btn_global_search")&&tabFocusSweep.some(item=>item.id==="profile_menu_button"),`keyboard tab order should reach global Search and Account controls: ${JSON.stringify(tabFocusSweep)}`);
        const shellDefaults=await cdp.evaluate("(()=>({rail:document.querySelector('#rail_resize').getAttribute('aria-valuenow'),queue:document.querySelector('#queue_resize').getAttribute('aria-valuenow')}))()");
        assert.deepEqual(shellDefaults,{rail:"212",queue:"276"},"new desktop sessions should use the approved shell panel dimensions");
        const shellResizeAccessibility=await cdp.evaluate("(()=>Object.fromEntries(['rail_resize','queue_resize'].map(id=>{const el=document.querySelector('#'+id);return [id,{role:el.getAttribute('role'),label:el.getAttribute('aria-label'),orientation:el.getAttribute('aria-orientation'),min:el.getAttribute('aria-valuemin'),max:el.getAttribute('aria-valuemax'),tabIndex:el.tabIndex}]})))()");
        assert.deepEqual(shellResizeAccessibility,{rail_resize:{role:"separator",label:"Resize navigation",orientation:"vertical",min:"184",max:"340",tabIndex:0},queue_resize:{role:"separator",label:"Resize playback panel",orientation:"vertical",min:"260",max:"440",tabIndex:0}},"panel resize controls should expose accessible separator roles, names, orientation, bounds and keyboard focus");
        await cdp.evaluate("document.querySelector('#rail_resize').focus()");
        await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"ArrowRight",code:"ArrowRight",windowsVirtualKeyCode:39});
        await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"ArrowRight",code:"ArrowRight",windowsVirtualKeyCode:39});
        await cdp.evaluate("document.querySelector('#queue_resize').focus()");
        await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"ArrowLeft",code:"ArrowLeft",windowsVirtualKeyCode:37});
        await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"ArrowLeft",code:"ArrowLeft",windowsVirtualKeyCode:37});
        const resizedShell=await cdp.evaluate("(()=>({rail:document.querySelector('#rail_resize').getAttribute('aria-valuenow'),queue:document.querySelector('#queue_resize').getAttribute('aria-valuenow'),saved:JSON.parse(localStorage.getItem('personal_music_shell_v1')||'{}')}))()");
        assert.deepEqual([resizedShell.rail,resizedShell.queue], ["228","292"], "keyboard panel resize should adjust the rail and inspector in 16px steps");
        assert.deepEqual([resizedShell.saved.railWidth,resizedShell.saved.queueWidth],[228,292],"resized shell dimensions should persist to the account's browser preferences");
        await captureScreenshot(cdp,"desktop-shell-panels-resized");
        await cdp.evaluate("document.querySelector('#btn_close_inspector').click()");
        await waitFor("closed playback inspector",async()=>await cdp.evaluate("document.querySelector('#inspector').hidden&&document.querySelector('#shell').style.getPropertyValue('--queue-track')==='0px'"));
        await captureScreenshot(cdp,"desktop-shell-inspector-closed");
        await cdp.send("Page.reload",{ignoreCache:true});
        await waitFor("restored shell preferences",async()=>await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready'&&document.querySelector('#inspector').hidden&&document.querySelector('#rail_resize').getAttribute('aria-valuenow')==='228'&&document.querySelector('#queue_resize').getAttribute('aria-valuenow')==='292'"));
        await auditVisibleControlNames(cdp,"#shell");
        await captureScreenshot(cdp,"desktop-shell-inspector-persisted-closed");
        await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click();document.querySelector('#rail_resize').focus()");
        await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"ArrowLeft",code:"ArrowLeft",windowsVirtualKeyCode:37});
        await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"ArrowLeft",code:"ArrowLeft",windowsVirtualKeyCode:37});
        await cdp.evaluate("document.querySelector('#queue_resize').focus()");
        await cdp.send("Input.dispatchKeyEvent",{type:"rawKeyDown",key:"ArrowRight",code:"ArrowRight",windowsVirtualKeyCode:39});
        await cdp.send("Input.dispatchKeyEvent",{type:"keyUp",key:"ArrowRight",code:"ArrowRight",windowsVirtualKeyCode:39});
        await waitFor("restored default shell widths",async()=>await cdp.evaluate("!document.querySelector('#inspector').hidden&&document.querySelector('#rail_resize').getAttribute('aria-valuenow')==='212'&&document.querySelector('#queue_resize').getAttribute('aria-valuenow')==='276'"));
        await cdp.evaluate("document.querySelector('#btn_global_search').click()");
        await waitFor("dedicated Global Search screen",async()=>await cdp.evaluate("!document.querySelector('#view_search').hidden&&document.querySelector('#global_search_input')"));
        const searchHeader=await cdp.evaluate("(()=>{const back=document.querySelector('#global_search_back'),title=document.querySelector('#view_title').getBoundingClientRect(),query=document.querySelector('.global-search-box').getBoundingClientRect(),view=document.querySelector('#view_search'),viewLeft=view.getBoundingClientRect().left+parseFloat(getComputedStyle(view).paddingLeft);return {backVisible:!back.hidden,backInSharedHeader:back.closest('.cmd-heading-actions')!==null,duplicatePanelHeading:!!view.querySelector('.panel-header'),title:document.querySelector('#view_title').textContent.trim(),titleLeft:title.left,queryLeft:query.left,viewLeft,overflow:document.documentElement.scrollWidth-innerWidth}})()")
        assert.equal(searchHeader.backVisible,true,"Global Search Back should occupy the shared PageHeader action slot");
        assert.equal(searchHeader.backInSharedHeader,true,"Global Search should use the shared PageHeader actions");
        assert.equal(searchHeader.duplicatePanelHeading,false,"Global Search should have one page title without a repeated panel heading");
        assert.ok(Math.abs(searchHeader.queryLeft-searchHeader.viewLeft)<=1,`Global Search query should align to the shared page content origin: ${JSON.stringify(searchHeader)}`);
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Northbound';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("Northbound track search result",async()=>await cdp.evaluate("[...document.querySelectorAll('.global-search-track-main strong')].some(item=>item.textContent.startsWith('Northbound'))"));
        const searchedArtist=await cdp.evaluate("document.querySelector('.global-search-track-main .track-identity-artist')?.textContent.trim()");
        assert.ok(searchedArtist, "the synthetic Northbound track should expose its seeded artist");
        await cdp.evaluate(`(()=>{const input=document.querySelector('#global_search_input');input.value=${JSON.stringify(searchedArtist)};input.dispatchEvent(new Event('input',{bubbles:true}))})()`);
        try{await waitFor("categorized artist search results",async()=>await cdp.evaluate(`document.querySelector('#global_search_input').value===${JSON.stringify(searchedArtist)}&&[...document.querySelectorAll('.global-search-section-title strong')].some(item=>item.textContent==='Artists')&&[...document.querySelectorAll('.global-search-group-identity strong')].some(item=>item.textContent===${JSON.stringify(searchedArtist)})`));}
        catch(error){const diagnostic=await cdp.evaluate("({query:document.querySelector('#global_search_input')?.value,sections:[...document.querySelectorAll('.global-search-section-title')].map(item=>item.textContent),groups:[...document.querySelectorAll('.global-search-group-identity strong')].map(item=>item.textContent),tracks:[...document.querySelectorAll('.global-search-track-main strong')].map(item=>item.textContent),exceptions:window.__appErrors||[]})");throw new Error(`${error.message}; artist search state: ${JSON.stringify(diagnostic)}; browser exceptions: ${cdp.exceptions.join('; ')}`)}
        const globalSearchArtist=await cdp.evaluate(`({sections:[...document.querySelectorAll('.global-search-section-title strong')].map(item=>item.textContent),tracks:document.querySelectorAll('.global-search-track').length,artist:[...document.querySelectorAll('.global-search-group-identity strong')].some(item=>item.textContent===${JSON.stringify(searchedArtist)}),overflow:document.documentElement.scrollWidth-innerWidth})`);
        assert.ok(globalSearchArtist.sections.includes("Tracks")&&globalSearchArtist.sections.includes("Artists"),`global search should categorize track and artist results: ${JSON.stringify(globalSearchArtist)}`);
        assert.ok(globalSearchArtist.tracks>0&&globalSearchArtist.artist,"global search should find the synthetic track and its artist");
        assert.ok(globalSearchArtist.overflow<=1,`Global Search overflows horizontally: ${JSON.stringify(globalSearchArtist)}`);
        await captureScreenshot(cdp,"desktop-global-search-results");
        await auditVisibleControlNames(cdp,"#shell");
        await auditKeyboardFocus(cdp,"Search");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(120);
        const mobileGlobalSearch=await cdp.evaluate("(()=>({width:document.documentElement.scrollWidth,viewport:innerWidth,query:document.querySelector('#global_search_input')?.value,sections:[...document.querySelectorAll('.global-search-section-title strong')].map(item=>item.textContent),trackActionsVisible:[...document.querySelectorAll('.global-search-track-actions')].some(item=>item.getBoundingClientRect().width>0),bodyHeight:document.documentElement.scrollHeight}))()");
        assert.ok(mobileGlobalSearch.width<=mobileGlobalSearch.viewport+1,`390px Global Search overflows horizontally: ${JSON.stringify(mobileGlobalSearch)}`);
        assert.ok(mobileGlobalSearch.sections.includes("Tracks")&&mobileGlobalSearch.trackActionsVisible,`mobile Search should retain categorized results and track actions: ${JSON.stringify(mobileGlobalSearch)}`);
        await captureScreenshot(cdp,"mobile-global-search-results");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1920,height:1080,deviceScaleFactor:1,mobile:false});await sleep(120);
        await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click()");
        await waitFor("wide Global Search",async()=>await cdp.evaluate("document.querySelector('#shell').dataset.layout==='wide' && document.querySelector('#inspector').hidden"));
        const searchGrid=await cdp.evaluate("(()=>{const view=document.querySelector('#view_search').getBoundingClientRect(),contentX=view.left+parseFloat(getComputedStyle(document.querySelector('#view_search')).paddingLeft),title=document.querySelector('#view_title').getBoundingClientRect();return {contentX,titleX:title.left,overflow:document.documentElement.scrollWidth-innerWidth}})()");
        assert.ok(Math.abs(searchGrid.contentX-searchGrid.titleX)<=1,`wide Search content should share the page header origin: ${JSON.stringify(searchGrid)}`);
        assert.ok(searchGrid.overflow<=1,`wide Search should not overflow: ${JSON.stringify(searchGrid)}`);
        await captureScreenshot(cdp,"desktop-global-search-wide-1920");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(120);
        await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click()");
        await waitFor("Global Search panel restored",async()=>await cdp.evaluate("!document.querySelector('#inspector').hidden"));
        await cdp.evaluate("document.querySelector('.global-search-group-actions button').click()");
        await waitFor("global-search collection Browse detail",async()=>await cdp.evaluate("!!document.querySelector('.global-search-back-results')&&document.querySelectorAll('#global_search_results .global-search-track').length>0"));
        await cdp.evaluate("document.querySelector('.global-search-back-results').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#global_search_input').value"),searchedArtist,"returning from a search collection should restore its query");
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Road trip';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        try{await waitFor("personal-tag search results",async()=>await cdp.evaluate("[...document.querySelectorAll('.global-search-section-title strong')].some(item=>item.textContent==='Personal tags')&&[...document.querySelectorAll('#global_search_results strong')].some(item=>item.textContent==='Road trip')"));}
        catch(error){const diagnostic=await cdp.evaluate("({query:document.querySelector('#global_search_input')?.value,sections:[...document.querySelectorAll('.global-search-section-title')].map(item=>item.textContent),tags:[...document.querySelector('#song_filter').options].map(option=>option.textContent).filter(value=>value.startsWith('Tag:')),rows:[...document.querySelectorAll('#global_search_results strong')].map(item=>item.textContent).slice(-12)})");throw new Error(`${error.message}; tag search state: ${JSON.stringify(diagnostic)}`)}
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Smoke manual';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        try{await waitFor("manual playlist search result",async()=>await cdp.evaluate("[...document.querySelectorAll('#global_search_results strong')].some(item=>item.textContent==='Smoke manual')"));}
        catch(error){const diagnostic=await cdp.evaluate("({query:document.querySelector('#global_search_input')?.value,sections:[...document.querySelectorAll('.global-search-section-title')].map(item=>item.textContent),rows:[...document.querySelectorAll('#global_search_results strong')].map(item=>item.textContent).slice(-12),playlistRows:[...document.querySelectorAll('#playlist_list .li-title')].map(item=>item.textContent)})");throw new Error(`${error.message}; playlist search state: ${JSON.stringify(diagnostic)}`)}
        await cdp.evaluate("(()=>{const row=[...document.querySelectorAll('#global_search_results .global-search-group')].find(item=>item.querySelector('.global-search-group-identity strong')?.textContent==='Smoke manual');row?.querySelector('button')?.click()})()");
        await waitFor("open a playlist from Global Search",async()=>await cdp.evaluate("!document.querySelector('#view_playlists').hidden&&document.querySelector('#playlist_title')?.textContent.trim()==='Smoke manual'&&document.querySelector('#playlists_back_global_search').hidden===false"));
        await cdp.evaluate("document.querySelector('#playlists_back_global_search').click()");
        await waitFor("return from playlist detail to Global Search",async()=>await cdp.evaluate("!document.querySelector('#view_search').hidden&&document.querySelector('#global_search_input').value==='Smoke manual'"));
        const actualRecentKey=`sp_global_searches:${base}:${apiLibrary.context.user_id}`;
        await cdp.evaluate(`localStorage.removeItem(${JSON.stringify(actualRecentKey)})`);
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Browser Fixture 01';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("first recent query persisted",async()=>await cdp.evaluate(`JSON.parse(localStorage.getItem(${JSON.stringify(actualRecentKey)})||'[]').includes('Browser Fixture 01')`));
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Northbound';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("second recent query persisted",async()=>await cdp.evaluate(`JSON.parse(localStorage.getItem(${JSON.stringify(actualRecentKey)})||'[]').includes('Northbound')`));
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("recent search controls",async()=>await cdp.evaluate("document.querySelector('#global_search_results .global-search-recent-heading')"));
        await cdp.evaluate("document.querySelector('.global-search-recent-query').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#global_search_input').value"),"Northbound","tapping a recent query should restore it");
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await cdp.evaluate("document.querySelector('[aria-label^=\"Remove recent search Browser Fixture 01\"]').click()");
        assert.equal(await cdp.evaluate(`JSON.parse(localStorage.getItem(${JSON.stringify(actualRecentKey)})||'[]').join('|')`),"Northbound","clearing one recent search should retain the others");
        await cdp.evaluate("document.querySelector('#global_search_results .global-search-recent-heading button').click()");
        assert.deepEqual(await cdp.evaluate(`JSON.parse(localStorage.getItem(${JSON.stringify(actualRecentKey)})||'[]')`),[],"Clear all should remove this account's recent queries");
        await cdp.evaluate("document.querySelector('#global_search_back').click()");
        await waitFor("Global Search returns to Home",async()=>await cdp.evaluate("!document.querySelector('#view_home').hidden"));
        const rediscoverCount=Number(apiStats.home_collection_counts[homeFeatures.rediscover]||0);
        const rediscoverTitle=await cdp.evaluate("document.querySelector('#home_rediscover_title').textContent.trim()");
        await cdp.evaluate("document.querySelector('#home_rediscover_play').click()");
        await waitFor("full Rediscover collection queue",async()=>await cdp.evaluate(`document.querySelectorAll('#queue_list .queue-item').length===${rediscoverCount}`));
        const rediscoverQueue=await cdp.evaluate("document.querySelectorAll('#queue_list .queue-item').length");
        assert.equal(rediscoverQueue,rediscoverCount,"Rediscover Play should queue the full matching collection");
        await cdp.evaluate("document.querySelector('#home_rediscover_browse').click()");
        try{await waitFor("Rediscover browse opens the matching Library collection",async()=>await cdp.evaluate(`!document.querySelector('#view_library').hidden && document.querySelector('#view_title').textContent.trim()===${JSON.stringify(rediscoverTitle)}`));}
        catch(error){const diagnostic=await cdp.evaluate("({view:document.querySelector('#view_title')?.textContent.trim(),hidden:document.querySelector('#view_library')?.hidden,rediscover:document.querySelector('#home_rediscover')?.dataset.collection,title:document.querySelector('#home_rediscover_title')?.textContent,request:window.__appErrors||[],toast:document.querySelector('#toast')?.textContent})");throw new Error(`${error.message}; Rediscover browse state: ${JSON.stringify(diagnostic)}`)}
        await cdp.evaluate("document.querySelector('#nav_home').click()");
        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
        await sleep(250);
        const wideHome = await cdp.evaluate("(()=>{const sections=[...document.querySelectorAll('[data-home-section]')].map(section=>({id:section.dataset.homeSection,hidden:section.hidden,rows:section.querySelectorAll('.home-song-row,.home-collection-row').length,height:section.getBoundingClientRect().height}));const columns=document.querySelector('.home-columns'),playlistSection=document.querySelector('[data-home-section=manual_playlists]'),playlistGrid=document.querySelector('#home_playlists'),playlistRect=playlistSection?.getBoundingClientRect(),columnRect=columns?.getBoundingClientRect(),gridStyle=playlistGrid?getComputedStyle(playlistGrid):null;return {width:document.body.scrollWidth,viewport:innerWidth,height:innerHeight,sections,emptySections:sections.filter(section=>!section.hidden&&section.rows===0),playlistLayout:{sectionWidth:playlistRect?.width,columnsWidth:columnRect?.width,tileColumns:gridStyle?.gridTemplateColumns.split(' ').length,tileRows:Math.ceil((playlistSection?.querySelectorAll('.home-collection-row').length||0)/(gridStyle?.gridTemplateColumns.split(' ').length||1))}}})()");
        assert.ok(wideHome.width<=wideHome.viewport+1,`1920px Home layout overflows: ${JSON.stringify(wideHome)}`);
        await captureScreenshot(cdp,"desktop-home-1920x1080");
        assert.ok(wideHome.emptySections.every(section=>section.height<180),`an empty Home collection should not stretch into a large blank card: ${JSON.stringify(wideHome)}`);
        assert.ok(Math.abs(wideHome.playlistLayout.sectionWidth-wideHome.playlistLayout.columnsWidth)<=2&&wideHome.playlistLayout.tileColumns>=3,`Home playlists should use a full-width wrapping collection grid below the recent sections: ${JSON.stringify(wideHome.playlistLayout)}`);
        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 1366, height: 768, deviceScaleFactor: 1, mobile: false });
        await sleep(250);

        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("reference-aligned Settings overview",async()=>await cdp.evaluate("!document.querySelector('#settings_overview').hidden&&document.querySelector('#settings_detail').hidden"));
        const settingsOverview=await cdp.evaluate("({preferences:[...document.querySelectorAll('#settings_preference_categories .settings-category')].map(button=>button.querySelector('strong').textContent),account:[...document.querySelectorAll('#settings_account_categories .settings-category:not([hidden])')].map(button=>button.querySelector('strong').textContent),width:document.querySelector('#settings_overview').getBoundingClientRect().width,overflow:document.documentElement.scrollWidth-innerWidth})");
        assert.deepEqual(settingsOverview.preferences,["Playback","Appearance","Home","Library","Connection"]);
        assert.deepEqual(settingsOverview.account,["Your account","Devices","Server administration"]);
        assert.ok(settingsOverview.width<=860&&settingsOverview.overflow<=1,`Settings overview should use the readable shared form width without overflow: ${JSON.stringify(settingsOverview)}`);
        await captureScreenshot(cdp,"desktop-settings-overview");
        await auditVisibleControlNames(cdp,"#shell");
        await auditKeyboardFocus(cdp,"Settings");
        await cdp.evaluate("document.querySelector('#settings_category_appearance').click();document.querySelector('#settings_back').click()");
        await waitFor("return to Settings category overview",async()=>await cdp.evaluate("!document.querySelector('#settings_overview').hidden&&document.querySelector('#settings_detail').hidden"));
        await cdp.evaluate("document.querySelector('#settings_category_home').click();document.querySelector('#home_configure').click()");
        await waitFor("Home customization dialog", async () => await cdp.evaluate("!document.querySelector('#home_preferences_modal').hidden && document.querySelectorAll('#home_section_options [data-home-enabled]').length===9"));
        await cdp.evaluate("(()=>{for(let index=0;index<3;index++)document.querySelector('#home_section_options [data-home-move=favorites]')?.click();const favorite=document.querySelector('#home_section_options [data-home-enabled=favorites]');favorite.checked=true;favorite.dispatchEvent(new Event('change',{bubbles:true}));const section=document.querySelector('#home_section_options [data-home-enabled=recently_added]');section.checked=false;section.dispatchEvent(new Event('change',{bubbles:true}));const shortcut=document.querySelector('#home_shortcut_options [data-home-shortcut-option=\\\"section:recently_played\\\"]');shortcut.checked=true;shortcut.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#home_preferences_save').click()})()");
        const homeSaveState=await waitFor("saved Home layout or actionable save error", async () => await cdp.evaluate("document.querySelector('#home_preferences_modal').hidden ? 'saved' : (document.querySelector('#toast')?.textContent.trim() || false)"));
        assert.equal(homeSaveState,"saved",`Home preferences save failed: ${homeSaveState}`);
        await cdp.evaluate("document.querySelector('#nav_home').click()");
        await waitFor("Home layout refresh", async () => await cdp.evaluate("document.querySelector('[data-home-section=recently_added]').hidden && document.querySelector('[data-home-section=favorites]').style.order==='0' && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const savedHomePreferences = await (await fetch(`${base}/api/preferences`, { headers: { cookie } })).json();
        assert.ok(!savedHomePreferences.home_sections.includes("recently_added"), "disabled Home sections should persist to the server");
        assert.equal(savedHomePreferences.home_sections[0], "favorites", "Home section ordering should persist to the server");
        assert.ok(savedHomePreferences.home_shortcuts.includes("section:recently_played"), "Home quick access should persist supported shortcuts to the account");
        await cdp.evaluate("(()=>{document.querySelector('#nav_home').click();document.querySelector('#nav_account').click();document.querySelector('#settings_category_home').click();document.querySelector('#home_configure').click()})()");
        await waitFor("Home collection rule customization", async () => await cdp.evaluate("!document.querySelector('#home_preferences_modal').hidden && !!document.querySelector('#home_section_options [data-home-rule=frequently_played]')"));
        await cdp.evaluate("document.querySelector('#home_section_options [data-home-rule=frequently_played]').click()");
        await waitFor("Home rule editor", async () => await cdp.evaluate("!document.querySelector('#smart_modal').hidden && document.querySelector('#smart_modal_title').textContent.includes('Frequently played')"));
        await cdp.evaluate("(()=>{const row=document.querySelector('#smart_rules .smart-rule-condition');const field=row.querySelector('.smart-rule-field');field.value='title';field.dispatchEvent(new Event('change',{bubbles:true}));row.querySelector('.smart-rule-value').value='Browser Fixture 02';document.querySelector('#smart_preview').click()})()");
        await waitFor("Home rule preview", async () => await cdp.evaluate("/\\btracks? match(?:es)?\\b/.test(document.querySelector('#smart_preview_result').textContent)"));
        await cdp.evaluate("document.querySelector('#smart_modal_save').click()");
        await waitFor("Home rule added to draft", async () => await cdp.evaluate("document.querySelector('#smart_modal').hidden && !document.querySelector('#home_preferences_modal').hidden"));
        await cdp.evaluate("document.querySelector('#home_preferences_save').click()");
        await waitFor("Home rule preference saved", async () => await cdp.evaluate("document.querySelector('#home_preferences_modal').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const homeRulePreferences = await (await fetch(`${base}/api/preferences`, { headers: { cookie } })).json();
        assert.equal(homeRulePreferences.home_rules.frequently_played.rules[0].field, "title");
        assert.equal(homeRulePreferences.home_rules.frequently_played.rules[0].value, "Browser Fixture 02", "edited Home collection rules should persist through the user workflow");

        const libraryInitialStartedAt=Date.now();
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library navigation", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        const libraryInitialMs=Date.now()-libraryInitialStartedAt;
        const library = await cdp.evaluate(`(() => {const rows=[...document.querySelectorAll('#library_content tbody tr')],limit=document.querySelector('.playerbar').getBoundingClientRect().top;return {title:document.querySelector('#view_title')?.textContent.trim(),rows:rows.length,visibleRows:rows.filter(row=>{const r=row.getBoundingClientRect();return r.top>=0&&r.bottom<=limit}).length,density:document.body.dataset.density,status:document.querySelector('#view_status')?.textContent.trim(),artist:document.querySelector('#library_content tbody tr .t-sub')?.textContent.trim(),album:document.querySelector('#library_content tbody tr [data-library-column=album]')?.textContent.trim(),overflow:document.body.scrollWidth-innerWidth}})()`);
        assert.equal(library.title, "Library");
        assert.equal(library.rows, Math.min(fixtureCount, 200), `Library should render one bounded initial page from ${fixtureCount} imported tracks`);
        const libraryToolbarLayout=await cdp.evaluate("(()=>{const tabs=document.querySelector('#library_browse_tabs').getBoundingClientRect(),actions=document.querySelector('.library-actions').getBoundingClientRect(),play=document.querySelector('#library_play_all').getBoundingClientRect(),shuffle=document.querySelector('#library_shuffle').getBoundingClientRect(),filter=document.querySelector('#library_controls_toggle').getBoundingClientRect(),select=document.querySelector('#library_select_all').getBoundingClientRect();return {tabsBottom:tabs.bottom,actionsTop:actions.top,playVisible:play.width>0,shuffleVisible:shuffle.width>0,filterVisible:filter.width>0,selectVisible:select.width>0,filterClosed:!document.querySelector('#library_controls').open,sortHidden:getComputedStyle(document.querySelector('#cmd_library_tools')).display==='none'}})()");
        assert.ok(libraryToolbarLayout.tabsBottom<=libraryToolbarLayout.actionsTop,`Library browse tabs and track actions should occupy separate reference-aligned rows: ${JSON.stringify(libraryToolbarLayout)}`);
        assert.equal(libraryToolbarLayout.playVisible&&libraryToolbarLayout.shuffleVisible&&libraryToolbarLayout.filterVisible&&libraryToolbarLayout.selectVisible,true,"Library actions should expose Play all, Shuffle, Filter and Select in one row");
        assert.equal(libraryToolbarLayout.filterClosed&&libraryToolbarLayout.sortHidden,true,"Library sort and filter details should stay out of the default composition");
        await cdp.evaluate("document.querySelector('#library_controls_toggle').click()");
        await waitFor("Library filter disclosure",async()=>await cdp.evaluate("document.querySelector('#library_controls').open&&document.querySelector('#library_controls_toggle').getAttribute('aria-expanded')==='true'&&getComputedStyle(document.querySelector('#cmd_library_tools')).display!=='none'"));
        await cdp.evaluate("document.querySelector('#library_controls_toggle').click()");
        await cdp.evaluate("(()=>{const sort=document.querySelector('#song_sort');sort.value='az';sort.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate(`localStorage.getItem(${JSON.stringify(`sp_lite_library_sort:${apiLibrary.context.user_id}`)})`),"az","Library sort should persist under the signed-in account key");
        await cdp.evaluate("(()=>{const album=document.querySelector('#library_column_album');album.checked=false;album.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate(`JSON.parse(localStorage.getItem(${JSON.stringify(`sp_lite_library_columns:${apiLibrary.context.user_id}`)})).includes('album')`),false,"Library column selection should persist under the signed-in account key");
        await cdp.send("Page.reload");
        await waitFor("Library sort preference reload",async()=>await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library restores saved preferences",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden&&document.querySelector('#song_sort').value==='az'&&document.querySelector('#library_column_album').checked===false&&document.querySelector('th[data-library-column=album]').hidden"));
        await cdp.evaluate("document.querySelector('#library_columns_reset').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#library_column_album').checked&&document.querySelector('th[data-library-column=album]').hidden===false"),true,"Library column reset should restore the useful defaults");
        await cdp.evaluate("(()=>{const sort=document.querySelector('#song_sort');sort.value='recent';sort.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='Northbound';search.dispatchEvent(new Event('input',{bubbles:true}));const filter=document.querySelector('#song_filter');filter.value='all';filter.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#library_content tbody tr .library-title-select')?.click();const view=document.querySelector('#view_library');view.scrollTop=Math.min(240,view.scrollHeight-view.clientHeight)})()");
        await waitFor("Library selection saved before search",async()=>await cdp.evaluate("document.querySelector('#library_content tbody tr[aria-selected=true]')"));
        const libraryBeforeSearch=await cdp.evaluate("(()=>({query:document.querySelector('#search').value,sort:document.querySelector('#song_sort').value,filter:document.querySelector('#song_filter').value,selection:document.querySelector('#library_content tbody tr[aria-selected=true]')?.dataset.video,scrollTop:document.querySelector('#view_library').scrollTop}))()");
        await cdp.evaluate("document.querySelector('#btn_global_search').click()");
        await waitFor("Global Search opened from filtered Library",async()=>await cdp.evaluate("!document.querySelector('#view_search').hidden&&document.querySelector('#global_search_input')"));
        await cdp.evaluate("(()=>{const input=document.querySelector('#global_search_input');input.value='Amber Coast';input.dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('#global_search_back').click()})()");
        await waitFor("Library context restored from Global Search",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden&&document.querySelector('#search').value==='Northbound'"));
        const libraryAfterSearch=await cdp.evaluate("(()=>({query:document.querySelector('#search').value,sort:document.querySelector('#song_sort').value,filter:document.querySelector('#song_filter').value,selection:document.querySelector('#library_content tbody tr[aria-selected=true]')?.dataset.video,scrollTop:document.querySelector('#view_library').scrollTop}))()");
        assert.deepEqual(libraryAfterSearch,libraryBeforeSearch,"Back from Global Search should restore the Library query, sort, filter, selection and scroll position");
        await cdp.evaluate("(()=>{document.querySelector('#search').value='';document.querySelector('#search').dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('#song_filter').value='all';document.querySelector('#song_filter').dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#view_library').scrollTop=0;document.querySelector('#sel_clear').click()})()");
        const libraryAccessibleControls=await cdp.evaluate("(()=>{const root=document.querySelector('#view_library'),visible=element=>element.getClientRects().length>0&&!element.closest('[hidden]'),name=element=>element.getAttribute('aria-label')||element.getAttribute('title')||[...(element.labels||[])].map(label=>label.textContent).join(' ').trim()||element.innerText?.trim()||element.getAttribute('placeholder')||'';return {checked:[...root.querySelectorAll('button,input,select,summary,[role=button]')].filter(visible).length,missing:[...root.querySelectorAll('button,input,select,summary,[role=button]')].filter(visible).filter(element=>!name(element)).map(element=>({tag:element.tagName,id:element.id,type:element.type||'',text:element.innerText?.trim()||''})).slice(0,20)}})()");
        assert.equal(libraryAccessibleControls.missing.length,0,`visible Library controls need accessible names: ${JSON.stringify(libraryAccessibleControls)}`);
        if (fixtureCount > 12) {
            assert.match(library.status,new RegExp("^"+fixtureCount+" tracks · "),"the complete library summary should not repeat its count unit");
            assert.match(library.status,/Duration missing for 1 track/,"the library summary should show unknown duration coverage rather than counting it as zero");
            assert.match(library.artist,/Northbound|Mira Sol|The Quiet Hours|Amber Coast|Lena Vale|Parallel Lines|June Static|Orion Park|Mellow Arcade/,"realistic synthetic metadata should render a named artist");
            assert.notEqual(library.album,"—","realistic synthetic metadata should render album names");
        }
        assert.ok(library.overflow <= 1, `Library page overflows horizontally: ${JSON.stringify(library)}`);
        assert.ok(await cdp.evaluate("!!document.querySelector('#library_import')"),"Library should expose its single header Import action");
        await cdp.evaluate("document.querySelector('#library_import').click()");
        await waitFor("Library header opens Import workspace",async()=>await cdp.evaluate("!document.querySelector('#view_import').hidden&&document.querySelector('#view_title').textContent.trim()==='Import music'"));
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("return to Library after header Import action",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        await captureScreenshot(cdp, "desktop-library");
        await cdp.evaluate("document.querySelector('#profile_menu_button').click()");
        const userProfileMenu=await cdp.evaluate("({username:document.querySelector('#profile_username').textContent,adminHidden:document.querySelector('#profile_open_admin').hidden,open:document.querySelector('#profile_menu').open})");
        assert.equal(userProfileMenu.username,"browser-test");assert.equal(userProfileMenu.adminHidden,false);assert.equal(userProfileMenu.open,true);
        await cdp.evaluate("document.querySelector('#profile_open_account').click()");
        await waitFor("profile menu account entry",async()=>await cdp.evaluate("!document.querySelector('#view_account').hidden&&document.querySelector('#settings_tab_account').classList.contains('active')"));
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("return to Library from profile account",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        await cdp.evaluate("document.querySelector('[data-library-browse-mode=artists]').click()");
        await waitFor("Library artist groups",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('Artists (')&&document.querySelectorAll('#library_content [data-library-group-open]').length>0"));
        await captureScreenshot(cdp,"desktop-library-artists");
        const firstArtistGroup=await cdp.evaluate("document.querySelector('#library_content [data-library-group-open]').dataset.libraryGroupOpen");
        await cdp.evaluate("document.querySelector('#library_content [data-library-group-open]').click()");
        await waitFor("artist group track detail",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('"+firstArtistGroup.replaceAll("'","\\'")+" (')&&document.querySelectorAll('#library_content tbody tr').length>0"));
        await captureScreenshot(cdp,"desktop-library-artist-detail");
        await cdp.evaluate("document.querySelector('[data-library-browse-mode=albums]').click()");
        await waitFor("Library album groups",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('Albums (')&&document.querySelectorAll('#library_content [data-library-group-open]').length>0"));
        await captureScreenshot(cdp,"desktop-library-albums");
        const firstAlbumGroup=await cdp.evaluate("document.querySelector('#library_content [data-library-group-open]').dataset.libraryGroupOpen");
        await cdp.evaluate("document.querySelector('#library_content [data-library-group-open]').click()");
        await waitFor("album group track detail",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('"+firstAlbumGroup.replaceAll("'","\\'")+" (')&&document.querySelectorAll('#library_content tbody tr').length>0"));
        await captureScreenshot(cdp,"desktop-library-album-detail");
        await cdp.evaluate("document.querySelector('[data-library-browse-mode=tracks]').click()");
        await waitFor("Library tracks mode restored",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('Songs (')&&document.querySelectorAll('#library_content tbody tr').length>0"));
        await cdp.evaluate("document.querySelector('#nav_favorites').click()");
        await waitFor("Favorites collection detail",async()=>await cdp.evaluate("document.querySelector('#song_filter').value==='favorites'&&document.querySelectorAll('#library_content tbody tr').length>0"));
        await captureScreenshot(cdp,"desktop-library-favorites");
        await cdp.evaluate("(()=>{document.querySelector('#nav_library').click();const filter=document.querySelector('#song_filter');filter.value='all';filter.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("Library restored after Favorites detail",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden&&document.querySelector('#library_title').textContent.startsWith('Songs (')"));
        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("Account settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden"));
        await cdp.evaluate("document.querySelector('#settings_category_appearance').click()");
        await waitFor("Appearance settings", async () => await cdp.evaluate("!document.querySelector('#settings_panel_appearance').hidden"));
        await cdp.evaluate("(()=>{const density=document.querySelector('#settings_density');density.value='compact';density.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#nav_library').click()})()");
        await waitFor("compact Library layout", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden && document.body.dataset.density==='compact' && document.querySelectorAll('#library_content tbody tr').length>0"));
        const compactLibrary = await cdp.evaluate(`(() => {const rows=[...document.querySelectorAll('#library_content tbody tr')],limit=document.querySelector('.playerbar').getBoundingClientRect().top,first=rows[0]?.getBoundingClientRect(),cell=rows[0]?.querySelector('td')?.getBoundingClientRect(),localSearch=document.querySelector('#cmd_search_wrap')?.getBoundingClientRect(),globalSearch=document.querySelector('#btn_global_search')?.getBoundingClientRect();return {visibleRows:rows.filter(row=>{const r=row.getBoundingClientRect();return r.top>=0&&r.bottom<=limit}).length,rowHeight:first?.height,firstRowTop:first?.top,playerTop:limit,cellHeight:cell?.height,density:document.body.dataset.density,localSearch:localSearch&&{x:localSearch.x,y:localSearch.y,width:localSearch.width,height:localSearch.height},globalSearch:globalSearch&&{x:globalSearch.x,y:globalSearch.y,width:globalSearch.width,height:globalSearch.height},overflow:document.documentElement.scrollWidth-innerWidth}})()`);
        assert.ok(compactLibrary.visibleRows >= 12, `compact desktop Library should fit at least 12 complete tracks at 1366×768: ${JSON.stringify(compactLibrary)}`);
        assert.ok(compactLibrary.localSearch.width<=220&&compactLibrary.localSearch.width>=180,`Library-local search should stay in its approved 220px toolbar width: ${JSON.stringify(compactLibrary.localSearch)}`);
        assert.ok(compactLibrary.globalSearch.width<=420&&compactLibrary.globalSearch.width>=400,`global Search should remain visible at its approved 420px header width: ${JSON.stringify(compactLibrary.globalSearch)}`);
        assert.ok(compactLibrary.overflow <= 1, `compact desktop Library overflows horizontally: ${JSON.stringify(compactLibrary)}`);
        await captureScreenshot(cdp, "desktop-library-compact");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1093,height:614,deviceScaleFactor:1.25,mobile:false});await sleep(150);
        const enlargedLibraryLayout=await cdp.evaluate("(()=>({width:innerWidth,height:innerHeight,overflow:document.documentElement.scrollWidth-innerWidth,libraryVisible:!document.querySelector('#view_library').hidden,contentWidth:document.querySelector('#view_library').getBoundingClientRect().width,playerVisible:document.querySelector('.playerbar').getBoundingClientRect().height>0,controlsVisible:document.querySelector('#library_controls_toggle').getBoundingClientRect().width>0||document.querySelector('#cmd_library_tools').getBoundingClientRect().height>0}))()");
        assert.ok(enlargedLibraryLayout.overflow<=1,`125% desktop zoom should not create horizontal page overflow: ${JSON.stringify(enlargedLibraryLayout)}`);
        assert.equal(enlargedLibraryLayout.libraryVisible,true,"Library remains reachable with 125% desktop zoom");
        assert.ok(enlargedLibraryLayout.playerVisible&&enlargedLibraryLayout.controlsVisible,`persistent player and collapsed Library controls remain reachable at 125% zoom: ${JSON.stringify(enlargedLibraryLayout)}`);
        await captureScreenshot(cdp,"desktop-library-125pct");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(120);
        await cdp.evaluate("document.querySelector('#library_content tbody .library-title-select').focus()");
        await waitFor("focused Library track reveals its explicit Play action",async()=>await cdp.evaluate("getComputedStyle(document.querySelector('#library_content tbody .library-inline-play')).opacity==='1'"));
        await captureScreenshot(cdp,"desktop-library-row-focus");
        const rowSelection=await cdp.evaluate(`(()=>{const table=document.querySelector('#library_content table'),rows=[...table.querySelectorAll('tbody tr')],count=()=>table.querySelectorAll('tbody .rowcheck:checked').length,first=rows[0],second=rows[1],fourth=rows[3];first.querySelector('.library-title-select').click();const single={count:count(),first:first.getAttribute('aria-selected')};second.querySelector('.library-title-select').dispatchEvent(new MouseEvent('click',{bubbles:true,ctrlKey:true}));fourth.querySelector('.library-title-select').dispatchEvent(new MouseEvent('click',{bubbles:true,shiftKey:true}));const range={count:count(),last:fourth.getAttribute('aria-selected')};table.focus();table.dispatchEvent(new KeyboardEvent('keydown',{key:'a',ctrlKey:true,bubbles:true,cancelable:true}));const all={count:count(),total:rows.length};first.dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,cancelable:true,button:2}));const menuOpen=!document.querySelector('#row_menu').hidden;window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));const menuClosed=document.querySelector('#row_menu').hidden;return {single,range,all,menuOpen,menuClosed,playColumn:!!table.querySelector('.library-play-column'),inlinePlay:table.querySelectorAll('.library-inline-play').length,rows:rows.length}})()`);
        assert.deepEqual(rowSelection.single,{count:1,first:"true"},"a desktop track click should select one track without starting playback");
        assert.equal(rowSelection.range.count,4,"Ctrl-click should toggle and Shift-click should extend the selected range");
        assert.deepEqual(rowSelection.all,{count:rowSelection.rows,total:rowSelection.rows},"Ctrl+A inside the focused Library should select every current match");
        assert.equal(rowSelection.menuOpen,true,"right-click should open the authorized track action menu");
        assert.equal(rowSelection.menuClosed,true,"Escape should close the desktop track action menu");
        assert.equal(rowSelection.playColumn,false,"desktop Library rows should not repeat a dedicated Play column");
        assert.equal(rowSelection.inlinePlay,rowSelection.rows,"each row should retain its hover/focus Play affordance");
        const doubleClickTitle=await cdp.evaluate("document.querySelector('#library_content tbody tr .t-title')?.textContent.trim()");
        await cdp.evaluate("document.querySelector('#sel_clear').click();document.querySelector('#library_content tbody tr .library-title-select').dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
        await waitFor("desktop double-click plays the focused track",async()=>await cdp.evaluate(`!document.querySelector('#audio').paused&&document.querySelector('#audio').readyState>=2&&document.querySelector('#np_title').textContent.trim()===${JSON.stringify(doubleClickTitle)}`));
        await cdp.evaluate("document.querySelector('#btn_stop').click()");
        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("real streamed playback", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio').readyState>=2 && document.querySelector('#audio').currentTime>0.1"));
        const firstPlayingTitle = await cdp.evaluate("document.querySelector('#np_title').textContent.trim()");
        await cdp.evaluate("document.querySelector('#btn_next').click()");
        await waitFor("online Next playback transition", async () => await cdp.evaluate(`!document.querySelector('#audio').paused && document.querySelector('#np_title').textContent.trim()!==${JSON.stringify(firstPlayingTitle)} && document.querySelector('#audio').readyState>=2`));
        const playbackTransition = await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,readyState:document.querySelector('#audio').readyState})");
        const playbackBeforeNavigation=await cdp.evaluate("(()=>({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,position:document.querySelector('#audio').currentTime,queue:[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.trackId||row.dataset.vid)}))()");
        await cdp.evaluate("document.querySelector('#nav_home').click()");
        await waitFor("Home while playback continues",async()=>await cdp.evaluate("!document.querySelector('#view_home').hidden&&document.querySelector('#np_title').textContent.trim()"));
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library return while playback continues",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden&&document.querySelector('#np_title').textContent.trim()"));
        const playbackAfterNavigation=await cdp.evaluate("(()=>({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,position:document.querySelector('#audio').currentTime,queue:[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.trackId||row.dataset.vid)}))()");
        assert.equal(playbackAfterNavigation.title,playbackBeforeNavigation.title,"page navigation must preserve the current track");
        assert.equal(playbackAfterNavigation.paused,playbackBeforeNavigation.paused,"page navigation must preserve active play state");
        assert.deepEqual(playbackAfterNavigation.queue,playbackBeforeNavigation.queue,"page navigation must not rewrite the queue");
        assert.ok(playbackAfterNavigation.position>=playbackBeforeNavigation.position,"page navigation must not rewind the active source");
        const stalePlaybackBefore=await cdp.evaluate("(()=>({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,queue:[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.trackId||row.dataset.vid),rows:document.querySelectorAll('#library_content tbody tr').length}))()");
        await cdp.evaluate(`(()=>{window.__v2OriginalFetch=window.fetch;window.__v2FailLibraryOnce=true;window.fetch=function(input,init){if(window.__v2FailLibraryOnce&&String(input).includes('/api/library')){window.__v2FailLibraryOnce=false;return Promise.reject(new TypeError('Failed to fetch'));}return window.__v2OriginalFetch.call(this,input,init)}})()`);
        await cdp.evaluate("document.querySelector('#connection_settings').click();document.querySelector('#settings_connection_retry').click()");
        await waitFor("stale-library offline refresh state",async()=>await cdp.evaluate("document.querySelector('#connection_details').dataset.phase==='unreachable'&&document.querySelector('#settings_connection_retry_status').textContent.includes('Could not reach')"));
        const stalePlaybackAfter=await cdp.evaluate("(()=>({phase:document.querySelector('#connection_details').dataset.phase,notice:document.querySelector('#library_state_panel').textContent,track:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,queue:[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.trackId||row.dataset.vid),rows:document.querySelectorAll('#library_content tbody tr').length}))()");
        assert.match(stalePlaybackAfter.notice,/Showing the last loaded library/);
        assert.equal(stalePlaybackAfter.track,stalePlaybackBefore.title,"failed refresh must preserve the active track");
        assert.equal(stalePlaybackAfter.paused,stalePlaybackBefore.paused,"failed refresh must preserve playback state");
        assert.deepEqual(stalePlaybackAfter.queue,stalePlaybackBefore.queue,"failed refresh must preserve the queue");
        assert.equal(stalePlaybackAfter.rows,stalePlaybackBefore.rows,"failed refresh must preserve loaded Library rows");
        await captureScreenshot(cdp,"desktop-stale-library-recovery");
        await cdp.evaluate("window.fetch=window.__v2OriginalFetch;document.querySelector('#settings_connection_retry').click()");
        await waitFor("recovered Library connection",async()=>await cdp.evaluate("document.querySelector('#connection_details').dataset.phase==='ready'&&document.querySelector('#settings_connection_retry_status').textContent==='Connection refreshed.'"));
        const recoveredPlayback=await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,queue:[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.trackId||row.dataset.vid),rows:document.querySelectorAll('#library_content tbody tr').length})");
        assert.equal(recoveredPlayback.title,stalePlaybackBefore.title,"successful retry must preserve the active track");
        assert.equal(recoveredPlayback.paused,stalePlaybackBefore.paused,"successful retry must preserve playback state");
        assert.deepEqual(recoveredPlayback.queue,stalePlaybackBefore.queue,"successful retry must preserve the queue");
        assert.equal(recoveredPlayback.rows,stalePlaybackBefore.rows,"successful retry must restore Library rows");
        await cdp.evaluate("document.querySelector('#inspector_tab_now').click();document.querySelector('#np_add_to_playlists').click()");
        await waitFor("Now Playing playlist picker",async()=>await cdp.evaluate("!document.querySelector('#modal3').hidden && document.querySelectorAll('#modal3_targets [data-playlist-target]').length>0"));
        const nowPlayingPicker=await cdp.evaluate("({track:document.querySelector('#modal3_track').textContent.trim(),title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,addDisabled:document.querySelector('#np_add_to_playlists').disabled})");
        assert.equal(nowPlayingPicker.track,nowPlayingPicker.title,"Now Playing should assign the current track through the shared picker");
        assert.equal(nowPlayingPicker.paused,false,"opening the Now Playing picker must preserve playback");
        assert.equal(nowPlayingPicker.addDisabled,false,"Now Playing assignment should become available for the active track");
        await captureScreenshot(cdp,"desktop-now-playing-playlist-picker");
        await cdp.evaluate("document.querySelector('#modal3_cancel').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#np_title').textContent.trim()"),nowPlayingPicker.title,"closing Now Playing assignment should preserve the current track");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");
        await cdp.evaluate("document.querySelector('#nav_import').click()");
        await waitFor("dedicated Import workspace", async () => await cdp.evaluate("!document.querySelector('#view_import').hidden && document.querySelector('#view_title').textContent.trim()==='Import music' && document.querySelector('#nav_import').classList.contains('active')"));
        const importSafetyCopy=await cdp.evaluate("document.querySelector('.import-safety-note').textContent");
        assert.match(importSafetyCopy,/original files stay where they are/i,"Import must explain that it copies files without moving originals");
        assert.match(importSafetyCopy,/identical audio is reused/i,"Import must explain duplicate audio reuse");
        const importDropContract=await cdp.evaluate(`(()=>{const bytes=Uint8Array.from(atob('${Buffer.from(id3PreviewFixture()).toString("base64")}'),ch=>ch.charCodeAt(0)),file=new File([bytes],'Dropped preview.mp3',{type:'audio/mpeg'}),transfer=new DataTransfer();transfer.items.add(file);const zone=document.querySelector('#import_staged_empty'),folder=document.querySelector('#import_music_folder');zone.dispatchEvent(new DragEvent('dragenter',{bubbles:true,cancelable:true,dataTransfer:transfer}));const highlighted=zone.classList.contains('is-dragging');zone.dispatchEvent(new DragEvent('dragover',{bubbles:true,cancelable:true,dataTransfer:transfer}));zone.dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:transfer}));return {highlighted,cleared:!zone.classList.contains('is-dragging'),copy:zone.textContent.trim(),folderPicker:folder.hasAttribute('webkitdirectory')&&folder.multiple}})()`);
        assert.equal(importDropContract.highlighted,true,"the approved Import drop area should signal a file drag");assert.equal(importDropContract.cleared,true);assert.match(importDropContract.copy,/Drop audio files here/);assert.equal(importDropContract.folderPicker,true,"folder selection should remain available through the native directory chooser");
        await waitFor("dropped audio appears in import review",async()=>await cdp.evaluate("document.querySelector('#import_file_rows .import-file-meta strong')?.textContent==='Dropped preview.mp3'"));
        await cdp.evaluate("document.querySelector('#import_file_rows [data-import-remove]').click()");
        await waitFor("drop fixture removed from review",async()=>await cdp.evaluate("document.querySelector('#import_file_rows .import-file-row')===null"));
        const directoryFixture=Buffer.from(wavFixture(18)).toString("base64");
        await cdp.evaluate(`(()=>{const bytes=Uint8Array.from(atob('${directoryFixture}'),ch=>ch.charCodeAt(0)),file=new File([bytes],'Folder-selected.wav',{type:'audio/wav'}),transfer=new DataTransfer();Object.defineProperty(file,'webkitRelativePath',{value:'Album/Folder-selected.wav'});transfer.items.add(file);const input=document.querySelector('#import_music_folder');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("directory-selected file appears in import review",async()=>await cdp.evaluate("document.querySelector('#import_file_rows .import-file-meta strong')?.textContent==='Folder-selected.wav'"));
        const directoryReview=await cdp.evaluate("({name:document.querySelector('#import_file_rows .import-file-meta strong')?.textContent,relativePath:document.querySelector('#import_music_folder').files[0]?.webkitRelativePath||'',rows:document.querySelectorAll('#import_file_rows .import-file-row').length})");
        assert.equal(directoryReview.rows,1);assert.equal(directoryReview.name,"Folder-selected.wav");
        await cdp.evaluate("document.querySelector('#import_file_rows [data-import-remove]').click()");
        await waitFor("directory fixture removed from review",async()=>await cdp.evaluate("document.querySelector('#import_file_rows .import-file-row')===null"));
        await captureScreenshot(cdp,"desktop-import-empty");
        await auditKeyboardFocus(cdp,"Import");
        await auditVisibleControlNames(cdp,"#shell");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1920,height:1080,deviceScaleFactor:1,mobile:false});
        await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click()");
        await waitFor("wide Import workspace",async()=>await cdp.evaluate("document.querySelector('#shell').dataset.layout==='wide' && document.querySelector('#inspector').hidden"));
        const importGrid=await cdp.evaluate("(()=>{const view=document.querySelector('#view_import').getBoundingClientRect(),contentX=view.left+parseFloat(getComputedStyle(document.querySelector('#view_import')).paddingLeft),title=document.querySelector('#view_title').getBoundingClientRect();return {contentX,titleX:title.left,viewport:innerWidth,overflow:document.documentElement.scrollWidth-innerWidth}})()");
        assert.ok(Math.abs(importGrid.contentX-importGrid.titleX)<=1,`wide Import content should share the page header origin: ${JSON.stringify(importGrid)}`);
        assert.ok(importGrid.overflow<=1,`wide Import workspace should not overflow: ${JSON.stringify(importGrid)}`);
        const sharedFrameMetrics=await cdp.evaluate("(()=>({frames:[...document.querySelectorAll('.page-frame')].map(frame=>({id:frame.id,left:getComputedStyle(frame).paddingLeft,right:getComputedStyle(frame).paddingRight})),title:(()=>{const title=document.querySelector('#view_title'),style=getComputedStyle(title);return {fontSize:style.fontSize,lineHeight:style.lineHeight,fontWeight:style.fontWeight}})()}))()");
        assert.ok(sharedFrameMetrics.frames.length>=8,"normal PC screens should use the shared PageFrame owner");
        assert.equal(new Set(sharedFrameMetrics.frames.map(frame=>frame.left)).size,1,`normal PC screen content must use one shared horizontal inset: ${JSON.stringify(sharedFrameMetrics.frames)}`);
        assert.equal(new Set(sharedFrameMetrics.frames.map(frame=>frame.right)).size,1,`normal PC screen content must use one shared horizontal inset: ${JSON.stringify(sharedFrameMetrics.frames)}`);
        assert.deepEqual(sharedFrameMetrics.title,{fontSize:"28px",lineHeight:"33.6px",fontWeight:"650"},"the active page title should use the shared page-title typography");
        await captureScreenshot(cdp,"desktop-import-wide-1920");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});
        await cdp.evaluate("document.querySelector('#btn_toggle_inspector').click()");
        await waitFor("Import workspace panel restored",async()=>await cdp.evaluate("!document.querySelector('#inspector').hidden"));
        await cdp.evaluate("(()=>{window.prompt=()=> 'Smoke destination';document.querySelector('#btn_new_collection').click()})()");
        await waitFor("new collection destination", async () => await cdp.evaluate("document.querySelectorAll('#import_destination option').length===2 && [...document.querySelectorAll('#import_destination option')].some(option=>option.textContent==='Smoke destination')"));
        const destinationCollectionId = await cdp.evaluate("document.querySelector('#import_destination').value");
        const collectionScope = await cdp.evaluate("({options:document.querySelectorAll('#library_scope option').length,scope:document.querySelector('#library_scope').value,destinations:document.querySelectorAll('#import_destination option').length})");
        assert.equal(collectionScope.options, 3, "All music and both readable collections should be available scopes");
        assert.equal(collectionScope.destinations, 2, "both owned collections should be valid import destinations");
        const embeddedPreviewFixture=Buffer.from(id3PreviewFixture()).toString("base64");
        await cdp.evaluate(`(()=>{const bytes=Uint8Array.from(atob('${embeddedPreviewFixture}'),ch=>ch.charCodeAt(0)),file=new File([bytes],'Wrong filename.mp3',{type:'audio/mpeg'}),transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("embedded ID3 tag preview",async()=>await cdp.evaluate("document.querySelector('#import_file_rows .import-file-preview')?.textContent.includes('Embedded preview album')&&document.querySelector('#import_file_rows .import-file-preview')?.textContent.includes('Embedded tags previewed')"));
        const embeddedPreview=await cdp.evaluate("(()=>{const row=document.querySelector('#import_file_rows .import-file-row');return {preview:row.querySelector('.import-file-preview').textContent,titlePlaceholder:row.querySelector('[data-import-metadata-field=title]').placeholder,artistPlaceholder:row.querySelector('[data-import-metadata-field=artist]').placeholder}})()");
        assert.match(embeddedPreview.preview,/Embedded preview title/);assert.match(embeddedPreview.preview,/Embedded preview artist/);assert.match(embeddedPreview.preview,/Embedded preview album/);assert.equal(embeddedPreview.titlePlaceholder,"Embedded preview title");assert.equal(embeddedPreview.artistPlaceholder,"Embedded preview artist");
        const embeddedCaptureBounds=await cdp.evaluate("(()=>{const view=document.querySelector('#view_import'),row=document.querySelector('#import_file_rows .import-file-row'),desiredTop=view.getBoundingClientRect().top+175;view.scrollTop+=row.getBoundingClientRect().top-desiredTop;const rect=row.getBoundingClientRect();return {top:rect.top,bottom:rect.bottom,viewport:innerHeight}})()");
        assert.ok(embeddedCaptureBounds.top>=100&&embeddedCaptureBounds.bottom<=embeddedCaptureBounds.viewport-100,`embedded tag review should be visible above the persistent player: ${JSON.stringify(embeddedCaptureBounds)}`);
        await captureScreenshot(cdp,"desktop-import-embedded-tags");
        await cdp.evaluate("document.querySelector('#import_clear_selection').click()");
        await waitFor("embedded preview fixture cleared",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===0"));
        await cdp.evaluate("(()=>{const select=document.querySelector('#library_scope');select.value=select.options[1].value;select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length"), Math.min(fixtureCount, 200), "selecting the user's collection should render a bounded page of its authorized tracks");
        const linkedFixture = Buffer.from(wavFixture(0)).toString("base64");
        const newSubsetFixture = Buffer.from(wavFixture(91 + fixtureCount)).toString("base64");
        const repeatedFixture = Buffer.from(wavFixture(0)).toString("base64");
        await cdp.evaluate(`(()=>{const select=document.querySelector('#import_destination');select.value=select.options[1].value;select.dispatchEvent(new Event('change',{bubbles:true}));const files=[];for(const [name,encoded] of [['Linked existing track.wav','${linkedFixture}'],['Subset new track.wav','${newSubsetFixture}'],['Repeated existing track.wav','${repeatedFixture}']]){const binary=atob(encoded);const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));files.push(new File([bytes],name,{type:'audio/wav'}))}const transfer=new DataTransfer();files.forEach(file=>transfer.items.add(file));const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("reviewable staged Import subset",async()=>await cdp.evaluate("!document.querySelector('#import_staged_review').hidden && document.querySelectorAll('#import_file_rows .import-file-row').length===3 && !document.querySelector('#import_start').disabled"));
        await waitFor("local staged audio duration preview",async()=>await cdp.evaluate("[...document.querySelectorAll('#import_file_rows .import-file-row')].some(row=>row.dataset.previewState==='readable'&&row.textContent.includes('Browser-read duration'))"));
        const localAudioPreview=await cdp.evaluate("document.querySelector('#import_file_rows .import-file-row').textContent");
        assert.match(localAudioPreview,/Title suggestion: Linked existing track/);assert.match(localAudioPreview,/Browser-read duration: 0:03/);assert.match(localAudioPreview,/server verifies during import/);
        await cdp.evaluate("(()=>{const rows=[...document.querySelectorAll('#import_file_rows .import-file-row')],target=rows.find(row=>row.querySelector('.import-file-meta strong')?.textContent==='Subset new track.wav');for(const [field,value] of [['title','Curated import title'],['artist','Curated import artist']]){const input=target.querySelector(`[data-import-metadata-field=${field}]`);input.value=value;input.dispatchEvent(new Event('input',{bubbles:true}))}})()");
        assert.equal(await cdp.evaluate("document.querySelectorAll('#import_file_rows [data-import-metadata-field]').length"),6,"each staged file should expose editable title and artist overrides");
        await cdp.evaluate("document.querySelector('#import_analyze_storage').click()");
        await waitFor("exact-hash storage analysis",async()=>await cdp.evaluate("!document.querySelector('#import_storage_analysis').hidden && document.querySelector('#import_storage_analysis').textContent.includes('2 unique audio files') && !document.querySelector('#import_storage_analysis').textContent.includes('Hashing staged audio')"));
        const importStoragePreflight=await cdp.evaluate("({summary:document.querySelector('#import_storage_analysis').textContent.trim(),rows:[...document.querySelectorAll('#import_file_rows .import-file-meta span')].map(node=>node.textContent)})");
        assert.match(importStoragePreflight.summary,/2 exact storage reuse/);assert.match(importStoragePreflight.summary,/additional server audio/);assert.ok(importStoragePreflight.rows.some(text=>text.includes('already in your library')));
        await captureScreenshot(cdp,"desktop-import-storage-preflight");
        await cdp.evaluate("document.querySelector('#import_organization').open=true");
        const organizationRows=await cdp.evaluate("[...document.querySelectorAll('#import_file_rows .import-file-row')].map(row=>row.dataset.importFileRow)");
        assert.equal(organizationRows.length,3,"all staged rows should have independent organization selection");
        for(const index of [1,2])await cdp.evaluate(`(()=>{const box=document.querySelectorAll('#import_file_rows [data-import-select]')[${index}];box.checked=false;box.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await cdp.evaluate("(()=>{document.querySelector('#import_create_playlist_name').value='Import subset A';document.querySelector('#import_create_playlist').click()})()");
        await waitFor("first manual import playlist",async()=>await cdp.evaluate("[...document.querySelectorAll('#import_playlist_targets .playlist-picker-target strong')].some(option=>option.textContent==='Import subset A')"));
        await cdp.evaluate("(()=>{document.querySelector('#import_create_playlist_name').value='Import subset B';document.querySelector('#import_create_playlist').click()})()");
        await waitFor("second manual import playlist",async()=>await cdp.evaluate("[...document.querySelectorAll('#import_playlist_targets .playlist-picker-target strong')].some(option=>option.textContent==='Import subset B')"));
        await cdp.evaluate("(()=>{const search=document.querySelector('#import_playlist_search');search.value='subset A';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelectorAll('#import_playlist_targets [data-import-playlist-target]').length"),1,"Import should reuse searchable playlist picker targets");
        await cdp.evaluate("(()=>{const search=document.querySelector('#import_playlist_search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        assert.ok(await cdp.evaluate("document.querySelectorAll('#import_playlist_targets [data-import-playlist-target]').length>=2"),"clearing picker search should restore all writable targets");
        await cdp.evaluate("document.querySelector('#import_playlist_targets').scrollIntoView({block:'center',inline:'nearest'})");
        await captureScreenshot(cdp,"desktop-import-playlist-picker");
        await cdp.evaluate("(()=>{function chooseTarget(names){for(let pass=0;pass<100;pass++){const inputs=[...document.querySelectorAll('#import_playlist_targets [data-import-playlist-target]')],remove=inputs.find(input=>input.checked&&!names.includes(input.closest('label').querySelector('strong').textContent));if(remove){remove.click();continue}const add=inputs.find(input=>!input.checked&&names.includes(input.closest('label').querySelector('strong').textContent));if(add){add.click();continue}break}}chooseTarget(['Import subset A','Import subset B']);document.querySelector('#import_organization_album').value='Subset Album';document.querySelector('#import_organization_tags').value='Import tag, subset';document.querySelector('#import_apply_organization').click()})()");
        for(const [index,checked] of [[0,false],[1,true],[2,true]])await cdp.evaluate(`(()=>{const box=document.querySelectorAll('#import_file_rows [data-import-select]')[${index}];box.checked=${checked};box.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await cdp.evaluate("(()=>{const rows=[...document.querySelectorAll('#import_file_rows .import-file-row')],unselected=rows.find(row=>row.querySelector('.import-file-meta strong')?.textContent==='Repeated existing track.wav'),box=unselected.querySelector('[data-import-select]');box.checked=false;box.dispatchEvent(new Event('change',{bubbles:true}));const inputs=[...document.querySelectorAll('#import_playlist_targets [data-import-playlist-target]')];for(const input of inputs){const name=input.closest('label').querySelector('strong').textContent,shouldBeSelected=name==='Import subset B';if(input.checked!==shouldBeSelected)input.click()}document.querySelector('#import_organization_album').value='';document.querySelector('#import_organization_tags').value='';document.querySelector('#import_apply_organization').click()})()");
        await sleep(3400);
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(150);
        const mobileImportReview=await cdp.evaluate("({width:document.body.scrollWidth,viewport:innerWidth,rows:document.querySelectorAll('#import_file_rows .import-file-row').length,actionsVisible:!!document.querySelector('#import_apply_organization')&&!document.querySelector('#import_apply_organization').disabled})");
        assert.ok(mobileImportReview.width<=mobileImportReview.viewport+1,`staged Import workspace overflows on narrow screens: ${JSON.stringify(mobileImportReview)}`);
        assert.ok(mobileImportReview.actionsVisible,"subset organization actions should remain available on mobile");
        await captureScreenshot(cdp,"mobile-import-review");
        await cdp.evaluate("(()=>{document.querySelector('#import_organization').open=true;document.querySelector('#import_playlist_targets').scrollIntoView({block:'center',inline:'nearest'})})()");
        await captureScreenshot(cdp,"mobile-import-playlist-picker");
        await cdp.evaluate("document.querySelector('#import_file_rows .import-file-row').scrollIntoView({block:'center',inline:'nearest'})");await sleep(150);
        const mobileAudioPreviewLayout=await cdp.evaluate("(()=>{const row=document.querySelector('#import_file_rows .import-file-row').getBoundingClientRect();return {width:document.documentElement.scrollWidth,viewport:innerWidth,left:row.left,right:row.right,text:document.querySelector('#import_file_rows .import-file-row').textContent}})()");
        assert.ok(mobileAudioPreviewLayout.width<=mobileAudioPreviewLayout.viewport+1,`local import audio preview overflows mobile: ${JSON.stringify(mobileAudioPreviewLayout)}`);assert.ok(mobileAudioPreviewLayout.left>=0&&mobileAudioPreviewLayout.right<=mobileAudioPreviewLayout.viewport+1,`local import audio row is clipped on mobile: ${JSON.stringify(mobileAudioPreviewLayout)}`);assert.match(mobileAudioPreviewLayout.text,/Browser-read duration: 0:03/);
        await captureScreenshot(cdp,"mobile-import-audio-preview");
        await cdp.evaluate("document.querySelector('#import_apply_organization').scrollIntoView({block:'center',inline:'nearest'})");await sleep(150);
        const mobileImportActions=await cdp.evaluate("(()=>{const action=document.querySelector('#import_apply_organization').getBoundingClientRect(),player=document.querySelector('.playerbar').getBoundingClientRect();return {top:action.top,bottom:action.bottom,playerTop:player.top,scrollable:document.querySelector('#view_import').scrollHeight>document.querySelector('#view_import').clientHeight}})()");
        assert.ok(mobileImportActions.top>=0&&mobileImportActions.bottom<=mobileImportActions.playerTop+1,`Import organization action should scroll above the persistent player on mobile: ${JSON.stringify(mobileImportActions)}`);
        await captureScreenshot(cdp,"mobile-import-organization-actions");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(150);
        await captureScreenshot(cdp,"desktop-import-review");
        const linkedTagsBeforeImport=(await(await fetch(`${base}/api/library`,{headers:{cookie}})).json()).track_tags?.[linkedTrackId]||[];
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("subset-organized import completion", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_staged_review').hidden && document.querySelectorAll('#import_result_tracks .import-result-track').length===2"),60000);
        const destinationImportSummary = await cdp.evaluate("document.querySelector('#import_result_text').textContent.trim()");
        const destinationLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        const destinationScope = (destinationLibrary.collections || []).find(collection => collection.id === destinationCollectionId);
        const subsetNewTrackIds=destinationScope.source_ids.filter(id=>id!==linkedTrackId);
        assert.equal(destinationLibrary.collections.find(collection => collection.id === "private:" + apiLibrary.context.user_id).source_ids.length, fixtureCount, "the original collection should retain all tracks");
        assert.equal(destinationScope.source_ids.length, 2, "the new collection should reference the duplicate and new track exactly once each");
        assert.equal(Object.keys(destinationLibrary.songs).length, fixtureCount+1, "the duplicate should reuse its logical track while the new audio adds one track");
        assert.equal(destinationLibrary.songs[linkedTrackId].album,"Subset Album","album organization should persist as a personal override on only the selected subset");
        assert.deepEqual(destinationLibrary.track_tags?.[linkedTrackId], [...linkedTagsBeforeImport,"Import tag","subset"],"personal import tags should apply to the selected subset while preserving existing tags");
        const subsetPlaylists=Object.entries(destinationLibrary.local_playlists||{});
        const subsetPlaylistA=subsetPlaylists.find(([,playlist])=>playlist.name==="Import subset A");
        const subsetPlaylistB=subsetPlaylists.find(([,playlist])=>playlist.name==="Import subset B");
        assert.ok(subsetPlaylistA&&subsetPlaylistB,"manual playlists created in the Import workspace should persist");
        assert.deepEqual(subsetPlaylistA[1].video_ids,[linkedTrackId],"first subset playlist should contain only the selected existing track");
        assert.equal(subsetPlaylistB[1].video_ids.length,2,"multiple playlist assignment and duplicate retries should not create repeated entries");
        const subsetNewTrackId=subsetNewTrackIds[0];
        assert.equal(destinationLibrary.songs[subsetNewTrackId].album,"","unselected album fields should retain the embedded/known value");
        assert.equal(destinationLibrary.songs[subsetNewTrackId].title_override,"Curated import title","per-file title edits should save as an account-scoped override");
        assert.equal(destinationLibrary.songs[subsetNewTrackId].artist_override,"Curated import artist","per-file artist edits should save as an account-scoped override");
        assert.deepEqual(destinationLibrary.track_tags?.[subsetNewTrackId]||[],[],"personal tags should apply only to the selected subset");
        assert.ok(subsetPlaylistB[1].video_ids.includes(subsetNewTrackId),"the second subset should be assigned to its selected playlist");
        assert.match(destinationImportSummary,/1 track imported/);
        assert.match(destinationImportSummary,/1 existing track added to destination/);
        assert.match(destinationImportSummary,/1 duplicate already in destination/);
        await cdp.evaluate(`(()=>{const select=document.querySelector('#library_scope');select.value='${destinationCollectionId}';select.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        assert.equal(await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length"), 2, "the destination scope should contain the existing deduplicated and new tracks");
        await cdp.evaluate("(()=>{const select=document.querySelector('#library_scope');select.value='';select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await cdp.evaluate("(()=>{const input=document.querySelector('#library_column_album');input.checked=false;input.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelector('th[data-library-column=album]').hidden"), true, "column preferences should hide the selected table column");
        await cdp.evaluate("document.querySelector('#library_columns_reset').click()");
        assert.equal(await cdp.evaluate("document.querySelector('th[data-library-column=album]').hidden"), false, "reset should restore default columns");

        const skipConflictFixture = Buffer.from(wavFixture(31 + fixtureCount)).toString("base64");
        await cdp.evaluate(`(() => {window.confirm=message=>{window.__conflictPrompt=message;return false};const binary=atob('${skipConflictFixture}');const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));const file=new File([bytes],'Browser Fixture 01.wav',{type:'audio/wav'});const transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("skipped-conflict file staged",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===1 && !document.querySelector('#import_start').disabled"));
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("skipped filename conflict import", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_result_text')?.textContent.includes('1 same-name conflict skipped')"));
        const conflictSkip = await cdp.evaluate("({prompt:window.__conflictPrompt,summary:document.querySelector('#import_result_text').textContent.trim()})");
        assert.ok(conflictSkip.prompt.includes("Choose OK to keep"), "conflict prompt should explain both keep and skip choices");
        assert.equal((await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs && Object.keys((await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs).length, fixtureCount+1, "skipping a conflict must preserve the existing library");

        const keepConflictFixture = Buffer.from(wavFixture(32 + fixtureCount)).toString("base64");
        await cdp.evaluate(`(() => {window.confirm=()=>true;const binary=atob('${keepConflictFixture}');const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));const file=new File([bytes],'Browser Fixture 01.wav',{type:'audio/wav'});const transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("kept-conflict file staged",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===1 && !document.querySelector('#import_start').disabled"));
        await cdp.evaluate("document.querySelector('#import_start').click()");
        try {
            await waitFor("kept filename conflict import", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_result_text')?.textContent.includes('1 track imported')"));
        } catch (error) {
            const state = await cdp.evaluate("({phase:document.querySelector('#import_result')?.dataset.phase,message:document.querySelector('#import_result_text')?.textContent,files:document.querySelector('#import_music_files')?.files?.length,visibleRows:document.querySelectorAll('#library_content tbody tr').length})");
            throw new Error(`${error.message}; kept-conflict import state: ${JSON.stringify(state)}`);
        }
        const keptFilenameConflicts = (await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs;
        assert.equal(Object.keys(keptFilenameConflicts).length, fixtureCount + 2, "choosing keep should preserve both distinct recordings");
        await cdp.evaluate("document.querySelector('#nav_import').click()");
        await waitFor("Import workspace before upload recovery test",async()=>await cdp.evaluate("!document.querySelector('#view_import').hidden"));
        const recoveryDuplicate=Buffer.from(wavFixture(0)).toString("base64");
        await cdp.evaluate(`(()=>{const select=document.querySelector('#import_destination');select.value=${JSON.stringify(destinationCollectionId)};select.dispatchEvent(new Event('change',{bubbles:true}));const bytes=Uint8Array.from(atob('${recoveryDuplicate}'),ch=>ch.charCodeAt(0)),file=new File([bytes],'Retry duplicate.wav',{type:'audio/wav'}),transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("single staged duplicate for cancel recovery",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===1 && !document.querySelector('#import_start').disabled"));
        const recoveryBefore=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const recoveryBeforeCount=Object.keys(recoveryBefore.songs).length;
        const recoveryBeforeMembership=(recoveryBefore.collections||[]).find(collection=>collection.id===destinationCollectionId)?.source_ids||[];
        assert.ok(recoveryBeforeMembership.includes(fixtureTrackIds[0]),"the exact-duplicate recovery fixture should already belong to its destination");
        await cdp.evaluate("(()=>{window.__musicOriginalSend=XMLHttpRequest.prototype.send;window.__musicOriginalAbort=XMLHttpRequest.prototype.abort;window.__musicPendingXhr=null;let failFirst=true;XMLHttpRequest.prototype.send=function(body){if(failFirst){failFirst=false;window.__musicPendingXhr=this;setTimeout(()=>this.upload.dispatchEvent(new ProgressEvent('progress',{lengthComputable:true,loaded:1,total:100})),0);return}return window.__musicOriginalSend.call(this,body)};XMLHttpRequest.prototype.abort=function(){if(this===window.__musicPendingXhr){this.dispatchEvent(new Event('abort'));return}return window.__musicOriginalAbort.call(this)}})()");
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("upload cancel control is available",async()=>await cdp.evaluate("!document.querySelector('#import_cancel').hidden && document.querySelector('#import_result')?.dataset.phase==='running'"));
        await cdp.evaluate("document.querySelector('#import_cancel').click()");
        await waitFor("canceled import remains retryable",async()=>await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='error' && document.querySelector('#import_result_text').textContent.includes('Some files need attention') && document.querySelector('#import_file_rows .import-file-organization')?.textContent.includes('Upload canceled or interrupted') && !document.querySelector('#import_start').disabled"));
        const cancelRecoveryState=await cdp.evaluate("({message:document.querySelector('#import_result_text').textContent.trim(),item:document.querySelector('#import_file_rows .import-file-organization')?.textContent,staged:document.querySelectorAll('#import_file_rows .import-file-row').length,startEnabled:!document.querySelector('#import_start').disabled})");
        assert.match(cancelRecoveryState.item,/Upload canceled or interrupted/);assert.equal(cancelRecoveryState.staged,1);assert.equal(cancelRecoveryState.startEnabled,true);
        await captureScreenshot(cdp,"desktop-import-cancel-retry");
        await cdp.evaluate("XMLHttpRequest.prototype.send=window.__musicOriginalSend;XMLHttpRequest.prototype.abort=window.__musicOriginalAbort;document.querySelector('#import_start').click()");
        await waitFor("real import retry completes",async()=>await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_staged_review').hidden && document.querySelector('#import_result_text').textContent.includes('duplicate already in destination')"),60000);
        const recoveryAfter=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        assert.equal(Object.keys(recoveryAfter.songs).length,recoveryBeforeCount,"retrying an exact duplicate must not create another media catalog row");
        assert.deepEqual((recoveryAfter.collections||[]).find(collection=>collection.id===destinationCollectionId)?.source_ids||[],recoveryBeforeMembership,"retrying a duplicate must not repeat its collection membership");
        if (fixtureCount > 12) {
            const seeded = seedSyntheticMetadata(path.join(dataRoot, "music.sqlite3"), fixtureCount + 2, true);
            assert.equal(seeded, fixtureCount + 2, "the new subset import and preserved same-name recording should also have realistic metadata");
            const legacyRepairLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
            const legacyRepairTrackId = fixtureTrackIds[Math.min(20,fixtureTrackIds.length-1)];
            assert.equal(legacyRepairLibrary.songs[legacyRepairTrackId].artist,"","the repair fixture should have a genuinely missing artist");
            assert.equal(legacyRepairLibrary.songs[legacyRepairTrackId].original_filename,"Legacy Artist - Legacy Song - Extended Mix.wav");
            await cdp.send("Page.navigate", { url: base });
            await waitFor("catalog metadata refresh after kept filename conflict", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelectorAll('#home_added .home-song-row').length>0"));
            await cdp.evaluate("document.querySelector('#nav_library').click()");
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='Legacy Song';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            await waitFor("realistic same-name track in Library search", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden && [...document.querySelectorAll('#library_content tbody tr')].some(row=>row.textContent.includes('Legacy Song - Extended Mix'))"));
            await cdp.evaluate(`(() => {const id=${JSON.stringify(legacyRepairTrackId)};const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===id);row.querySelector('.rowcheck').click();document.querySelector('#sel_repair_metadata').click()})()`);
            await waitFor("filename metadata review", async () => await cdp.evaluate("!document.querySelector('#metadata_repair_modal').hidden && document.querySelector('#metadata_repair_rows').textContent.includes('Legacy Song - Extended Mix')"));
            const repairPreview=await cdp.evaluate("document.querySelector('#metadata_repair_rows').textContent");
            assert.match(repairPreview,/Legacy Artist/);assert.match(repairPreview,/Legacy Song - Extended Mix/);
            await captureScreenshot(cdp,"desktop-metadata-repair-review");
            await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(120);
            const repairMobile=await cdp.evaluate("(()=>{const modal=document.querySelector('#metadata_repair_modal').getBoundingClientRect();return {width:document.documentElement.scrollWidth,viewport:innerWidth,modalLeft:modal.left,modalRight:modal.right,modalWidth:modal.width,visible:!document.querySelector('#metadata_repair_modal').hidden}})()");
            assert.equal(repairMobile.visible,true);assert.ok(repairMobile.width<=repairMobile.viewport+1,`metadata review overflows mobile: ${JSON.stringify(repairMobile)}`);assert.ok(repairMobile.modalLeft>=0&&repairMobile.modalRight<=repairMobile.viewport+1,`metadata review modal is clipped: ${JSON.stringify(repairMobile)}`);
            await captureScreenshot(cdp,"mobile-metadata-repair-review");
            await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(120);
            await cdp.evaluate("document.querySelector('#metadata_repair_apply').click()");
            await waitFor("filename metadata applied", async () => await cdp.evaluate("document.querySelector('#metadata_repair_modal').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
            const repaired=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs[legacyRepairTrackId];
            assert.equal(repaired.artist,"Legacy Artist");assert.equal(repaired.title_override,"Legacy Song - Extended Mix");
            assert.equal(Object.values((await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs).every(song=>song.artist&&song.album),true,"all distinct same-name tracks should remain distinguishable after the targeted repair");
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            await waitFor("full library restored after metadata repair",async()=>await cdp.evaluate(`document.querySelectorAll('#library_content tbody tr').length===${Math.min(fixtureCount+2,200)}`));
        }

        await cdp.evaluate("(()=>{document.querySelector('#nav_library').click();const scope=document.querySelector('#library_scope');scope.value='';scope.dispatchEvent(new Event('change',{bubbles:true}));const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}));const filter=document.querySelector('#song_filter');filter.value='all';filter.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("all-music Library before tag editing",async()=>await cdp.evaluate(`!document.querySelector('#view_library').hidden&&document.querySelector('#connection_details')?.dataset.phase==='ready'&&document.querySelectorAll('#library_content tbody tr').length===${Math.min(fixtureCount+2,200)}`));
        const taggedTrackId = await cdp.evaluate("document.querySelector('#library_content tbody tr button[data-action=more]')?.dataset.video");
        await cdp.evaluate("document.querySelector('#library_content tbody tr button[data-action=more]').click()");
        await waitFor("track action menu", async () => await cdp.evaluate("!document.querySelector('#row_menu').hidden && document.querySelector('#row_menu [data-act=tags]')"));
        const desktopActionMenu = await cdp.evaluate("(()=>{const r=document.querySelector('#row_menu').getBoundingClientRect();return {left:r.left,right:r.right,top:r.top,bottom:r.bottom,width:innerWidth,height:innerHeight}})()");
        assert.ok(desktopActionMenu.left>=0&&desktopActionMenu.right<=desktopActionMenu.width&&desktopActionMenu.top>=0&&desktopActionMenu.bottom<=desktopActionMenu.height-80,`desktop action menu should remain in the visible workspace: ${JSON.stringify(desktopActionMenu)}`);
        await captureScreenshot(cdp,"desktop-track-action-menu");
        await cdp.evaluate("document.querySelector('#row_menu [data-act=tags]').click()");
        await waitFor("personal tag editor", async () => await cdp.evaluate("!document.querySelector('#tags_modal').hidden"));
        await cdp.evaluate("(() => {document.querySelector('#tags_modal_input').value='Smoke manual, mellow, SMOKE MANUAL';document.querySelector('#tags_modal_save').click()})()");
        try{await waitFor("saved personal tags", async () => {const result=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();return (result.track_tags?.[taggedTrackId]||[]).includes("Smoke manual")&&(result.track_tags?.[taggedTrackId]||[]).includes("mellow");});}
        catch(error){const diagnostic=await cdp.evaluate("({modalHidden:document.querySelector('#tags_modal')?.hidden,input:document.querySelector('#tags_modal_input')?.value,status:document.querySelector('#tags_modal_status')?.textContent,subtitle:document.querySelector('#library_content tbody tr .t-sub')?.textContent,toast:document.querySelector('#toast')?.textContent,track:document.querySelector('#library_content tbody tr button[data-action=more]')?.dataset.video})");throw new Error(`${error.message}; tag editor state: ${JSON.stringify(diagnostic)}`)}
        const taggedLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        const taggedOriginal = taggedLibrary.songs[taggedTrackId];
        const savedTags = taggedLibrary.track_tags?.[taggedTrackId] || [];
        assert.deepEqual(savedTags, ["Smoke manual", "mellow"], "tag editor should normalize and deduplicate personal tags");
        await waitFor("tagged Library row refresh",async()=>await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===${JSON.stringify(taggedTrackId)});const subtitle=row?.querySelector('.t-sub')?.textContent.trim()||'';return subtitle.includes('Smoke manual')&&subtitle.includes('mellow')})()`));
        const renderedSavedTags=await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===${JSON.stringify(taggedTrackId)});return row?.querySelector('.t-sub')?.textContent.trim()||null})()`);
        assert.ok(renderedSavedTags?.includes("Smoke manual")&&renderedSavedTags.includes("mellow"),`the tagged Library row should refresh after a successful save: ${JSON.stringify(renderedSavedTags)}`);
        await cdp.evaluate("(() => {const search=document.querySelector('#search');search.value='Smoke manual';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("tag-aware Library search", async () => await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length===1 && document.querySelector('#library_content tbody tr .t-sub')?.textContent.includes('Smoke manual')"));
        const tagSearchRows = await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length");
        assert.equal(tagSearchRows, 1, "search should find a track through its personal tag");
        await cdp.evaluate("(() => {const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await cdp.evaluate("document.querySelector('[data-library-browse-mode=tags]').click()");
        await waitFor("Library personal tag groups",async()=>await cdp.evaluate("document.querySelector('#library_title').textContent.startsWith('Tags (')&&[...document.querySelectorAll('#library_content [data-library-group-open]')].some(card=>card.dataset.libraryGroupOpen==='Smoke manual')"));
        await captureScreenshot(cdp,"desktop-library-tags");
        await cdp.evaluate("[...document.querySelectorAll('#library_content [data-library-group-open]')].find(card=>card.dataset.libraryGroupOpen==='Smoke manual').click()");
        const taggedDetailExpression=`document.querySelector('#library_content tbody tr button[data-video=${JSON.stringify(taggedTrackId)}]')!==null`;
        await waitFor("personal tag track detail",async()=>await cdp.evaluate(taggedDetailExpression));
        await captureScreenshot(cdp,"desktop-library-tag-detail");
        await cdp.evaluate("document.querySelector('[data-library-browse-mode=tracks]').click()");
        await waitFor("all tracks restored after tag browse",async()=>await cdp.evaluate(`document.querySelector('#library_title').textContent.startsWith('Songs (')&&document.querySelectorAll('#library_content tbody tr').length===${Math.min(fixtureCount+2,200)}`));

        await cdp.evaluate(`(() => {const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===${JSON.stringify(taggedTrackId)});row.querySelector('button[data-action=more]').click()})()`);
        await waitFor("track metadata action", async () => await cdp.evaluate("!document.querySelector('#row_menu').hidden && document.querySelector('#row_menu [data-act=metadata]')"));
        await cdp.evaluate("document.querySelector('#row_menu [data-act=metadata]').click()");
        await waitFor("account metadata editor", async () => await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden"));
        await captureScreenshot(cdp,"desktop-track-metadata-editor");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(120);
        const metadataMobile=await cdp.evaluate("(()=>{const modal=document.querySelector('#song_metadata_modal').getBoundingClientRect();return {width:document.documentElement.scrollWidth,viewport:innerWidth,left:modal.left,right:modal.right,visible:!document.querySelector('#song_metadata_modal').hidden}})()");
        assert.equal(metadataMobile.visible,true);assert.ok(metadataMobile.width<=metadataMobile.viewport+1,`track metadata editor overflows mobile: ${JSON.stringify(metadataMobile)}`);assert.ok(metadataMobile.left>=0&&metadataMobile.right<=metadataMobile.viewport+1,`track metadata editor is clipped on mobile: ${JSON.stringify(metadataMobile)}`);
        await captureScreenshot(cdp,"mobile-track-metadata-editor");
        await cdp.evaluate("document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}))");
        await waitFor("Escape closes metadata editor", async () => await cdp.evaluate("document.querySelector('#song_metadata_modal').hidden"));
        await cdp.evaluate(`(() => {const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===${JSON.stringify(taggedTrackId)});row.querySelector('button[data-action=more]').click();document.querySelector('#row_menu [data-act=metadata]').click()})()`);
        await waitFor("metadata editor reopens after cancel", async () => await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden"));
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(120);
        await cdp.evaluate("(() => {document.querySelector('#song_metadata_title_input').value='Smoke Custom Metadata';document.querySelector('#song_metadata_artist_input').value='Smoke Personal Artist';document.querySelector('#song_metadata_album_input').value='Smoke Personal Album';document.querySelector('#song_metadata_save').click()})()");
        await waitFor("account metadata saved", async () => await cdp.evaluate("document.querySelector('#song_metadata_modal').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        let editedSong=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs[taggedTrackId];
        assert.equal(editedSong.title_override,"Smoke Custom Metadata");assert.equal(editedSong.artist_override,"Smoke Personal Artist");assert.equal(editedSong.album_override,"Smoke Personal Album");
        await cdp.evaluate(`(() => {const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===${JSON.stringify(taggedTrackId)});row.querySelector('button[data-action=more]').click();document.querySelector('#row_menu [data-act=metadata]').click()})()`);
        await waitFor("metadata reset editor", async () => await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden && document.querySelector('#song_metadata_album_input').value==='Smoke Personal Album'"));
        await cdp.evaluate("(() => {document.querySelector('#song_metadata_title_input').value='';document.querySelector('#song_metadata_artist_input').value='';document.querySelector('#song_metadata_album_input').value='';document.querySelector('#song_metadata_save').click()})()");
        await waitFor("album override reset", async () => await cdp.evaluate("document.querySelector('#song_metadata_modal').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        editedSong=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs[taggedTrackId];
        assert.equal(editedSong.title_override,null,"a blank title should clear the personal override and restore shared metadata");
        assert.equal(editedSong.artist_override,null,"a blank artist should clear the personal override and restore shared metadata");
        assert.equal(editedSong.album_override,null,"a blank album should clear the personal override and restore shared metadata");
        assert.equal(editedSong.title,taggedOriginal.title,"clearing manual edits should restore the shared track title before later workflows");

        await cdp.evaluate("document.querySelector('#sel_clear').click()");
        const bulkMetadataIds=await cdp.evaluate("[...document.querySelectorAll('#library_content tbody tr button[data-action=more]')].slice(0,3).map(button=>button.dataset.video)");
        assert.equal(bulkMetadataIds.length,3,"bulk metadata editor needs a small explicit synthetic selection");
        const bulkOriginal=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs;
        await cdp.evaluate(`(()=>{const ids=${JSON.stringify(bulkMetadataIds.slice(0,2))};for(const id of ids){const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-action=more]')?.dataset.video===id);row.querySelector('.rowcheck').click()}})()`);
        const selectedDebug=await cdp.evaluate("({hidden:document.querySelector('#selection_bar').hidden,count:document.querySelector('#sel_count').textContent,checked:[...document.querySelectorAll('#library_content tbody tr .rowcheck:checked')].length})");
        assert.deepEqual(selectedDebug,{hidden:false,count:"2",checked:2},`explicit row selection mismatch: ${JSON.stringify(selectedDebug)}`);
        await waitFor("two selected tracks for metadata",async()=>await cdp.evaluate("document.querySelector('#selection_bar').hidden===false&&document.querySelector('#sel_count').textContent==='2'"));
        await cdp.evaluate(`(()=>{const search=document.querySelector('#search');search.value=${JSON.stringify(bulkOriginal[bulkMetadataIds[0]].title)};search.dispatchEvent(new Event('input',{bubbles:true}))})()`);
        await sleep(250);
        const filteredSelection=await cdp.evaluate("({rows:document.querySelectorAll('#library_content tbody tr').length,hidden:document.querySelector('#selection_bar').hidden,count:document.querySelector('#sel_count').textContent,hiddenCount:document.querySelector('#sel_hidden_count').textContent,query:document.querySelector('#search').value})");
        assert.ok(filteredSelection.rows>0,`search should retain visible matches: ${JSON.stringify(filteredSelection)}`);
        assert.deepEqual({hidden:filteredSelection.hidden,count:filteredSelection.count,hiddenCount:filteredSelection.hiddenCount,query:filteredSelection.query},{hidden:false,count:"2",hiddenCount:"1 not shown by current filters",query:bulkOriginal[bulkMetadataIds[0]].title},`filtered Library selection state mismatch: ${JSON.stringify(filteredSelection)}`);
        await captureScreenshot(cdp,"desktop-library-hidden-selection");
        await cdp.evaluate("document.querySelector('#sel_edit_metadata').click()");
        await waitFor("bulk metadata editor",async()=>await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden&&document.querySelector('#song_metadata_bulk_help').hidden===false"));
        await captureScreenshot(cdp,"desktop-bulk-track-metadata-editor");
        assert.equal(await cdp.evaluate("['title','artist','album'].every(field=>!document.querySelector('#song_metadata_'+field+'_apply').checked&&document.querySelector('#song_metadata_'+field+'_input').disabled)"),true,"bulk editor should require explicit field selection");
        await cdp.evaluate("(()=>{const check=document.querySelector('#song_metadata_title_apply');check.checked=true;check.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#song_metadata_title_input').value='Bulk smoke title';document.querySelector('#song_metadata_save').click()})()");
        await waitFor("bulk metadata save",async()=>await cdp.evaluate("document.querySelector('#song_metadata_modal').hidden&&document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        let bulkSongs=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs;
        for(const id of bulkMetadataIds.slice(0,2))assert.equal(bulkSongs[id].title_override,"Bulk smoke title");
        assert.equal(bulkSongs[bulkMetadataIds[0]].artist_override,bulkOriginal[bulkMetadataIds[0]].artist_override,"unselected metadata fields should remain untouched");
        assert.equal(bulkSongs[bulkMetadataIds[2]].title_override,bulkOriginal[bulkMetadataIds[2]].title_override,"a track outside the explicit selection should remain untouched");
        await cdp.evaluate("document.querySelector('#sel_edit_metadata').click()");
        await waitFor("bulk metadata reset editor",async()=>await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden&&document.querySelector('#song_metadata_title_apply')"));
        await cdp.evaluate("(()=>{const check=document.querySelector('#song_metadata_title_apply');check.checked=true;check.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#song_metadata_title_input').value='';document.querySelector('#song_metadata_save').click()})()");
        await waitFor("bulk title override reset",async()=>await cdp.evaluate("document.querySelector('#song_metadata_modal').hidden&&document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        bulkSongs=(await (await fetch(`${base}/api/library`,{headers:{cookie}})).json()).songs;
        for(const id of bulkMetadataIds.slice(0,2)){assert.equal(bulkSongs[id].title_override,null);assert.equal(bulkSongs[id].title,bulkOriginal[id].title);}
        await cdp.evaluate("document.querySelector('#sel_clear').click()");
        await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        const allLibrarySongs=Object.values(bulkOriginal);
        const uniqueSearchTitle=allLibrarySongs.map(song=>String(song.title||"")).find(title=>title&&allLibrarySongs.filter(song=>["title","artist","album"].some(field=>String(song[field]||"").toLocaleLowerCase().includes(title.toLocaleLowerCase()))).length===1);
        assert.ok(uniqueSearchTitle,"Select all matching test requires a unique synthetic title");
        await cdp.evaluate(`(()=>{const search=document.querySelector('#search');search.value=${JSON.stringify(uniqueSearchTitle)};search.dispatchEvent(new Event('input',{bubbles:true}))})()`);
        await waitFor("single matching Library result",async()=>await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length===1"));
        await cdp.evaluate("document.querySelector('#library_select_all').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#sel_count').textContent"),"1","Select all matching should select the complete filtered result set");
        await cdp.evaluate("document.querySelector('#sel_clear').click();(()=>{const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");

        await cdp.evaluate("document.querySelector('#nav_playlists').click()");
        await waitFor("playlist overview", async () => await cdp.evaluate("!document.querySelector('#view_playlists').hidden && document.querySelectorAll('#playlist_list .list-row').length >= 2"));
        const playlistPageFrame=await cdp.evaluate("({active:[...document.querySelectorAll('.rail-nav .rail-item.active')].map(item=>item.id),listTitle:document.querySelector('#view_playlists .split-left .panel-title')?.textContent.trim(),newVisible:document.querySelector('#btn_new_playlist').getClientRects().length>0})");
        assert.deepEqual(playlistPageFrame.active,["nav_playlists"],"Playlists should be the only active core navigation destination");
        assert.equal(playlistPageFrame.listTitle,"Your collections","the overview should use the reference collection heading without repeating its shared page title");
        assert.equal(playlistPageFrame.newVisible,true,"New playlist should share the page header action slot");
        const playlistOverviewLayout=await cdp.evaluate("(()=>({mode:document.querySelector('#view_playlists .split').classList.contains('playlist-overview-mode'),rightDisplay:getComputedStyle(document.querySelector('#view_playlists .split-right')).display,width:document.querySelector('#playlist_list').getBoundingClientRect().width,viewport:innerWidth}))()");
        assert.equal(playlistOverviewLayout.mode,true,"playlist overview should occupy the full central workspace until a playlist is selected");
        assert.equal(playlistOverviewLayout.rightDisplay,"none","overview should not leave a blank playlist-detail pane");
        await cdp.evaluate("document.querySelector('#playlist_overview_options summary').click()");
        await waitFor("playlist overview filter disclosure",async()=>await cdp.evaluate("document.querySelector('#playlist_overview_options').open&&getComputedStyle(document.querySelector('#playlist_overview_filter_tools')).display!=='none'"));
        await cdp.evaluate("document.querySelector('#playlist_overview_options').open=false");
        const playlistRows = await cdp.evaluate(`Array.from(document.querySelectorAll('#playlist_list .list-row')).map(row=>row.dataset.playlistId)`);
        assert.ok(playlistRows.length >= 2, "manual and smart playlists should both render");
        await cdp.evaluate("document.querySelector('#playlist_type_chips [data-playlist-filter=smart]').click()");
        await waitFor("smart-only playlist filter", async () => await cdp.evaluate("document.querySelector('#playlist_type_chips [data-playlist-filter=smart]').getAttribute('aria-pressed')==='true' && [...document.querySelectorAll('#playlist_list .li-sub')].every(item=>item.textContent.startsWith('Smart'))"));
        assert.ok(await cdp.evaluate("document.querySelectorAll('#playlist_list .list-row').length>0"),"smart filter should keep matching playlists");
        await cdp.evaluate("document.querySelector('#playlist_type_chips [data-playlist-filter=all]').click()");
        await cdp.evaluate("document.querySelector('#playlist_view_toggle').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#playlist_list').dataset.view==='grid' && document.querySelector('#playlist_view_toggle').getAttribute('aria-pressed')==='true'"),true,"grid view should toggle accessibly");
        await waitFor("playlist overview filter disclosure closes",async()=>await cdp.evaluate("!document.querySelector('#playlist_overview_options').open&&getComputedStyle(document.querySelector('#playlist_overview_filter_tools')).display==='none'"));
        const playlistGridVisual=await cdp.evaluate("(()=>{const grid=document.querySelector('#playlist_list'),cards=[...grid.querySelectorAll('.list-row')],first=cards[0];return {columns:getComputedStyle(grid).gridTemplateColumns.split(' ').length,width:grid.getBoundingClientRect().width,firstTileWidth:first?.getBoundingClientRect().width,artWidth:first?.querySelector('.collection-tile-art')?.getBoundingClientRect().width,artHeight:first?.querySelector('.collection-tile-art')?.getBoundingClientRect().height,quickFilterHidden:getComputedStyle(document.querySelector('#playlist_overview_filter_tools')).display==='none'}})()");
        assert.equal(playlistGridVisual.columns,3,`reference-width desktop workspace should show three large playlist tiles across: ${JSON.stringify(playlistGridVisual)}`);
        assert.ok(playlistGridVisual.artWidth>=200&&playlistGridVisual.artHeight>=100,`playlist tiles should use the shared artwork/fallback surface: ${JSON.stringify(playlistGridVisual)}`);
        assert.equal(playlistGridVisual.quickFilterHidden,true,"playlist search and secondary controls should stay in the on-demand Filter menu");
        const playlistViewKey = `sp_playlist_view:${apiLibrary.context.user_id}`;
        assert.equal(await cdp.evaluate(`localStorage.getItem(${JSON.stringify(playlistViewKey)})`),"grid","playlist view preference should persist per account");
        await captureScreenshot(cdp,"desktop-playlists-grid");
        await auditVisibleControlNames(cdp,"#shell");
        await auditKeyboardFocus(cdp,"Playlists");
        await cdp.evaluate("document.querySelector('#playlist_view_toggle').click()");
        await waitFor("playlist overview confirmation toast dismissal", async () => await cdp.evaluate("document.querySelector('#toast').hidden"), 5000);
        await captureScreenshot(cdp, "desktop-playlists");

        await cdp.evaluate("document.querySelector('#btn_new_smart_playlist').click()");
        await waitFor("smart playlist rule editor", async () => await cdp.evaluate("!document.querySelector('#smart_modal').hidden && document.querySelector('#smart_rules .smart-rule-group')"));
        const smartTemplateContract=await cdp.evaluate("(()=>{const choice=document.querySelector('#smart_template_choice'),apply=document.querySelector('#smart_template_apply'),rows=[];for(const id of ['forgotten_favorites','never_played','frequently_played']){choice.value=id;choice.dispatchEvent(new Event('change',{bubbles:true}));apply.click();const conditions=[...document.querySelectorAll('#smart_rules .smart-rule-condition')].map(row=>({field:row.querySelector('.smart-rule-field').value,operator:row.querySelector('.smart-rule-operator').value,value:row.querySelector('.smart-rule-value').value}));rows.push({id,name:document.querySelector('#smart_name').value,conditions,sort:document.querySelector('#smart_sort').value,direction:document.querySelector('#smart_direction').value,limit:document.querySelector('#smart_limit').value})}return rows})()");
        assert.deepEqual(smartTemplateContract,[
            {id:"forgotten_favorites",name:"Forgotten favorites",conditions:[{field:"favorite",operator:"eq",value:"true"},{field:"last_played_at",operator:"older_than_days",value:"30"}],sort:"last_played_at",direction:"asc",limit:"500"},
            {id:"never_played",name:"Never played",conditions:[{field:"play_count",operator:"eq",value:"0"}],sort:"title",direction:"asc",limit:"500"},
            {id:"frequently_played",name:"Frequently played",conditions:[{field:"play_count",operator:"gte",value:"10"}],sort:"play_count",direction:"desc",limit:"100"},
        ],"smart playlist starter templates should create editable real rules and independent sort/limit values");
        const smartEditorFieldContract=await cdp.evaluate("(()=>{const row=document.querySelector('#smart_rules .smart-rule-condition');const field=row.querySelector('.smart-rule-field');const operator=row.querySelector('.smart-rule-operator');return [...field.options].map(option=>{field.value=option.value;field.dispatchEvent(new Event('change',{bubbles:true}));return [field.value,[...operator.options].map(item=>item.value)]})})()");
        assert.deepEqual(smartEditorFieldContract,[
            ["title",["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"]],
            ["artist",["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"]],
            ["album",["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"]],
            ["genre",["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"]],
            ["custom_tags",["contains","not_contains","eq","neq"]],
            ["duration_seconds",["eq","neq","gt","gte","lt","lte"]],
            ["added_at",["eq","neq","gt","gte","lt","lte","older_than_days","contains","not_contains","in","not_in"]],
            ["play_count",["eq","neq","gt","gte","lt","lte"]],
            ["skip_count",["eq","neq","gt","gte","lt","lte"]],
            ["last_played_at",["eq","neq","gt","gte","lt","lte","older_than_days","contains","not_contains","in","not_in"]],
            ["favorite",["eq","neq"]],
            ["playlist_ids",["contains","not_contains","eq","neq"]],
        ],"the rendered editor must retain all supported fields and field-specific comparisons");
        await cdp.evaluate("(()=>{document.querySelector('#smart_name').value='Chrome nested';const root=document.querySelector('#smart_rules .smart-rule-group');root.querySelector('.smart-rule-condition button').click();[...root.querySelectorAll('.smart-rule-group-controls button')].find(button=>button.textContent.trim()==='Add group').click();const groups=document.querySelectorAll('#smart_rules .smart-rule-group');const nested=groups[1];nested.querySelector('.smart-rule-logic').value='or';nested.querySelector('.smart-rule-logic').dispatchEvent(new Event('change',{bubbles:true}));const add=[...nested.querySelectorAll('.smart-rule-group-controls button')].find(button=>button.textContent.trim()==='Add condition');add.click();add.click();const rows=nested.querySelectorAll('.smart-rule-condition');rows[0].querySelector('.smart-rule-field').value='title';rows[0].querySelector('.smart-rule-field').dispatchEvent(new Event('change',{bubbles:true}));rows[0].querySelector('.smart-rule-value').value='Browser Fixture 02';rows[1].querySelector('.smart-rule-field').value='album';rows[1].querySelector('.smart-rule-field').dispatchEvent(new Event('change',{bubbles:true}));rows[1].querySelector('.smart-rule-value').value='never-match-smoke'})()");
        await captureScreenshot(cdp,"desktop-smart-rule-editor");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(150);
        const mobileSmartRuleEditor=await cdp.evaluate("({width:document.body.scrollWidth,viewport:innerWidth,dialogWidth:document.querySelector('#smart_modal').getBoundingClientRect().width,groups:document.querySelectorAll('#smart_rules .smart-rule-group').length})");
        assert.ok(mobileSmartRuleEditor.width<=mobileSmartRuleEditor.viewport+1,`mobile smart-rule editor overflows horizontally: ${JSON.stringify(mobileSmartRuleEditor)}`);
        await captureScreenshot(cdp,"mobile-smart-rule-editor");
        const mobileSmartRuleActions=await cdp.evaluate("(()=>{const dialog=document.querySelector('#smart_modal');dialog.scrollTop=dialog.scrollHeight;const button=document.querySelector('#smart_modal_save').getBoundingClientRect();return {scrollHeight:dialog.scrollHeight,clientHeight:dialog.clientHeight,top:button.top,bottom:button.bottom,viewport:innerHeight}})()");
        assert.ok(mobileSmartRuleActions.scrollHeight>mobileSmartRuleActions.clientHeight,"long smart-rule dialogs should use an internal scroll area");
        assert.ok(mobileSmartRuleActions.top>=0&&mobileSmartRuleActions.bottom<=mobileSmartRuleActions.viewport,`smart-rule save action must be fully reachable by scrolling: ${JSON.stringify(mobileSmartRuleActions)}`);
        await captureScreenshot(cdp,"mobile-smart-rule-editor-actions");
        await cdp.evaluate("document.querySelector('#smart_modal').scrollTop=0");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(150);
        await cdp.evaluate("document.querySelector('#smart_preview').click()");
        try {
            await waitFor("smart playlist rule preview", async () => await cdp.evaluate("!document.querySelector('#smart_preview_result').hidden && /\\btracks? match(?:es)?\\b/.test(document.querySelector('#smart_preview_result').textContent)"));
        } catch (error) {
            const state = await cdp.evaluate("({visible:!document.querySelector('#smart_preview_result').hidden,result:document.querySelector('#smart_preview_result').textContent,groups:[...document.querySelectorAll('#smart_rules .smart-rule-group')].map(group=>({logic:group.querySelector('.smart-rule-logic').value,conditions:[...group.querySelectorAll('.smart-rule-condition')].map(row=>({field:row.querySelector('.smart-rule-field').value,operator:row.querySelector('.smart-rule-operator').value,value:row.querySelector('.smart-rule-value').value}))}))})");
            throw new Error(`${error.message}; rule editor state: ${JSON.stringify(state)}`);
        }
        await cdp.evaluate("document.querySelector('#smart_modal_save').click()");
        await waitFor("new nested smart playlist saved", async () => await cdp.evaluate("document.querySelector('#smart_modal').hidden && [...document.querySelectorAll('#playlist_list .list-row')].some(row=>row.innerText.includes('Chrome nested'))"));
        let nestedSmartList = await (await fetch(`${base}/api/smart-playlists`, { headers: { cookie } })).json();
        let nestedSmart = nestedSmartList.find(playlist => playlist.name === "Chrome nested");
        assert.ok(nestedSmart, "the nested smart playlist should persist");
        assert.equal(nestedSmart.rules.rules[0].logic, "or", "the saved child group should retain OR logic");
        assert.equal(nestedSmart.rules.rules[0].rules.length, 2, "both nested conditions should persist");
        await cdp.evaluate("(()=>{const row=[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Chrome nested'));row?.querySelector('.list-item')?.click()})()");
        await waitFor("nested smart playlist selection", async () => await cdp.evaluate("document.querySelector('#playlist_title')?.textContent.trim()==='Chrome nested' && !document.querySelector('#btn_edit_smart_playlist').hidden"));
        await cdp.evaluate("document.querySelector('#btn_edit_smart_playlist').click()");
        await waitFor("nested smart playlist reopened", async () => await cdp.evaluate("!document.querySelector('#smart_modal').hidden && document.querySelectorAll('#smart_rules .smart-rule-group').length===2"));
        const reopenedNestedRules = await cdp.evaluate("({logic:document.querySelectorAll('#smart_rules .smart-rule-logic')[1].value,conditions:document.querySelectorAll('#smart_rules .smart-rule-group')[1].querySelectorAll('.smart-rule-condition').length,firstValue:document.querySelectorAll('#smart_rules .smart-rule-group')[1].querySelector('.smart-rule-value').value})");
        assert.equal(reopenedNestedRules.logic, "or");
        assert.equal(reopenedNestedRules.conditions, 2);
        assert.equal(reopenedNestedRules.firstValue, "Browser Fixture 02");
        await cdp.evaluate("(()=>{const value=document.querySelectorAll('#smart_rules .smart-rule-group')[1].querySelectorAll('.smart-rule-condition')[1].querySelector('.smart-rule-value');value.value='changed-after-reopen';document.querySelector('#smart_modal_save').click()})()");
        await waitFor("nested rule edit saved", async () => await cdp.evaluate("document.querySelector('#smart_modal').hidden"));
        nestedSmartList = await (await fetch(`${base}/api/smart-playlists`, { headers: { cookie } })).json();
        nestedSmart = nestedSmartList.find(playlist => playlist.name === "Chrome nested");
        assert.equal(nestedSmart.rules.rules[0].rules[1].value, "changed-after-reopen", "editing a reopened nested rule should save without flattening its group");

        await cdp.evaluate(`document.querySelector('#playlist_list [data-playlist-id="${smartInfo.id}"] .pin-btn').click()`);
        await waitFor("pinned smart playlist shortcut", async () => await cdp.evaluate(`document.querySelector('#pinned_shortcuts')?.innerText.includes('Smoke smart')`));
        const shortcut = await cdp.evaluate(`document.querySelector('#pinned_shortcuts')?.innerText.includes('Smoke smart')`);
        assert.equal(shortcut, true, "pinned smart playlist should appear in navigation shortcuts");

        await cdp.evaluate(`document.querySelector('#playlist_list [data-playlist-id="${smartInfo.id}"] .list-item').click()`);
        await waitFor("selected smart playlist", async () => await cdp.evaluate("document.querySelector('#playlist_title')?.textContent.trim()==='Smoke smart'"));
        await cdp.evaluate("document.querySelector('#btn_convert_smart_playlist').click()");
        await waitFor("manual-copy naming dialog", async () => await cdp.evaluate("!document.querySelector('#modal').hidden"));
        await cdp.evaluate(`(() => {const field=document.querySelector('#modal_name');field.value='Browser named copy';document.querySelector('#modal_save').click()})()`);
        await waitFor("named manual playlist builder", async () => await cdp.evaluate(`!document.querySelector('#playlist_builder').hidden && document.querySelector('#playlist_title')?.textContent.trim()==='Browser named copy' && document.querySelectorAll('#builder_current .builder-current-row').length===${Math.min(fixtureCount + 2,500)} && !document.querySelector('#playlist_builder_close').disabled`));
        const builder = await cdp.evaluate("({title:document.querySelector('#playlist_title').textContent.trim(), tracks:document.querySelectorAll('#builder_current .builder-current-row').length, unknownArtists:[...document.querySelectorAll('#builder_available .builder-track-row')].filter(row=>row.textContent.includes('Unknown artist')).length})");
        assert.equal(builder.title, "Browser named copy");
        assert.equal(builder.tracks, Math.min(fixtureCount + 2,500), "smart-to-manual conversion should honor the configured 500-track limit");
        if (fixtureCount>12) assert.equal(builder.unknownArtists,0,"realistic synthetic tracks should remain identifiable in the playlist builder");
        await waitFor("playlist builder confirmation toast dismissal", async () => await cdp.evaluate("document.querySelector('#toast').hidden"), 5000);
        await captureScreenshot(cdp, "desktop-playlist-builder");
        await cdp.evaluate("document.querySelector('#playlist_builder_close').click()");

        // Exercise the regular manual playlist builder against the live rendered
        // page and isolated API, not only the smart-playlist conversion snapshot.
        await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Smoke manual'));row?.querySelector('.list-item')?.click()})()`);
        await waitFor("empty manual playlist selection", async () => await cdp.evaluate("document.querySelector('#playlist_title')?.textContent.trim()==='Smoke manual' && document.querySelector('#btn_build_playlist')"));
        const manualPlaylistId = await cdp.evaluate("[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Smoke manual'))?.dataset.playlistId");
        assert.ok(manualPlaylistId, "the manual playlist should have a stable ID in the overview");
        await cdp.evaluate("document.querySelector('#btn_build_playlist').click()");
        try {
            await waitFor("manual playlist builder load", async () => await cdp.evaluate(`!document.querySelector('#playlist_builder').hidden && document.querySelectorAll('#builder_available .builder-track-row').length===${fixtureCount + 2} && document.querySelectorAll('#builder_current .builder-current-row').length===0 && !document.querySelector('#builder_select_available').disabled`));
        } catch (error) {
            const state = await cdp.evaluate("({title:document.querySelector('#playlist_builder_title').textContent,status:document.querySelector('#builder_status').textContent,available:document.querySelectorAll('#builder_available .builder-track-row').length,current:document.querySelectorAll('#builder_current .builder-current-row').length,availableLabel:document.querySelector('#builder_available_count').textContent,selectDisabled:document.querySelector('#builder_select_available').disabled,addDisabled:document.querySelector('#builder_add_selected').disabled})");
            throw new Error(`${error.message}; manual builder load state: ${JSON.stringify(state)}`);
        }
        await cdp.evaluate("(()=>{const search=document.querySelector('#builder_search');search.value='Browser Fixture 01';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        try {
            await waitFor("builder search result", async () => await cdp.evaluate("document.querySelectorAll('#builder_available .builder-track-row').length===2"));
        } catch (error) {
            const state = await cdp.evaluate("({title:document.querySelector('#playlist_builder_title').textContent,query:document.querySelector('#builder_search').value,status:document.querySelector('#builder_status').textContent,disabled:document.querySelector('#builder_add_selected').disabled,count:document.querySelectorAll('#builder_available .builder-track-row').length,current:document.querySelector('#builder_playlist_summary').textContent,items:[...document.querySelectorAll('#builder_available .builder-track-row')].slice(0,3).map(row=>row.innerText)})");
            throw new Error(`${error.message}; builder state: ${JSON.stringify(state)}`);
        }
        const searchedBuilderRows = await cdp.evaluate("document.querySelectorAll('#builder_available .builder-track-row').length");
        assert.equal(searchedBuilderRows, 2, "builder text search should return both distinct same-name synthetic recordings");
        await cdp.evaluate("(()=>{const search=document.querySelector('#builder_search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("builder search reset", async () => await cdp.evaluate(`document.querySelectorAll('#builder_available .builder-track-row').length===${fixtureCount + 2}`));
        await cdp.evaluate("(()=>{let boxes=[...document.querySelectorAll('#builder_available input[data-builder-select]')];boxes[0].checked=true;boxes[0].dispatchEvent(new Event('change',{bubbles:true}));boxes=[...document.querySelectorAll('#builder_available input[data-builder-select]')];boxes[1].checked=true;boxes[1].dispatchEvent(new Event('change',{bubbles:true}))})()");
        await cdp.evaluate("document.querySelector('#builder_add_selected').click()");
        try {
            await waitFor("tracks added to manual playlist", async () => await cdp.evaluate("document.querySelectorAll('#builder_current .builder-current-row').length===2 && document.querySelector('#builder_status').textContent.includes('2 tracks added')"));
        } catch (error) {
            const state = await cdp.evaluate("({status:document.querySelector('#builder_status').textContent,current:document.querySelectorAll('#builder_current .builder-current-row').length,available:document.querySelectorAll('#builder_available input[data-builder-select]').length,selected:document.querySelectorAll('#builder_available input[data-builder-select]:checked').length,locked:document.querySelector('#builder_add_selected').disabled})");
            throw new Error(`${error.message}; manual builder state: ${JSON.stringify(state)}`);
        }
        let manualBuilderState = await cdp.evaluate("({tracks:[...document.querySelectorAll('#builder_current .builder-current-row')].map(row=>row.querySelector('[data-builder-remove]').dataset.builderRemove),summary:document.querySelector('#builder_playlist_summary').textContent.trim()})");
        assert.equal(manualBuilderState.tracks.length, 2);
        const playlistBeforeReorder = manualBuilderState.tracks.slice();
        await cdp.evaluate("document.querySelector('#builder_current .builder-current-row:nth-child(2) [data-builder-move=up]').click()");
        await waitFor("manual playlist reorder", async () => await cdp.evaluate("document.querySelector('#builder_status').textContent.includes('Playlist order saved.')"));
        manualBuilderState = await cdp.evaluate("[...document.querySelectorAll('#builder_current .builder-current-row')].map(row=>row.querySelector('[data-builder-remove]').dataset.builderRemove)");
        assert.deepEqual(manualBuilderState, playlistBeforeReorder.slice().reverse(), "reorder control should persist the requested track order");
        await cdp.evaluate("(()=>{const first=document.querySelector('#builder_current input[data-builder-right-select]');first.checked=true;first.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#builder_remove_selected').click()})()");
        await waitFor("selected playlist track removal", async () => await cdp.evaluate("document.querySelectorAll('#builder_current .builder-current-row').length===1 && document.querySelector('#builder_status').textContent.includes('1 track removed')"));
        const savedManualPlaylist = await (await fetch(`${base}/api/playlist/local/${encodeURIComponent(manualPlaylistId)}`, { headers: { cookie } })).json();
        assert.equal(savedManualPlaylist.tracks.length, 1, "the UI removal should leave exactly one saved track in the server playlist");
        assert.deepEqual(savedManualPlaylist.tracks.map(track => track.video_id), manualBuilderState.slice(1), "the server should retain the track that was not selected for removal");
        await cdp.evaluate("document.querySelector('#playlist_builder_done').click()");

        const expectedActivity30d = await (await fetch(`${base}/api/stats/activity?period=30d`, { headers: { cookie } })).json();
        const expectedActivity12m = await (await fetch(`${base}/api/stats/activity?period=12m`, { headers: { cookie } })).json();
        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await waitFor("Statistics activity", async () => await cdp.evaluate("!document.querySelector('#view_stats').hidden && !!document.querySelector('#stat_chart_detail')"));
        await cdp.evaluate("(()=>{const metric=document.querySelector('#stat_metric');metric.value='plays';metric.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("play-count rankings refresh", async () => await cdp.evaluate(`document.querySelector('#stat_metric').value==='plays' && document.querySelectorAll('#stat_top_songs .stat-row').length===${expectedActivity30d.top_tracks.plays.length} && document.querySelector('#stat_total_plays').textContent.trim()===${JSON.stringify(String(expectedActivity30d.totals.plays))}`));
        const stats30d = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(),period:document.querySelector('#stat_period').value,status:document.querySelector('#stat_activity_status').textContent.trim(),plays:document.querySelector('#stat_total_plays').textContent.trim(),tracks:document.querySelectorAll('#stat_top_songs .stat-row').length,bars:document.querySelectorAll('#stat_daily_listening .stat-chart-bar').length,overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(stats30d.title, "Statistics");
        assert.equal(stats30d.period, "30d");
        assert.equal(stats30d.plays, String(expectedActivity30d.totals.plays), "the period summary should match the authenticated API activity");
        assert.equal(stats30d.tracks, expectedActivity30d.top_tracks.plays.length, "the rendered rankings should match the authenticated API activity");
        assert.equal(stats30d.bars, 30, "the daily trend should render the complete date window");
        assert.ok(stats30d.overflow <= 1, `Statistics page overflows horizontally: ${JSON.stringify(stats30d)}`);
        const statsLayout = await cdp.evaluate(`(()=>{const box=selector=>{const r=document.querySelector(selector).getBoundingClientRect();return {top:r.top,bottom:r.bottom,height:r.height}};return {activity:box('.stat-activity'),metrics:box('.activity-grid'),explanation:box('.stat-explanation'),trend:box('#stat_daily_listening')}})()`);
        assert.ok(statsLayout.metrics.top>=statsLayout.activity.top&&statsLayout.metrics.bottom<=statsLayout.activity.bottom,`Statistics metric cards escaped their activity panel: ${JSON.stringify(statsLayout)}`);
        assert.ok(statsLayout.explanation.bottom<=statsLayout.activity.bottom+1,`Statistics explanation is clipped: ${JSON.stringify(statsLayout)}`);
        await captureScreenshot(cdp, "desktop-statistics-30d");
        await auditVisibleControlNames(cdp,"#shell");
        await auditKeyboardFocus(cdp,"Statistics");
        await cdp.evaluate("(() => {const period=document.querySelector('#stat_period');period.value='12m';period.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("monthly statistics refresh", async () => await cdp.evaluate(`document.querySelector('#stat_period').value==='12m' && document.querySelector('#stat_trend_title').textContent.includes('last 12 months') && document.querySelector('#stat_chart_detail') && document.querySelector('#stat_total_plays').textContent.trim()===${JSON.stringify(String(expectedActivity12m.totals.plays))}`));
        await cdp.evaluate("(() => {const metric=document.querySelector('#stat_metric');metric.value='plays';metric.dispatchEvent(new Event('change',{bubbles:true}))})()");
        const stats12m = await cdp.evaluate(`(() => ({period:document.querySelector('#stat_period').value,title:document.querySelector('#stat_trend_title').textContent.trim(),metric:document.querySelector('#stat_metric').value,bars:document.querySelectorAll('#stat_daily_listening .stat-chart-bar').length,overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(stats12m.period, "12m");
        assert.equal(stats12m.metric, "plays");
        assert.equal(stats12m.bars, 12, "the monthly trend should render twelve calendar months");
        assert.ok(stats12m.overflow <= 1, `monthly Statistics page overflows horizontally: ${JSON.stringify(stats12m)}`);
        await captureScreenshot(cdp, "desktop-statistics-12m");

        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library before natural transition", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("first synthetic track playback", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio').readyState>=2"));
        const naturalStart = await cdp.evaluate("document.querySelector('#np_title').textContent.trim()");
        await waitFor("natural online track transition", async () => await cdp.evaluate(`!document.querySelector('#audio').paused && document.querySelector('#np_title').textContent.trim()!==${JSON.stringify(naturalStart)} && document.querySelector('#audio').readyState>=2`), 15000);
        const naturalTransition = await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,readyState:document.querySelector('#audio').readyState})");
        const queueDrag = await cdp.evaluate(`(()=>{const list=document.querySelector('#queue_list'),rows=[...list.querySelectorAll('.queue-item')],active=rows.findIndex(row=>row.classList.contains('active')),source=rows[active+2],target=rows[active+1];if(!source||!target)return {error:'not enough upcoming tracks',count:rows.length,active};const before=rows.map(row=>row.dataset.vid),activeId=rows[active].dataset.vid,transfer=new DataTransfer();source.dispatchEvent(new DragEvent('dragstart',{bubbles:true,cancelable:true,dataTransfer:transfer}));target.dispatchEvent(new DragEvent('dragover',{bubbles:true,cancelable:true,dataTransfer:transfer}));target.dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:transfer}));source.dispatchEvent(new DragEvent('dragend',{bubbles:true,cancelable:true,dataTransfer:transfer}));const after=[...list.querySelectorAll('.queue-item')].map(row=>row.dataset.vid);return {active,activeId,before,after,activeDraggable:rows[active].draggable}})()`);
        assert.equal(queueDrag.error,undefined,`queue drag fixture: ${JSON.stringify(queueDrag)}`);
        assert.equal(queueDrag.after[queueDrag.active],queueDrag.activeId,"dragging upcoming tracks must not move the active track");
        const expectedQueue=queueDrag.before.slice();[expectedQueue[queueDrag.active+1],expectedQueue[queueDrag.active+2]]=[expectedQueue[queueDrag.active+2],expectedQueue[queueDrag.active+1]];
        assert.deepEqual(queueDrag.after,expectedQueue,"drop should reorder only the two upcoming tracks");
        assert.equal(queueDrag.activeDraggable,false,"the active track is not draggable");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("administrator Settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && document.querySelector('#account_identity')?.textContent.includes('browser-test') && document.querySelector('#account_devices')?.children.length>0 && !document.querySelector('#account_open_admin').hidden"));
        const adminSettings = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(),adminEntryVisible:!document.querySelector('#account_open_admin').hidden,adminControlsInAccount:!!document.querySelector('#settings_panel_account #create_user_form')}))()`);
        assert.equal(adminSettings.title, "Settings");
        assert.equal(adminSettings.adminEntryVisible, true, "administrators should have an entry to the separate server workspace");
        assert.equal(adminSettings.adminControlsInAccount, false, "server-wide administration must stay out of personal Account settings");
        await cdp.evaluate("document.querySelector('#profile_menu_button').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#profile_open_admin').hidden"),false,"the administrator profile menu should expose the separate server workspace");
        await cdp.evaluate("document.querySelector('#profile_open_admin').click()");
        await waitFor("administrator workspace", async () => await cdp.evaluate("!document.querySelector('#view_admin').hidden && document.querySelector('#server_status')?.textContent.trim().length>0 && document.querySelector('#account_users')?.children.length>0"));
        const adminWorkspace=await cdp.evaluate("(()=>({title:document.querySelector('#view_title').textContent.trim(),tabs:[...document.querySelectorAll('#view_admin [role=tab]')].map(tab=>tab.textContent.trim()),users:document.querySelector('#account_users').children.length,storage:document.querySelector('#server_storage_summary').textContent.includes('Managed music on server'),collectionOptions:document.querySelectorAll('#admin_share_collection_select option').length,overflow:document.documentElement.scrollWidth-innerWidth}))()");
        assert.equal(adminWorkspace.title,"Administration");
        assert.deepEqual(adminWorkspace.tabs,["Overview","Storage","Users","Sharing","Backups","Diagnostics"]);
        assert.ok(adminWorkspace.users>0);
        assert.equal(adminWorkspace.storage,true);
        assert.ok(adminWorkspace.collectionOptions>0);
        assert.ok(adminWorkspace.overflow<=1,`administrator workspace overflow: ${JSON.stringify(adminWorkspace)}`);
        await captureScreenshot(cdp,"desktop-admin-overview");
        await auditVisibleControlNames(cdp,"#shell");
        await auditKeyboardFocus(cdp,"Administration");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});await sleep(150);
        const mobileAdmin=await cdp.evaluate("(()=>({width:document.documentElement.scrollWidth,viewport:innerWidth,panelRight:document.querySelector('#admin_panel_overview').getBoundingClientRect().right,refreshRight:document.querySelector('#admin_refresh').getBoundingClientRect().right,tabs:[...document.querySelectorAll('#view_admin [role=tab]')].filter(tab=>tab.getBoundingClientRect().width>0).length,active:document.querySelector('#admin_panel_overview').hidden===false}))()");
        assert.ok(mobileAdmin.width<=mobileAdmin.viewport+1,`mobile admin workspace overflows: ${JSON.stringify(mobileAdmin)}`);
        assert.ok(mobileAdmin.panelRight<=mobileAdmin.viewport+1&&mobileAdmin.refreshRight<=mobileAdmin.viewport+1,`mobile administration controls are clipped: ${JSON.stringify(mobileAdmin)}`);
        assert.equal(mobileAdmin.tabs,6);assert.equal(mobileAdmin.active,true);
        await captureScreenshot(cdp,"mobile-admin-overview");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});await sleep(120);
        await cdp.evaluate("document.querySelector('#admin_tab_storage').click()");
        await waitFor("administrator Storage",async()=>await cdp.evaluate("!document.querySelector('#admin_panel_storage').hidden && document.querySelector('#server_storage_accounts').children.length>0"));
        await captureScreenshot(cdp,"desktop-admin-storage");
        await cdp.evaluate("document.querySelector('#admin_tab_users').click()");
        await waitFor("administrator Users",async()=>await cdp.evaluate("!document.querySelector('#admin_panel_users').hidden && !!document.querySelector('#create_user_form')"));
        await captureScreenshot(cdp,"desktop-admin-users");
        await cdp.evaluate("document.querySelector('#admin_tab_sharing').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#admin_share_submit').disabled"),true,"sharing should explain/disable itself until another active account exists");
        await captureScreenshot(cdp,"desktop-admin-sharing");
        await cdp.evaluate("document.querySelector('#admin_tab_backups').click()");
        await captureScreenshot(cdp,"desktop-admin-backups");
        await cdp.evaluate("document.querySelector('#admin_tab_diagnostics').click();document.querySelector('#admin_run_diagnostics').click()");
        await waitFor("administrator diagnostics",async()=>await cdp.evaluate("document.querySelectorAll('#admin_diagnostics_results .account-row').length===3 && [...document.querySelectorAll('#admin_diagnostics_results .account-row')].every(row=>row.textContent.includes('Available'))"));
        await captureScreenshot(cdp,"desktop-admin-diagnostics");
        await cdp.evaluate("document.querySelector('#admin_tab_storage').click()");
        await cdp.evaluate(`(()=>{document.querySelector('#server_storage_global_limit').value='128';document.querySelector('[data-storage-user-limit]').value='64';document.querySelector('#server_storage_save').click()})()`);
        await waitFor("administrator storage limits saved", async () => await cdp.evaluate("document.querySelector('#server_storage_status')?.textContent.includes('Storage limits saved') && document.querySelector('#server_storage_summary')?.textContent.includes('Managed music on server')"));
        const adminStorage = await cdp.evaluate(`(()=>({summary:document.querySelector('#server_storage_summary').textContent,globalLimit:document.querySelector('#server_storage_global_limit').value,accountRows:document.querySelectorAll('#server_storage_accounts [data-storage-user-limit]').length,accountLimit:document.querySelector('[data-storage-user-limit]')?.value}))()`);
        assert.match(adminStorage.summary,/deduplication/i);
        assert.equal(adminStorage.globalLimit,"128");
        assert.equal(adminStorage.accountRows,1);
        assert.equal(adminStorage.accountLimit,"64");
        await cdp.evaluate(`(()=>{document.querySelector('#admin_tab_users').click();const form=document.querySelector('#create_user_form');form.elements.namedItem('username').value='browser-created-user';form.elements.namedItem('password').value='temporary-password-123';form.elements.namedItem('confirm_password').value='temporary-password-123';form.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}))})()`);
        await waitFor("administrator creates a user",async()=>await cdp.evaluate("document.querySelector('#account_users').textContent.includes('browser-created-user')"));
        await cdp.evaluate("document.querySelector('#admin_tab_sharing').click()");
        assert.equal(await cdp.evaluate("[...document.querySelectorAll('#admin_share_user_select option')].some(option=>option.textContent==='browser-created-user')"),true,"new active accounts should become available sharing targets");
        assert.equal(await cdp.evaluate("document.querySelector('#admin_share_submit').disabled"),false);
        await cdp.evaluate("(()=>{const form=document.querySelector('#admin_share_collection_form');form.elements.namedItem('collection_id').value=[...form.elements.namedItem('collection_id').options].find(option=>option.textContent.includes('browser-test')).value;form.elements.namedItem('user_id').value=[...form.elements.namedItem('user_id').options].find(option=>option.textContent==='browser-created-user').value;form.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}))})()");
        await waitFor("administrator grants collection access",async()=>await cdp.evaluate("[...document.querySelectorAll('#admin_collection_members .account-group')].some(group=>group.textContent.includes('browser-test')&&[...group.querySelectorAll('.account-row')].some(row=>row.textContent.includes('browser-created-user')))"));
        await captureScreenshot(cdp,"desktop-admin-sharing-granted");
        await cdp.evaluate("document.querySelector('#nav_account').click();document.querySelector('#settings_category_connection').click()");
        await waitFor("Connection settings", async () => await cdp.evaluate("!document.querySelector('#settings_panel_connection').hidden && document.querySelector('#settings_connection_status').textContent==='Connected'"));
        const browserConnection = await cdp.evaluate(`(()=>({address:document.querySelector('#settings_connection_server').textContent,transport:document.querySelector('#settings_connection_transport').textContent,status:document.querySelector('#settings_connection_status').textContent,details:document.querySelector('#settings_connection_message').textContent,lastSuccess:document.querySelector('#settings_connection_last_success').textContent,overflow:document.documentElement.scrollWidth-innerWidth}))()`);
        assert.equal(browserConnection.address,new URL(base).origin,"Connection settings should show the exact current server origin without credentials");
        assert.equal(browserConnection.transport,"HTTP · not encrypted in transit","the local test server's actual transport should be disclosed accurately");
        assert.equal(browserConnection.status,"Connected");
        assert.match(browserConnection.details,/up to date/i);
        assert.match(browserConnection.lastSuccess,/Last refresh:/);
        assert.ok(browserConnection.overflow<=1,`Connection Settings overflow: ${JSON.stringify(browserConnection)}`);
        await captureScreenshot(cdp,"desktop-settings-connection");
        await cdp.evaluate("document.querySelector('#settings_connection_retry').click()");
        await waitFor("Connection settings retry",async()=>await cdp.evaluate("document.querySelector('#settings_connection_retry_status').textContent==='Connection refreshed.'"));
        await cdp.evaluate("document.querySelector('#settings_back').click();document.querySelector('#settings_category_appearance').click()");
        await waitFor("Appearance settings tab", async () => await cdp.evaluate("!document.querySelector('#settings_panel_appearance').hidden"));
        await cdp.evaluate("(()=>{const select=document.querySelector('#settings_density');select.value='compact';select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        const appearance = await cdp.evaluate(`(() => ({selected:document.querySelector('#settings_tab_appearance').getAttribute('aria-selected'),controls:document.querySelectorAll('#settings_panel_appearance button').length,density:document.body.dataset.density,preference:Object.keys(localStorage).find(key=>key.startsWith('sp_lite_density:')),overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(appearance.selected, "true");
        assert.equal(appearance.controls, 2);
        assert.equal(appearance.density, "compact", "density selection should update the rendered interface");
        assert.ok(appearance.preference?.startsWith("sp_lite_density:"), "density should persist under the signed-in account key");
        assert.ok(appearance.overflow <= 1, `Appearance settings overflow: ${JSON.stringify(appearance)}`);
        await captureScreenshot(cdp, "desktop-settings-appearance");
        await cdp.evaluate("document.querySelector('#settings_tab_playback').click()");
        await waitFor("smart shuffle settings", async () => await cdp.evaluate("!document.querySelector('#settings_panel_playback').hidden"));
        const smartShuffle = await cdp.evaluate(`(() => {const options=[...document.querySelectorAll('#settings_panel_playback fieldset.settings-smart-shuffle input[type=checkbox]')];options[1].checked=true;options[1].dispatchEvent(new Event('change',{bubbles:true}));let seed=17;const ordered=MusicShell.intelligentShuffle([{id:'a1',artist:'A'},{id:'a2',artist:'A'},{id:'b',artist:'B'},{id:'c',artist:'C'}],{avoidSameArtist:true},()=>((seed=seed*48271%2147483647)/2147483647));const key=Object.keys(localStorage).find(value=>value.startsWith('sp_smart_shuffle:'));return {controls:options.length,key,saved:localStorage.getItem(key),order:ordered.map(row=>row.artist)}})()`);
        assert.equal(smartShuffle.controls, 4, "browser Playback settings should expose all smart-shuffle options");
        assert.ok(smartShuffle.key?.startsWith("sp_smart_shuffle:"), "smart-shuffle settings should use an account-scoped key");
        assert.match(smartShuffle.saved, /"favorFavorites":true/);
        assert.equal(smartShuffle.order.some((artist,index)=>index>0&&artist.trim().toLowerCase()===smartShuffle.order[index-1].trim().toLowerCase()), false, "smart shuffle should space artists whenever a valid ordering exists");

        await cdp.evaluate("document.querySelector('#btn_open_audio_studio').click()");
        await waitFor("Audio Studio playback workspace",async()=>await cdp.evaluate("!document.querySelector('#inspector_view_audio').hidden&&document.querySelector('#inspector_tab_audio').getAttribute('aria-selected')==='true'"));
        const playbackBeforePanelSwitch=await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,position:document.querySelector('#audio').currentTime,queue:document.querySelectorAll('#queue_list .queue-item').length})");
        await captureScreenshot(cdp,"desktop-audio-studio");
        await cdp.evaluate("document.querySelector('#inspector_tab_queue').click();document.querySelector('#inspector_tab_now').click()");
        const playbackAfterPanelSwitch=await cdp.evaluate("(()=>{const key=Object.keys(localStorage).find(value=>value.startsWith('playback_panel_view:'));return {title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,position:document.querySelector('#audio').currentTime,queue:document.querySelectorAll('#queue_list .queue-item').length,view:localStorage.getItem(key)}})()");
        assert.equal(playbackAfterPanelSwitch.title,playbackBeforePanelSwitch.title,"switching playback panel views should keep the active track");
        assert.equal(playbackAfterPanelSwitch.paused,playbackBeforePanelSwitch.paused,"switching playback panel views should preserve play/pause state");
        assert.ok(playbackAfterPanelSwitch.position>=playbackBeforePanelSwitch.position,"switching playback panel views should not restart playback");
        assert.equal(playbackAfterPanelSwitch.queue,playbackBeforePanelSwitch.queue,"switching playback panel views should preserve the queue");
        assert.equal(playbackAfterPanelSwitch.view,"now","playback panel selection should persist for this account");
        await cdp.evaluate("document.querySelector('#inspector_tab_audio').click()");
        const browserEffectsSaved = await cdp.evaluate(`(()=>{const eq=document.querySelector('#settings_audio_eq_enabled'),bass=document.querySelector('#settings_audio_band_60'),normalization=document.querySelector('#settings_audio_normalization'),crossfade=document.querySelector('#settings_crossfade_seconds');eq.checked=true;eq.dispatchEvent(new Event('change',{bubbles:true}));bass.value='6';bass.dispatchEvent(new Event('input',{bubbles:true}));normalization.checked=true;normalization.dispatchEvent(new Event('change',{bubbles:true}));crossfade.value='1';crossfade.dispatchEvent(new Event('input',{bubbles:true}));const key=Object.keys(localStorage).find(value=>value.startsWith('browser_audio_settings:')),fadeKey=Object.keys(localStorage).find(value=>value.startsWith('browser_crossfade_seconds:'));return {key,settings:JSON.parse(localStorage.getItem(key)),fadeKey,fadeValue:localStorage.getItem(fadeKey),fadeLabel:document.querySelector('#settings_crossfade_value').textContent.trim()}})()`);
        assert.ok(browserEffectsSaved.key?.startsWith("browser_audio_settings:"), "browser audio preferences should be account-scoped");
        assert.deepEqual(browserEffectsSaved.settings, { equalizerEnabled: true, bands: [6, 0, 0, 0, 0], normalizationEnabled: true });
        assert.ok(browserEffectsSaved.fadeKey?.startsWith("browser_crossfade_seconds:"), "browser crossfade preference should be account-scoped");
        assert.equal(browserEffectsSaved.fadeValue, "1");
        assert.equal(browserEffectsSaved.fadeLabel, "1 sec");
        await cdp.evaluate("document.querySelector('#btn_play').click()");
        await waitFor("browser audio effects graph", async () => await cdp.evaluate("document.querySelector('#settings_audio_status').textContent.includes('ready for this browser') && !document.querySelector('#audio').paused"));
        const browserEffects = await cdp.evaluate("({status:document.querySelector('#settings_audio_status').textContent,paused:document.querySelector('#audio').paused,bass:document.querySelector('#settings_audio_band_60').value})");
        assert.equal(browserEffects.paused, false, "audio should continue through the effects graph");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library before crossfade transition", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        const crossfadeSourceTitle = await cdp.evaluate("document.querySelector('#np_title').textContent.trim()");
        await waitFor("configured streamed crossfade handoff", async () => await cdp.evaluate(`!document.querySelector('#audio').paused && document.querySelector('#audio').currentTime>0.35 && document.querySelector('#np_title').textContent.trim()!==${JSON.stringify(crossfadeSourceTitle)}`), 12000);
        const browserCrossfade = await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),incomingPosition:document.querySelector('#audio').currentTime,activeId:document.querySelector('#audio').id,standbyId:document.querySelector('#audio_standby').id,paused:document.querySelector('#audio').paused,volume:document.querySelector('#audio').volume})");
        assert.ok(browserCrossfade.title && browserCrossfade.title!==crossfadeSourceTitle, "crossfade should hand the queue to the next streamed item");
        assert.equal(browserCrossfade.activeId, "audio");
        assert.equal(browserCrossfade.standbyId, "audio_standby");
        assert.ok(browserCrossfade.incomingPosition > 0.35, `incoming track should already be playing during overlap: ${JSON.stringify(browserCrossfade)}`);
        assert.equal(browserCrossfade.paused, false);
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("stream preload before cancel test", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio_standby').readyState>=2"));
        await cdp.evaluate("{const audio=document.querySelector('#audio');audio.currentTime=Math.max(0,audio.duration-0.6)}");
        await waitFor("overlap before explicit pause", async () => await cdp.evaluate("!document.querySelector('#audio_standby').paused && document.querySelector('#audio').volume<0.21"));
        await cdp.evaluate("document.querySelector('#btn_play').click()");
        const pausedDuringFade = await cdp.evaluate("({activePaused:document.querySelector('#audio').paused,standbyPaused:document.querySelector('#audio_standby').paused,title:document.querySelector('#np_title').textContent.trim()})");
        assert.equal(pausedDuringFade.activePaused, true, "explicit pause should pause the outgoing player");
        assert.equal(pausedDuringFade.standbyPaused, true, "explicit pause should cancel and pause the preloaded player");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("stream preload before skip test", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio_standby').readyState>=2"));
        await cdp.evaluate("{const audio=document.querySelector('#audio');audio.currentTime=Math.max(0,audio.duration-0.6)}");
        await waitFor("overlap before explicit Next", async () => await cdp.evaluate("!document.querySelector('#audio_standby').paused && document.querySelector('#audio').volume<0.21"));
        const skipDuringFadeTitle = await cdp.evaluate("document.querySelector('#np_title').textContent.trim()");
        const explicitSkipStart = await cdp.evaluate("(()=>{document.querySelector('#btn_next').click();const audio=document.querySelector('#audio');return {title:document.querySelector('#np_title').textContent.trim(),position:audio.currentTime}})()");
        assert.ok(explicitSkipStart.position < 0.25, `manual Next should reset the selected track immediately: ${JSON.stringify(explicitSkipStart)}`);
        await waitFor("explicit Next cancels the in-progress fade", async () => await cdp.evaluate(`!document.querySelector('#audio').paused && document.querySelector('#np_title').textContent.trim()!==${JSON.stringify(skipDuringFadeTitle)}`));
        const skippedFade = await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),position:document.querySelector('#audio').currentTime,paused:document.querySelector('#audio').paused})");
        assert.notEqual(skippedFade.title, skipDuringFadeTitle, "Next should advance from the outgoing item");
        assert.equal(skippedFade.paused, false);
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("stream preload before queue edit test", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio_standby').readyState>=2"));
        await cdp.evaluate("{const audio=document.querySelector('#audio');audio.currentTime=Math.max(0,audio.duration-0.6)}");
        await waitFor("overlap before queue edit", async () => await cdp.evaluate("!document.querySelector('#audio_standby').paused && document.querySelector('#audio').volume<0.21"));
        const crossfadeQueueEdit = await cdp.evaluate(`(()=>{const list=document.querySelector('#queue_list'),rows=[...list.querySelectorAll('.queue-item')],active=rows.findIndex(row=>row.classList.contains('active')),source=rows[active+2],target=rows[active+1];if(!source||!target)return {error:'not enough upcoming tracks',count:rows.length,active};const activeId=rows[active].dataset.vid,transfer=new DataTransfer();source.dispatchEvent(new DragEvent('dragstart',{bubbles:true,cancelable:true,dataTransfer:transfer}));target.dispatchEvent(new DragEvent('dragover',{bubbles:true,cancelable:true,dataTransfer:transfer}));target.dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:transfer}));source.dispatchEvent(new DragEvent('dragend',{bubbles:true,cancelable:true,dataTransfer:transfer}));const updated=[...list.querySelectorAll('.queue-item')],next=updated[active+1];return {activeId,nextId:next?.dataset.vid,nextTitle:next?.querySelector('.qi-title')?.textContent.replace(/^\\d+\\.\\s*/,''),preloadedId:document.querySelector('#audio_standby').dataset.trackId,standbyPaused:document.querySelector('#audio_standby').paused,sourceId:source.dataset.vid,targetId:target.dataset.vid}})()`);
        assert.equal(crossfadeQueueEdit.error,undefined,`crossfade queue edit fixture: ${JSON.stringify(crossfadeQueueEdit)}`);
        assert.equal(crossfadeQueueEdit.nextId,crossfadeQueueEdit.preloadedId,"queue reorder during overlap should replace the stale preloaded successor");
        assert.equal(crossfadeQueueEdit.nextId,crossfadeQueueEdit.sourceId,"queue edit should move the dragged track into the next position");
        assert.equal(crossfadeQueueEdit.standbyPaused,true,"queue edits should cancel the old fade before preloading the new successor");
        await cdp.evaluate("document.querySelector('#btn_next').click()");
        await waitFor("Next follows the edited crossfade queue", async () => await cdp.evaluate(`document.querySelector('#np_title').textContent.trim()===${JSON.stringify(crossfadeQueueEdit.nextTitle)} && !document.querySelector('#audio').paused && document.querySelector('#audio').currentTime<1`));
        await cdp.evaluate("document.querySelector('#btn_stop').click()");

        const readerCreated = await fetch(`${base}/api/users`, {
            method: "POST", headers: { cookie, "content-type": "application/json", accept: "application/json" },
            body: JSON.stringify({ username: "browser-reader", password: "browser-reader-password", role: "user" }),
        });
        await requireStatus(readerCreated, 201, "regular test-account creation");
        const readerLogin = await fetch(`${base}/auth/login`, {
            method: "POST", headers: { "content-type": "application/json", accept: "application/json" },
            body: JSON.stringify({ username: "browser-reader", password: "browser-reader-password" }),
        });
        await requireStatus(readerLogin, 200, "regular test-account login");
        const readerCookie = (readerLogin.headers.getSetCookie?.() || []).find(value => value.startsWith("session="))?.split(";", 1)[0];
        assert.ok(readerCookie, "regular login should create a separate authenticated session");
        const readerTags = await (await fetch(`${base}/api/tags`, { headers: { cookie: readerCookie } })).json();
        assert.deepEqual(readerTags, [], "personal tags must not appear in another user's library");
        const readerHomePreferences=await(await fetch(`${base}/api/preferences`,{headers:{cookie:readerCookie}})).json();
        assert.deepEqual(readerHomePreferences.home_shortcuts,["section:favorites","section:recently_played","section:recently_added","section:frequently_played"],"Home shortcuts must be account scoped and use the approved four-section defaults for another user");
        await cdp.send("Network.setCookie", { name: "session", value: readerCookie.slice("session=".length), url: base, httpOnly: true, sameSite: "Lax" });
        await cdp.send("Page.navigate", { url: base });
        await waitFor("regular account session", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelector('#nav_account')"));
        assert.equal(await cdp.evaluate("document.querySelector('#song_sort').value"),"recent","Library sort must not leak between accounts");
        assert.equal(await cdp.evaluate("document.querySelector('#library_column_album').checked"),true,"Library columns must not leak between accounts");
        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("regular-user access settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && document.querySelector('#account_identity')?.textContent.includes('browser-reader') && document.querySelector('#account_devices')?.children.length>0 && document.querySelector('#account_open_admin').hidden"));
        const regularSettings = await cdp.evaluate(`(() => ({username:document.querySelector('#account_identity').textContent.trim(),adminEntryHidden:document.querySelector('#account_open_admin').hidden,adminViewHidden:document.querySelector('#view_admin').hidden,adminUsers:document.querySelector('#account_users').textContent,ownStorageVisible:!!document.querySelector('#account_storage_usage')?.textContent.trim(),adminStorageRows:document.querySelectorAll('#server_storage_accounts [data-storage-user-limit]').length}))()`);
        assert.equal(regularSettings.adminEntryHidden, true, "regular users must not see the admin workspace entry");
        assert.equal(regularSettings.adminViewHidden, true, "regular users must not see the admin workspace");
        assert.equal(regularSettings.adminUsers,"","regular sessions must not retain server account details");
        await cdp.evaluate("document.querySelector('#account_open_admin').click()");
        assert.equal(await cdp.evaluate("document.querySelector('#view_account').hidden===false && document.querySelector('#view_admin').hidden"),true,"client-side admin entry must also reject regular accounts");
        assert.equal(regularSettings.ownStorageVisible,true,"regular users should see their own storage allowance");
        assert.equal(regularSettings.adminStorageRows,0,"regular sessions must not retain other accounts' quota details");
        assert.equal(await cdp.evaluate("document.querySelector('#profile_open_admin').hidden"),true,"regular profile menus must not expose server administration");
        await cdp.evaluate("document.querySelector('#nav_home').click()");
        await waitFor("empty-account Home onboarding",async()=>await cdp.evaluate("!document.querySelector('#view_home').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const emptyHome=await cdp.evaluate("(()=>({onboardingHidden:document.querySelector('#home_empty_onboarding').hidden,sections:[...document.querySelectorAll('[data-home-section]')].filter(row=>!row.hidden).length,shortcuts:document.querySelectorAll('#home_quick_access .home-quick-card').length,plays:document.querySelectorAll('#view_home [data-home-play-all]:not(:disabled)').length}))()");
        assert.equal(emptyHome.onboardingHidden,false,"empty accounts should get import and playlist onboarding");
        assert.equal(await cdp.evaluate("document.querySelector('#np_add_to_playlists').disabled"),true,"Now Playing assignment should be disabled when no current track exists");
        assert.equal(emptyHome.sections,0,"empty accounts should not see empty normal Home sections");
        assert.equal(emptyHome.plays,0,"empty sections must not expose Play all");
        await captureScreenshot(cdp,"desktop-home-empty");
        await cdp.evaluate("document.querySelector('#nav_playlists').click()");
        await waitFor("empty playlist overview choices",async()=>await cdp.evaluate("!!document.querySelector('#playlist_list [data-empty-create-manual]') && !!document.querySelector('#playlist_list [data-empty-create-smart]')"));
        assert.equal(await cdp.evaluate("document.querySelector('#view_playlists .split').classList.contains('playlist-overview-mode') && getComputedStyle(document.querySelector('#view_playlists .split-right')).display==='none'"),true,"empty playlist overview should use the workspace without an empty detail editor");
        await captureScreenshot(cdp,"desktop-playlists-empty");
        await cdp.evaluate("document.querySelector('#playlist_list [data-empty-create-manual]').click()");
        await waitFor("empty-state manual playlist creation",async()=>await cdp.evaluate("!document.querySelector('#modal').hidden"));
        await cdp.evaluate("document.querySelector('#modal_cancel').click();document.querySelector('#playlist_list [data-empty-create-smart]').click()");
        await waitFor("empty-state smart playlist creation",async()=>await cdp.evaluate("!document.querySelector('#smart_modal').hidden"));
        await cdp.evaluate("document.querySelector('#smart_modal_cancel').click()");
        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await waitFor("account-isolated empty listening history", async () => await cdp.evaluate("!document.querySelector('#view_stats').hidden && document.querySelector('#stat_activity_status')?.textContent.includes('No recorded listening events')"));
        const emptyReaderStats = await cdp.evaluate(`(() => ({plays:document.querySelector('#stat_total_plays').textContent.trim(),tracks:document.querySelectorAll('#stat_top_songs .stat-row').length,recent:document.querySelector('#stat_recent').textContent.trim()}))()`);
        assert.equal(emptyReaderStats.plays, "0");
        assert.equal(emptyReaderStats.tracks, 0, "another account must not see the administrator's listening history");

        await cdp.send("Network.setCookie", { name, value, url: base, httpOnly: true, sameSite: "Lax" });
        await cdp.send("Page.navigate", { url: base });
        await waitFor("restore populated test account before mobile screenshots", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelectorAll('#home_added .home-song-row').length>0"));
        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
        await sleep(250);
        const mobile = await cdp.evaluate(`({width:document.body.scrollWidth,viewport:innerWidth,rail:document.querySelector('#navigation_rail')?.getBoundingClientRect().width,player:document.querySelector('#playback_bar')?.getBoundingClientRect().width})`);
        assert.ok(mobile.width <= mobile.viewport + 1, `mobile page overflows horizontally: ${JSON.stringify(mobile)}`);
        await captureScreenshot(cdp,"mobile-home");
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("mobile Library layout", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden && document.querySelectorAll('#library_content tbody tr').length>0"));
        const mobileLibrary = await cdp.evaluate("(()=>{const table=document.querySelector('#library_content table'),row=table?.tBodies[0]?.rows[0];return {width:document.body.scrollWidth,viewport:innerWidth,tableWidth:table?.scrollWidth,tableBox:table?.getBoundingClientRect().width,tableViewport:document.querySelector('#library_content').clientWidth,columns:[...(row?.cells||[])].map(cell=>({width:cell.getBoundingClientRect().width,scrollWidth:cell.scrollWidth,clientWidth:cell.clientWidth})),controlsCollapsed:getComputedStyle(document.querySelector('#cmd_library_tools')).display==='none',titlePlayButtons:document.querySelectorAll('#library_content .library-title-play').length,rows:document.querySelectorAll('#library_content tbody tr').length,header:document.querySelector('#view_status').textContent.trim()}})()");
        assert.ok(mobileLibrary.width<=mobileLibrary.viewport+1,`mobile Library overflows horizontally: ${JSON.stringify(mobileLibrary)}`);
        assert.ok(mobileLibrary.tableBox<=mobileLibrary.tableViewport+1,`mobile Library table box exceeds its viewport: ${JSON.stringify(mobileLibrary)}`);
        assert.ok(mobileLibrary.tableWidth<=mobileLibrary.tableViewport+1,`mobile Library table content is clipped inside its viewport: ${JSON.stringify(mobileLibrary)}`);
        assert.equal(mobileLibrary.controlsCollapsed,true,"mobile Library controls should stay compact until requested");
        assert.equal(mobileLibrary.titlePlayButtons,mobileLibrary.rows,"every mobile track should retain an accessible tap-to-play target");
        assert.equal(mobileLibrary.rows,Math.min(fixtureCount+2,200),"mobile Library should expose a bounded page while retaining all authorized tracks in the complete result set");
        await cdp.evaluate("document.querySelector('#library_controls_toggle').click()");
        assert.equal(await cdp.evaluate("getComputedStyle(document.querySelector('#cmd_library_tools')).display!=='none' && document.querySelector('#library_controls_toggle').getAttribute('aria-expanded')==='true'"),true,"Sort, filter and column controls should open on demand");
        await cdp.evaluate("document.querySelector('#library_controls_toggle').click()");
        await captureScreenshot(cdp,"mobile-library");
        await cdp.evaluate("(()=>{for(const row of [...document.querySelectorAll('#library_content tbody tr')].slice(0,2))row.querySelector('.rowcheck').click();document.querySelector('#sel_edit_metadata').click()})()");
        await waitFor("mobile bulk metadata editor",async()=>await cdp.evaluate("!document.querySelector('#song_metadata_modal').hidden"));
        const mobileBulkMetadata=await cdp.evaluate("(()=>{const modal=document.querySelector('#song_metadata_modal'),rect=modal.getBoundingClientRect();return {width:document.documentElement.scrollWidth,viewport:innerWidth,left:rect.left,right:rect.right,top:rect.top,bottom:rect.bottom,height:innerHeight}})()");
        assert.ok(mobileBulkMetadata.width<=mobileBulkMetadata.viewport+1,`mobile bulk metadata editor overflows horizontally: ${JSON.stringify(mobileBulkMetadata)}`);
        assert.ok(mobileBulkMetadata.left>=0&&mobileBulkMetadata.right<=mobileBulkMetadata.viewport+1,`mobile bulk metadata modal exceeds the viewport: ${JSON.stringify(mobileBulkMetadata)}`);
        assert.ok(mobileBulkMetadata.top>=0&&mobileBulkMetadata.bottom<=mobileBulkMetadata.height+1,`mobile bulk metadata modal exceeds the viewport height: ${JSON.stringify(mobileBulkMetadata)}`);
        await captureScreenshot(cdp,"mobile-bulk-track-metadata-editor");
        await cdp.evaluate("document.querySelector('#song_metadata_cancel').click();document.querySelector('#sel_clear').click()");
        await cdp.evaluate("document.querySelector('#nav_playlists').click()");
        await waitFor("mobile playlist overview", async () => await cdp.evaluate("!document.querySelector('#view_playlists').hidden && document.querySelectorAll('#playlist_list .list-row').length>0"));
        const mobilePlaylists = await cdp.evaluate("({width:document.body.scrollWidth,viewport:innerWidth,rows:document.querySelectorAll('#playlist_list .list-row').length})");
        assert.ok(mobilePlaylists.width<=mobilePlaylists.viewport+1,`mobile playlist overview overflows horizontally: ${JSON.stringify(mobilePlaylists)}`);
        await captureScreenshot(cdp,"mobile-playlists");
        await cdp.evaluate("document.querySelector('#playlist_view_toggle').click()");
        const mobilePlaylistGrid = await cdp.evaluate("({width:document.body.scrollWidth,viewport:innerWidth,view:document.querySelector('#playlist_list').dataset.view,columns:getComputedStyle(document.querySelector('#playlist_list')).gridTemplateColumns,rows:document.querySelectorAll('#playlist_list .list-row').length})");
        assert.equal(mobilePlaylistGrid.view,"grid");
        assert.equal(mobilePlaylistGrid.columns.split(" ").length,2,"narrow playlist grid should show two cards across");
        assert.ok(mobilePlaylistGrid.width<=mobilePlaylistGrid.viewport+1,`mobile playlist grid overflows horizontally: ${JSON.stringify(mobilePlaylistGrid)}`);
        await captureScreenshot(cdp,"mobile-playlists-grid");
        await cdp.evaluate("document.querySelector('#playlist_view_toggle').click()");
        await cdp.evaluate("(()=>{const row=[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Evening rotation'));row?.querySelector('.list-item')?.click()})()");
        await waitFor("mobile playlist detail", async () => await cdp.evaluate("document.querySelector('#playlist_title')?.textContent.trim()==='Evening rotation' && !!document.querySelector('#btn_build_playlist')"));
        await captureScreenshot(cdp,"mobile-playlist-detail");
        await cdp.evaluate("document.querySelector('#btn_build_playlist').click()");
        await waitFor("mobile playlist builder", async () => await cdp.evaluate("!document.querySelector('#playlist_builder').hidden && document.querySelectorAll('#builder_available .builder-track-row').length>0"));
        const mobileBuilderAvailable = await cdp.evaluate("(()=>({width:document.body.scrollWidth,viewport:innerWidth,gridWidth:document.querySelector('#builder_grid').getBoundingClientRect().width,gridColumns:getComputedStyle(document.querySelector('#builder_grid')).gridTemplateColumns,tabDisplay:getComputedStyle(document.querySelector('#builder_tab_available')).display,availableRows:document.querySelectorAll('#builder_available .builder-track-row').length,currentRows:document.querySelectorAll('#builder_current .builder-current-row').length,activePane:document.querySelector('#builder_grid').dataset.pane,availablePressed:document.querySelector('#builder_tab_available').getAttribute('aria-pressed')}))()");
        assert.ok(mobileBuilderAvailable.width<=mobileBuilderAvailable.viewport+1,`mobile playlist builder overflows horizontally: ${JSON.stringify(mobileBuilderAvailable)}`);
        assert.notEqual(mobileBuilderAvailable.tabDisplay,"none","narrow playlist builder should expose its Available/Playlist tabs");
        assert.equal(mobileBuilderAvailable.activePane,"available");
        assert.equal(mobileBuilderAvailable.availablePressed,"true");
        await captureScreenshot(cdp,"mobile-playlist-builder-available");
        await cdp.evaluate("document.querySelector('#builder_tab_current').click()");
        const mobileBuilderPlaylist = await cdp.evaluate("(()=>{const rows=[...document.querySelectorAll('#builder_current .builder-current-row')],row=rows[0],title=row?.querySelector('.builder-track-meta strong'),actions=row?.querySelector('.builder-track-actions'),meta=row?.querySelector('.builder-track-meta');return {activePane:document.querySelector('#builder_grid').dataset.pane,currentPressed:document.querySelector('#builder_tab_current').getAttribute('aria-pressed'),availableDisplay:getComputedStyle(document.querySelector('.builder-pane-available')).display,currentDisplay:getComputedStyle(document.querySelector('.builder-pane-current')).display,width:document.body.scrollWidth,viewport:innerWidth,firstTitle:title?.textContent,titleWidth:title?.clientWidth,titleScrollWidth:title?.scrollWidth,truncatedTitles:rows.filter(item=>{const label=item.querySelector('.builder-track-meta strong');return label&&label.scrollWidth>label.clientWidth+1}).length,metaWidth:meta?.clientWidth,actionsWidth:actions?.getBoundingClientRect().width,actionsHeight:actions?.getBoundingClientRect().height,durationWidth:row?.querySelector('.builder-track-duration')?.getBoundingClientRect().width}})()");
        assert.equal(mobileBuilderPlaylist.activePane,"current");
        assert.equal(mobileBuilderPlaylist.currentPressed,"true");
        assert.equal(mobileBuilderPlaylist.availableDisplay,"none");
        assert.notEqual(mobileBuilderPlaylist.currentDisplay,"none");
        assert.ok(mobileBuilderPlaylist.width<=mobileBuilderPlaylist.viewport+1,`mobile playlist-content tab overflows: ${JSON.stringify(mobileBuilderPlaylist)}`);
        assert.equal(mobileBuilderPlaylist.truncatedTitles,0,`mobile playlist titles should wrap instead of truncating: ${JSON.stringify(mobileBuilderPlaylist)}`);
        await captureScreenshot(cdp,"mobile-playlist-builder-playlist");
        await cdp.evaluate("document.querySelector('#playlist_builder_close').click()");
        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await waitFor("mobile Statistics layout", async () => await cdp.evaluate("!document.querySelector('#view_stats').hidden && document.querySelector('#stat_chart_detail')"));
        const mobileStatsLayout = await cdp.evaluate("(()=>({width:document.body.scrollWidth,viewport:innerWidth,activityHeight:document.querySelector('.stat-activity').getBoundingClientRect().height,metricsBottom:document.querySelector('.activity-grid').getBoundingClientRect().bottom,activityBottom:document.querySelector('.stat-activity').getBoundingClientRect().bottom,axisHeights:[...document.querySelectorAll('.stat-chart-scale span')].map(node=>node.getBoundingClientRect().height),barHeights:[...document.querySelectorAll('#stat_daily_listening .stat-chart-bar')].map(node=>parseFloat(node.style.getPropertyValue('--bar-height'))||0)}))()");
        assert.ok(mobileStatsLayout.width<=mobileStatsLayout.viewport+1,`mobile Statistics overflows horizontally: ${JSON.stringify(mobileStatsLayout)}`);
        assert.ok(mobileStatsLayout.metricsBottom<=mobileStatsLayout.activityBottom+1,`mobile Statistics metrics are clipped: ${JSON.stringify(mobileStatsLayout)}`);
        assert.ok(mobileStatsLayout.axisHeights.every(height=>height<16),`mobile chart scale labels wrap vertically: ${JSON.stringify(mobileStatsLayout)}`);
        assert.ok(Math.max(...mobileStatsLayout.barHeights)>=10,`mobile chart activity bars are too small to read: ${JSON.stringify(mobileStatsLayout.barHeights)}`);
        await captureScreenshot(cdp,"mobile-statistics");
        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("mobile Settings overview", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && !document.querySelector('#settings_overview').hidden"));
        await cdp.evaluate("document.querySelector('#settings_category_playback').click()");
        await cdp.evaluate("document.querySelector('#btn_open_audio_studio').click()");
        await waitFor("mobile Audio Studio overlay", async () => await cdp.evaluate("!document.querySelector('#inspector_view_audio').hidden && document.querySelector('#inspector_tab_audio').getAttribute('aria-selected')==='true'"));
        const mobileAudioSettings = await cdp.evaluate("(()=>{const panel=document.querySelector('#inspector_view_audio'),rect=panel.getBoundingClientRect();return {width:document.documentElement.scrollWidth,viewport:innerWidth,panelWidth:rect.width,panelScrollWidth:panel.scrollWidth,bands:document.querySelector('#settings_audio_band_16000').getBoundingClientRect().width,overlayVisible:rect.width>0}})()");
        assert.ok(mobileAudioSettings.width <= mobileAudioSettings.viewport + 1, `mobile audio settings overflow: ${JSON.stringify(mobileAudioSettings)}`);
        assert.equal(mobileAudioSettings.overlayVisible,true,"bottom-bar Audio Studio should open on a narrow viewport");
        await captureScreenshot(cdp,"mobile-audio-studio");
        await captureScreenshot(cdp, "mobile-settings-playback");
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library before reversible removal",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const beforeLibraryRemoval=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const removableTrack=beforeLibraryRemoval.songs?.[taggedTrackId];
        assert.ok(removableTrack,"the disposable imported track should still exist before removal");
        const managedAudioPath=path.join(dataRoot,"songs",removableTrack.filename);
        assert.ok(fs.existsSync(managedAudioPath),"synthetic server-managed audio must exist before removal");
        await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-video]')?.dataset.video===${JSON.stringify(taggedTrackId)});row?.querySelector('button[data-action=more]')?.click()})()`);
        await waitFor("track removal context action",async()=>await cdp.evaluate("!document.querySelector('#row_menu').hidden && !!document.querySelector('#row_menu [data-act=del_song]')"));
        assert.ok(await cdp.evaluate("!!document.querySelector('#row_menu [data-act=add_playlist]')"),"single-track context menu should expose the shared Add to playlist action");
        await cdp.evaluate("document.querySelector('#row_menu [data-act=add_playlist]').click()");
        await waitFor("single-track playlist picker",async()=>await cdp.evaluate("!document.querySelector('#modal3').hidden && document.querySelectorAll('#modal3_targets [data-playlist-target]').length>0"));
        const rowPlaylistPicker=await cdp.evaluate("(()=>({track:document.querySelector('#modal3_track').textContent.trim(),options:[...document.querySelectorAll('#modal3_targets [data-playlist-target]')].map(option=>option.closest('label').querySelector('strong').textContent.trim()),selectedCount:document.querySelector('#sel_count')?.textContent.trim()||'0',role:document.querySelector('#modal3').getAttribute('role'),label:document.querySelector('#modal3').getAttribute('aria-labelledby')}))()");
        assert.equal(rowPlaylistPicker.track,removableTrack.title_override||removableTrack.title||taggedTrackId,"single-track picker should name the selected track");
        assert.ok(rowPlaylistPicker.options.length>0,"single-track picker should list playlists the current owner can edit");
        assert.equal(rowPlaylistPicker.selectedCount,"0","opening a single-track picker must not turn the row into multi-selection");
        assert.equal(rowPlaylistPicker.role,"dialog","playlist picker should use the shared accessible dialog surface");
        assert.equal(rowPlaylistPicker.label,"modal3_title","playlist picker should have an accessible dialog name");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});
        await sleep(100);
        const desktopPickerBounds=await cdp.evaluate("(()=>{const r=document.querySelector('#modal3').getBoundingClientRect();return {left:r.left,right:r.right,top:r.top,bottom:r.bottom,width:innerWidth,height:innerHeight}})()");
        assert.ok(desktopPickerBounds.left>=0&&desktopPickerBounds.right<=desktopPickerBounds.width&&desktopPickerBounds.top>=0&&desktopPickerBounds.bottom<=desktopPickerBounds.height,`desktop playlist picker should remain within the viewport: ${JSON.stringify(desktopPickerBounds)}`);
        await captureScreenshot(cdp,"desktop-track-playlist-picker");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:390,height:844,deviceScaleFactor:1,mobile:true});
        await sleep(100);
        await captureScreenshot(cdp,"mobile-track-playlist-picker");
        for(const name of ["V2 row picker A","V2 row picker B"]){
            const quotedName=JSON.stringify(name);
            await cdp.evaluate("(()=>{document.querySelector('#modal3_create_name').value="+quotedName+";document.querySelector('#modal3_create').click()})()");
            await waitFor("playlist created inside shared picker: "+name,async()=>await cdp.evaluate("[...document.querySelectorAll('#modal3_targets [data-playlist-target]')].some(item=>item.closest('label').querySelector('strong').textContent==="+quotedName+"&&item.checked)"));
        }
        const createdPickerTargets=await cdp.evaluate("(()=>({selected:[...document.querySelectorAll('#modal3_targets [data-playlist-target]:checked')].map(item=>item.closest('label').querySelector('strong').textContent),summary:document.querySelector('#modal3_summary').textContent}))()");
        assert.deepEqual(createdPickerTargets.selected,["V2 row picker A","V2 row picker B"],"new inline playlists should be selected as simultaneous assignment targets");
        assert.ok(createdPickerTargets.summary.includes("2 playlists selected"),"picker should report its multi-target selection count");
        await cdp.evaluate("(()=>{const input=document.querySelector('#modal3_search');input.value='V2 row picker A';input.dispatchEvent(new Event('input',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelectorAll('#modal3_targets [data-playlist-target]').length"),1,"picker search should filter the writable playlist list");
        await cdp.evaluate("(()=>{const input=document.querySelector('#modal3_search');input.value='';input.dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('#modal3_add').click()})()");
        await waitFor("both picker targets receive the selected track",async()=>{
            const rows=await(await fetch(base+"/api/playlists",{headers:{cookie}})).json();
            return ["V2 row picker A","V2 row picker B"].every(name=>rows.find(row=>row.type==='local'&&row.name===name)?.count===1)&&await cdp.evaluate("document.querySelector('#modal3').hidden");
        });
        await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#library_content tbody tr')].find(item=>item.querySelector('button[data-video]')?.dataset.video===${JSON.stringify(taggedTrackId)});row?.querySelector('button[data-action=more]')?.click()})()`);
        await waitFor("track context menu after cancel",async()=>await cdp.evaluate("!document.querySelector('#row_menu').hidden && !!document.querySelector('#row_menu [data-act=del_song]')"));
        const mobileActionMenu = await cdp.evaluate("(()=>{const r=document.querySelector('#row_menu').getBoundingClientRect();return {left:r.left,right:r.right,top:r.top,bottom:r.bottom,width:innerWidth,height:innerHeight}})()");
        assert.ok(mobileActionMenu.left>=0&&mobileActionMenu.right<=mobileActionMenu.width&&mobileActionMenu.top>=0&&mobileActionMenu.bottom<=mobileActionMenu.height-60,`mobile action menu should remain above the player: ${JSON.stringify(mobileActionMenu)}`);
        await captureScreenshot(cdp,"mobile-track-action-menu");
        await cdp.evaluate("document.querySelector('#row_menu [data-act=del_song]').click()");
        await waitFor("safe library-removal confirmation",async()=>await cdp.evaluate("!document.querySelector('#modal4').hidden && document.querySelector('#modal4_text').textContent.includes('audio file will remain stored')"));
        assert.equal(await cdp.evaluate("document.querySelector('#permanent_delete_files').checked"),false,"permanent server-file deletion must not be preselected");
        await cdp.evaluate("document.querySelector('#modal4_delete').click()");
        await waitFor("removed track leaves the library",async()=>await cdp.evaluate(`document.querySelector('#modal4').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready' && ![...document.querySelectorAll('#library_content tbody tr button[data-video]')].some(button=>button.dataset.video===${JSON.stringify(taggedTrackId)})`));
        const afterLibraryRemoval=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        assert.equal(afterLibraryRemoval.songs?.[taggedTrackId],undefined,"library-only removal should remove the track from the user's catalog");
        assert.ok(fs.existsSync(managedAudioPath),"library-only removal must preserve the server-managed audio file");

        // Exercise the real Library selection bar and playlist picker with 50
        // tracks, overlapping destinations, a transient write failure/retry,
        // and a second account attempting to modify an owner's playlist.
        const assignmentNames=["V2 assignment A","V2 assignment B","V2 assignment C"];
        const assignmentPlaylists=[];
        for(const name of assignmentNames){
            await cdp.evaluate("document.querySelector('#nav_playlists').click()");
            await waitFor("playlist overview before assignment setup",async()=>await cdp.evaluate("!document.querySelector('#view_playlists').hidden && !!document.querySelector('#btn_new_playlist')"));
            await cdp.evaluate("document.querySelector('#btn_new_playlist').click()");
            await waitFor("manual playlist naming dialog",async()=>await cdp.evaluate("!document.querySelector('#modal').hidden && document.querySelector('#modal_title').textContent.trim()==='New Playlist'"));
            await cdp.evaluate(`(()=>{document.querySelector('#modal_name').value=${JSON.stringify(name)};document.querySelector('#modal_save').click()})()`);
            await waitFor(`manual playlist builder ${name}`,async()=>await cdp.evaluate(`!document.querySelector('#playlist_builder').hidden && document.querySelector('#playlist_builder_title').textContent.trim()==='Editing: ${name}'`));
            const playlistRows=await(await fetch(`${base}/api/playlists`,{headers:{cookie}})).json();
            const playlist=playlistRows.find(row=>row.type==='local'&&row.name===name);
            assert.ok(playlist,`the UI-created ${name} playlist should be persisted`);
            assignmentPlaylists.push(playlist);
            await cdp.evaluate("document.querySelector('#playlist_builder_close').click()");
        }
        const assignmentLibrary=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const assignmentWindow=fixtureTrackIds.filter(id=>assignmentLibrary.songs[id]).slice(-50);
        const assignmentFirstEnd=Math.ceil(assignmentWindow.length*0.6);
        const assignmentSecondStart=Math.ceil(assignmentWindow.length*0.4);
        const assignmentSecondEnd=Math.ceil(assignmentWindow.length*0.8);
        const assignmentThirdStart=Math.ceil(assignmentWindow.length*0.7);
        const assignmentSets=[
            assignmentWindow.slice(0,assignmentFirstEnd),
            assignmentWindow.slice(assignmentSecondStart,assignmentSecondEnd),
            assignmentWindow.slice(assignmentThirdStart),
        ];
        const assignmentMemberships=[];
        await cdp.evaluate("(()=>{document.querySelector('#nav_library').click();const scope=document.querySelector('#library_scope');scope.value='';scope.dispatchEvent(new Event('change',{bubbles:true}));const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}));const filter=document.querySelector('#song_filter');filter.value='all';filter.dispatchEvent(new Event('change',{bubbles:true}))})()");
        try{await waitFor("all-music Library for overlapping playlist assignment",async()=>await cdp.evaluate(`!document.querySelector('#view_library').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelectorAll('#library_content tbody tr').length===${Math.min(Object.keys(assignmentLibrary.songs).length,200)}`));}
        catch(error){const diagnostic=await cdp.evaluate("({view:document.querySelector('#view_library')?.hidden,phase:document.querySelector('#connection_details')?.dataset.phase,rows:document.querySelectorAll('#library_content tbody tr').length,search:document.querySelector('#search')?.value,scope:document.querySelector('#library_scope')?.value,filter:document.querySelector('#song_filter')?.value,title:document.querySelector('#view_title')?.textContent,status:document.querySelector('#view_status')?.textContent,toast:document.querySelector('#toast')?.textContent})");throw new Error(`${error.message}; assignment Library state: ${JSON.stringify(diagnostic)}`)}
        let libraryPerformance=null;
        if(fixtureCount>=1000){
            const queryStartedAt=Date.now();
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='Orion Park';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            await waitFor("large-library local query",async()=>await cdp.evaluate("{const count=document.querySelectorAll('#library_content tbody tr').length;count>0&&count<200}"));
            const queryMs=Date.now()-queryStartedAt;
            await cdp.evaluate("(()=>{const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
            await waitFor("large-library full result restore",async()=>await cdp.evaluate(`document.querySelectorAll('#library_content tbody tr').length===200`));
            const scrollMs=await cdp.evaluate("new Promise(resolve=>{const rows=document.querySelectorAll('#library_content tbody tr'),start=performance.now();rows[rows.length-1]?.scrollIntoView({block:'end'});requestAnimationFrame(()=>resolve(performance.now()-start))})");
            const selectStartedAt=Date.now();
            await cdp.evaluate("document.querySelector('#library_select_all').click()");
            const totalMatches=Object.keys(assignmentLibrary.songs).length;
            await waitFor("select all matching in large Library",async()=>await cdp.evaluate(`document.querySelector('#sel_count').textContent.trim()==='${totalMatches}'`));
            const selectAllMs=Date.now()-selectStartedAt;
            await cdp.evaluate("document.querySelector('#sel_clear').click()");
            libraryPerformance={tracks:totalMatches,initialRows:library.rows,initialRenderMs:libraryInitialMs,queryMs,scrollMs,selectAllMs};
        }
        for(let listIndex=0;listIndex<assignmentSets.length;listIndex++){
            const ids=assignmentSets[listIndex];
            const titles=ids.map(id=>{
                const song=assignmentLibrary.songs[id];
                return song?.title_override||song?.title||id;
            });
            const selection=await cdp.evaluate(`(()=>{const wanted=new Set(${JSON.stringify(titles)}),rows=[...document.querySelectorAll('#library_content tbody tr')],found=[];for(const row of rows){const title=row.querySelector('.t-title')?.textContent.trim();if(wanted.has(title)){const checkbox=row.querySelector('input.rowcheck[data-index]');if(checkbox){checkbox.click();found.push(title)}}}return {found:found.length,missing:[...wanted].filter(title=>!found.includes(title)),selected:document.querySelector('#sel_count').textContent.trim()}})()`);
            assert.equal(selection.found,ids.length,`the rendered Library should expose every selected track for ${assignmentNames[listIndex]}: ${JSON.stringify(selection)}`);
            assert.equal(selection.selected,String(ids.length),`the selection bar should show the exact scope for ${assignmentNames[listIndex]}`);
            await cdp.evaluate("document.querySelector('#sel_add_playlist').click()");
            await waitFor("manual playlist picker",async()=>await cdp.evaluate("!document.querySelector('#modal3').hidden && document.querySelectorAll('#modal3_targets [data-playlist-target]').length>0"));
            const target=assignmentPlaylists[listIndex];
            await cdp.evaluate(`(()=>{const target=document.querySelector('[data-playlist-target=\"'+${JSON.stringify(target.id)}+'\"]');target.checked=true;target.dispatchEvent(new Event('change',{bubbles:true}))})()`);
            if(listIndex===1){
                await cdp.evaluate(`(()=>{const original=window.fetch;let failed=false;window.fetch=async(input,init)=>{const url=String(input);if(!failed&&url.includes('/api/local-playlists/${target.id}/tracks')&&init?.method==='POST'){failed=true;window.fetch=original;return new Response('Synthetic playlist write failure',{status:503,headers:{'Content-Type':'text/plain'}})}return original(input,init)}})()`);
            }
            await cdp.evaluate("document.querySelector('#modal3_add').click()");
            if(listIndex===1){
                try { await waitFor("failed playlist assignment reports recoverable error",async()=>await cdp.evaluate("!document.querySelector('#modal3').hidden && document.querySelector('#modal3_status').textContent.includes('Synthetic playlist write failure')")); }
                catch(error) { const failureState=await cdp.evaluate("({modalHidden:document.querySelector('#modal3')?.hidden,selectedTargets:[...document.querySelectorAll('#modal3_targets [data-playlist-target]:checked')].map(item=>item.dataset.playlistTarget),status:document.querySelector('#modal3_status')?.textContent,selection:document.querySelector('#sel_count')?.textContent,exceptions:window.__appErrors||[]})");throw new Error(`${error.message}; failed assignment UI state: ${JSON.stringify(failureState)}; browser exceptions: ${cdp.exceptions.join('; ')}`); }
                const failedRows=await(await fetch(`${base}/api/playlists`,{headers:{cookie}})).json();
                assert.equal(failedRows.find(row=>row.id===target.id)?.count,0,"a failed network write should leave no phantom playlist membership");
                assert.equal(await cdp.evaluate("document.querySelector('#sel_count').textContent.trim()"),String(ids.length),"failed assignment should preserve selection for retry");
                await cdp.evaluate("document.querySelector('#sel_add_playlist').click()");
                await waitFor("playlist picker reopened for retry",async()=>await cdp.evaluate("!document.querySelector('#modal3').hidden"));
                await cdp.evaluate(`(()=>{const target=document.querySelector('[data-playlist-target=\"'+${JSON.stringify(target.id)}+'\"]');target.checked=true;target.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#modal3_add').click()})()`);
            }
            await waitFor(`membership persisted for ${assignmentNames[listIndex]}`,async()=>{
                const rows=await(await fetch(`${base}/api/playlists`,{headers:{cookie}})).json();
                return rows.find(row=>row.id===target.id)?.count===ids.length;
            });
            const playlistDetail=await(await fetch(`${base}/api/playlist/local/${encodeURIComponent(target.id)}`,{headers:{cookie}})).json();
            const memberIds=playlistDetail.tracks.map(track=>track.video_id);
            assert.deepEqual(new Set(memberIds),new Set(ids),`${assignmentNames[listIndex]} should contain exactly the chosen tracks`);
            assignmentMemberships.push({name:target.name,tracks:memberIds.length});
            await cdp.evaluate("document.querySelector('#sel_clear').click()");
        }
        const allAssignedIds=new Set(assignmentSets.flat());
        assert.equal(allAssignedIds.size,Math.min(50,fixtureTrackIds.length),"the three manual playlists should span 50 distinct tracks for the 120-track integration run");
        const firstOverlap=assignmentSets[0].filter(id=>assignmentSets[1].includes(id)).length;
        const secondOverlap=assignmentSets[1].filter(id=>assignmentSets[2].includes(id)).length;
        assert.ok(firstOverlap>0&&secondOverlap>0,"adjacent manual playlists should verify overlapping membership");
        const deniedAssignment=await fetch(`${base}/api/local-playlists/${encodeURIComponent(assignmentPlaylists[0].id)}/tracks`,{
            method:"POST",headers:{cookie:readerCookie,"content-type":"application/json"},body:JSON.stringify({video_ids:assignmentSets[0]}),
        });
        assert.equal(deniedAssignment.status,404,"a different account must not add tracks to an owner's private playlist");
        const ownerPlaylistAfterDenied=await(await fetch(`${base}/api/playlist/local/${encodeURIComponent(assignmentPlaylists[0].id)}`,{headers:{cookie}})).json();
        assert.equal(ownerPlaylistAfterDenied.tracks.length,assignmentSets[0].length,"denied cross-account writes must preserve owner playlist membership");

        // Verify the approved owner/listener playlist presentation and the
        // single-action Private/Shared visibility control in the real browser.
        const ownerPlaylistId=assignmentPlaylists[0].id;
        const beforeGrant=await(await fetch(`${base}/api/playlists`,{headers:{cookie:readerCookie}})).json();
        assert.ok(!beforeGrant.some(row=>row.id===ownerPlaylistId),"shared playlists with no tracks already authorized to the listener stay undiscoverable");
        await cdp.send("Emulation.setDeviceMetricsOverride",{width:1366,height:768,deviceScaleFactor:1,mobile:false});
        await cdp.send("Network.setCookie",{name:"session",value:cookie.slice("session=".length),url:base,httpOnly:true,sameSite:"Lax"});
        await cdp.send("Page.navigate",{url:base});
        await waitFor("owner playlist view for visibility control",async()=>await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        await cdp.evaluate(`(()=>{document.querySelector('#nav_playlists').click();const row=[...document.querySelectorAll('#playlist_list .list-item')].find(item=>item.innerText.includes('V2 assignment A'));row?.click()})()`);
        await waitFor("owner can control shared playlist visibility",async()=>await cdp.evaluate("!document.querySelector('#btn_toggle_playlist_visibility').hidden && document.querySelector('#btn_toggle_playlist_visibility').textContent.trim()==='Make private'"));
        await cdp.evaluate("document.querySelector('#btn_toggle_playlist_visibility').click()");
        await waitFor("owner privacy change",async()=>await cdp.evaluate("document.querySelector('#btn_toggle_playlist_visibility')?.textContent.trim()==='Share with users'"));
        const privateToggle=await(await fetch(`${base}/api/playlist/local/${encodeURIComponent(ownerPlaylistId)}`,{headers:{cookie}})).json();
        assert.equal(privateToggle.visibility,"private");
        const hiddenAfterPrivate=await(await fetch(`${base}/api/playlists`,{headers:{cookie:readerCookie}})).json();
        assert.ok(!hiddenAfterPrivate.some(row=>row.id===ownerPlaylistId),"making a playlist private removes listener discovery");
        await cdp.evaluate("document.querySelector('#btn_toggle_playlist_visibility').click()");
        await waitFor("owner shares playlist again",async()=>await cdp.evaluate("document.querySelector('#btn_toggle_playlist_visibility')?.textContent.trim()==='Make private'"));
        const sharedGrant=await fetch(`${base}/api/collections/private:u_default/members`,{method:"POST",headers:{cookie,"content-type":"application/json"},body:JSON.stringify({user_id:(await (await fetch(`${base}/api/users`,{headers:{cookie}})).json()).users.find(user=>user.username==="browser-reader").id})});
        await requireStatus(sharedGrant,200,"authorized track collection grant for listener");
        const visibleToReader=await(await fetch(`${base}/api/playlists`,{headers:{cookie:readerCookie}})).json();
        const sharedListing=visibleToReader.find(row=>row.id===ownerPlaylistId);
        assert.equal(sharedListing?.count,assignmentSets[0].length,"listener gets only the playlist tracks already authorized by the shared collection");
        const sharedDetails=await(await fetch(`${base}/api/playlist/local/${encodeURIComponent(ownerPlaylistId)}`,{headers:{cookie:readerCookie}})).json();
        assert.equal(sharedDetails.read_only,true);
        assert.ok(sharedDetails.tracks.every(track=>assignmentSets[0].includes(track.video_id)));
        const deniedRename=await fetch(`${base}/api/playlists/local/${encodeURIComponent(ownerPlaylistId)}`,{method:"PATCH",headers:{cookie:readerCookie,"content-type":"application/json"},body:JSON.stringify({name:"Listener edit"})});
        assert.equal(deniedRename.status,404,"a listener cannot rename the owner's shared playlist through a direct API request");
        await cdp.send("Network.setCookie",{name:"session",value:readerCookie.slice("session=".length),url:base,httpOnly:true,sameSite:"Lax"});
        await cdp.send("Page.navigate",{url:base});
        await waitFor("shared-listener browser playlist screen",async()=>await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        await cdp.evaluate("document.querySelector('#nav_playlists').click();document.querySelector('[data-playlist-owner-filter=shared]').click()");
        await waitFor("Shared with me filter",async()=>await cdp.evaluate("document.querySelectorAll('#playlist_list .list-item').length>0 && [...document.querySelectorAll('#playlist_list .list-item')].some(item=>item.textContent.includes('V2 assignment A'))"));
        await captureScreenshot(cdp,"desktop-playlist-shared-overview");
        await cdp.evaluate(`(()=>document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .pin-btn')?.click())()`);
        await waitFor("listener personal pin state",async()=>{
            const rows=await(await fetch(`${base}/api/playlists`,{headers:{cookie:readerCookie}})).json();
            return rows.find(row=>row.id===ownerPlaylistId)?.pinned===true;
        });
        await waitFor("listener pin control refreshed",async()=>await cdp.evaluate(`(()=>{const button=document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .pin-btn');return !!button&&!button.disabled&&button.classList.contains('active')})()`));
        const ownerPlaylistRows=await(await fetch(`${base}/api/playlists`,{headers:{cookie}})).json();
        const ownerPinAfterListenerPin=ownerPlaylistRows.find(row=>row.id===ownerPlaylistId);
        assert.equal(ownerPinAfterListenerPin.pinned,false,"pinning from the listener account must not change the owner's playlist preference");
        await cdp.evaluate(`(()=>document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .pin-btn')?.click())()`);
        await waitFor("listener personal unpin state",async()=>{
            const rows=await(await fetch(`${base}/api/playlists`,{headers:{cookie:readerCookie}})).json();
            return rows.find(row=>row.id===ownerPlaylistId)?.pinned===false;
        });
        await waitFor("listener unpin control refreshed",async()=>await cdp.evaluate(`(()=>{const button=document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .pin-btn');return !!button&&!button.disabled&&!button.classList.contains('active')})()`));
        await cdp.evaluate(`(()=>document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .list-item')?.click())()`);
        await waitFor("read-only shared playlist detail",async()=>await cdp.evaluate(`document.querySelector('#playlist_title')?.textContent.trim()==='V2 assignment A' && document.querySelector('#playlist_detail_summary')?.textContent.includes('Shared by browser-test') && document.querySelector('#btn_build_playlist').hidden && document.querySelector('#btn_delete_playlist').hidden && document.querySelector('#btn_toggle_playlist_visibility').hidden`));
        await captureScreenshot(cdp,"desktop-playlist-shared-listener");
        const playlistRowPattern=await cdp.evaluate("(()=>{const table=document.querySelector('#playlist_content table'),rows=[...table.querySelectorAll('tbody tr[data-index]')];return {playColumn:!!table.querySelector('.library-play-column'),rowCount:rows.length,playButtons:table.querySelectorAll('button.track-play-affordance').length}})()");
        assert.equal(playlistRowPattern.playColumn,false,"playlist details should not repeat a dedicated Play column");
        assert.equal(playlistRowPattern.playButtons,playlistRowPattern.rowCount,"each playlist row should retain an explicit Play action");
        const playlistContextMenu=await cdp.evaluate("(()=>{const row=document.querySelector('#playlist_content tbody tr[data-index]');row.dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,cancelable:true,button:2}));const menu=document.querySelector('#row_menu');return {open:!menu.hidden,remove:[...menu.querySelectorAll('[data-act]')].some(item=>item.dataset.act==='rm_pl'),video:menu.dataset.video}})()");
        assert.equal(playlistContextMenu.open,true,"right-clicking a playlist track should open shared track actions");
        assert.equal(playlistContextMenu.remove,false,"shared listener row context actions must not offer membership removal");
        await captureScreenshot(cdp,"desktop-playlist-row-context-menu");
        await cdp.evaluate("window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}))");
        const rowMenu=await cdp.evaluate("(()=>{const button=document.querySelector('#playlist_content button[data-action=more]');if(!button)return {missing:true};button.click();return {remove:[...document.querySelectorAll('#row_menu [data-act]')].some(item=>item.dataset.act==='rm_pl'),menu:!document.querySelector('#row_menu').hidden}})()");
        assert.equal(rowMenu.remove,false,"shared listener row actions must not offer membership removal");
        await cdp.evaluate(`(()=>document.querySelector('#playlist_list [data-playlist-id="${ownerPlaylistId}"] .list-item')?.click())()`);
        await waitFor("listener controls remain read-only",async()=>await cdp.evaluate(`document.querySelector('#playlist_title')?.textContent.trim()==='V2 assignment A' && document.querySelector('#btn_rename_playlist').hidden && document.querySelector('#btn_edit_smart_playlist').hidden && document.querySelector('#btn_delete_playlist').hidden`));

        await cdp.send("Network.setCookie",{name:"session",value:cookie.slice("session=".length),url:base,httpOnly:true,sameSite:"Lax"});
        await cdp.send("Page.navigate",{url:base});
        await waitFor("owner session restored for import organization variants",async()=>await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        await cdp.evaluate("document.querySelector('#nav_import').click()");
        await waitFor("Import organization variants workspace",async()=>await cdp.evaluate("!document.querySelector('#view_import').hidden"));
        const importPlaylistTarget=(await(await fetch(`${base}/api/playlists`,{headers:{cookie}})).json()).find(row=>row.type==="local"&&row.name==="Import subset A"&&row.is_owner!==false);
        assert.ok(importPlaylistTarget,"the import subset workflow should provide a writable existing playlist target");
        const organizationVariants=[
            {name:"Organization none.wav",bytes:Buffer.from(wavFixture(180)).toString("base64")},
            {name:"Organization album only.wav",bytes:Buffer.from(wavFixture(181)).toString("base64")},
            {name:"Organization playlists only.wav",bytes:Buffer.from(wavFixture(182)).toString("base64")},
            {name:"Organization album and playlist.wav",bytes:Buffer.from(wavFixture(183)).toString("base64")},
        ];
        await cdp.evaluate(`(()=>{const destination=document.querySelector('#import_destination');destination.value=${JSON.stringify(destinationCollectionId)};destination.dispatchEvent(new Event('change',{bubbles:true}));const transfer=new DataTransfer();for(const item of ${JSON.stringify(organizationVariants)})transfer.items.add(new File([Uint8Array.from(atob(item.bytes),ch=>ch.charCodeAt(0))],item.name,{type:'audio/wav'}));const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("four optional-organization files staged",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===4"));
        await cdp.evaluate(`(()=>{const names=${JSON.stringify(organizationVariants.map(item=>item.name))};function setSelected(selected){for(const name of names){const row=[...document.querySelectorAll('#import_file_rows .import-file-row')].find(item=>item.querySelector('.import-file-meta strong')?.textContent===name),box=row?.querySelector('[data-import-select]');if(box&&box.checked!==selected.includes(name))box.click()}}function chooseTarget(names){for(let pass=0;pass<100;pass++){const inputs=[...document.querySelectorAll('#import_playlist_targets [data-import-playlist-target]')],remove=inputs.find(input=>input.checked&&!names.includes(input.closest('label').querySelector('strong').textContent));if(remove){remove.click();continue}const add=inputs.find(input=>!input.checked&&names.includes(input.closest('label').querySelector('strong').textContent));if(add){add.click();continue}break}}const row0=names[0];setSelected([]);document.querySelector('#import_organization_album').value='';document.querySelector('#import_organization_tags').value='';chooseTarget([]);setSelected([names[1]]);document.querySelector('#import_organization_album').value='Album only';document.querySelector('#import_apply_organization').click();setSelected([names[2]]);document.querySelector('#import_organization_album').value='';document.querySelector('#import_organization_tags').value='';chooseTarget(['Import subset A']);document.querySelector('#import_apply_organization').click();setSelected([names[3]]);document.querySelector('#import_organization_album').value='Album and playlist';document.querySelector('#import_organization_tags').value='both options';chooseTarget(['Import subset A']);document.querySelector('#import_apply_organization').click();return {unorganized:row0}})()`);
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("all optional-organization variants imported",async()=>await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_staged_review').hidden && document.querySelectorAll('#import_result_tracks .import-result-track').length===4"),60000);
        const organizationVariantLibrary=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const organizationVariantEntries=organizationVariants.map(item=>Object.entries(organizationVariantLibrary.songs).find(([,song])=>song.original_filename===item.name));
        const organizationVariantSongs=organizationVariantEntries.map(entry=>entry?.[1]);
        const organizationVariantIds=organizationVariantEntries.map(entry=>entry?.[0]);
        assert.ok(organizationVariantSongs.every(Boolean),"all four staged import variants should exist in the library");
        const [noneVariant,albumVariant,playlistsVariant,bothVariant]=organizationVariantSongs;
        assert.equal(noneVariant.album,"");assert.deepEqual(organizationVariantLibrary.track_tags?.[organizationVariantIds[0]]||[],[]);
        assert.equal(albumVariant.album,"Album only");assert.deepEqual(organizationVariantLibrary.track_tags?.[organizationVariantIds[1]]||[],[]);
        assert.equal(playlistsVariant.album,"");assert.deepEqual(organizationVariantLibrary.track_tags?.[organizationVariantIds[2]]||[],[]);
        assert.equal(bothVariant.album,"Album and playlist");assert.deepEqual(organizationVariantLibrary.track_tags?.[organizationVariantIds[3]]||[],["both options"]);
        const importVariantPlaylist=organizationVariantLibrary.local_playlists[importPlaylistTarget.id].video_ids;
        assert.ok(!importVariantPlaylist.includes(organizationVariantIds[0])&&!importVariantPlaylist.includes(organizationVariantIds[1]),"none and album-only imports must not gain playlist memberships");
        assert.ok(importVariantPlaylist.includes(organizationVariantIds[2])&&importVariantPlaylist.includes(organizationVariantIds[3]),"playlist-only and combined imports must receive their selected playlist memberships");

        const partialRetryFiles=[
            {name:"Transient import retry.wav",bytes:Buffer.from(wavFixture(184)).toString("base64")},
            {name:"Partial success import.wav",bytes:Buffer.from(wavFixture(185)).toString("base64")},
        ];
        const partialBefore=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const partialBeforeCount=Object.keys(partialBefore.songs||{}).length;
        const partialBeforeMembership=(partialBefore.collections||[]).find(collection=>collection.id===destinationCollectionId)?.source_ids||[];
        await cdp.evaluate(`(()=>{const destination=document.querySelector('#import_destination');destination.value=${JSON.stringify(destinationCollectionId)};destination.dispatchEvent(new Event('change',{bubbles:true}));const transfer=new DataTransfer();for(const item of ${JSON.stringify(partialRetryFiles)})transfer.items.add(new File([Uint8Array.from(atob(item.bytes),ch=>ch.charCodeAt(0))],item.name,{type:'audio/wav'}));const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("two staged files for partial import retry",async()=>await cdp.evaluate("document.querySelectorAll('#import_file_rows .import-file-row').length===2 && !document.querySelector('#import_start').disabled && document.querySelector('#import_result_tracks_panel').hidden"));
        await cdp.evaluate("(()=>{window.__originalPartialImportSend=XMLHttpRequest.prototype.send;window.__failOneImportRequest=true;XMLHttpRequest.prototype.send=function(body){if(window.__failOneImportRequest){window.__failOneImportRequest=false;Object.defineProperty(this,'status',{configurable:true,value:503});Object.defineProperty(this,'responseText',{configurable:true,value:JSON.stringify({ok:false,message:'Temporary synthetic 503'})});queueMicrotask(()=>this.dispatchEvent(new Event('load')));return}return window.__originalPartialImportSend.call(this,body)}})()");
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("one file succeeds while a transient import failure remains retryable",async()=>await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='error' && document.querySelector('#import_result_text').textContent.includes('Some files need attention') && document.querySelector('#import_file_rows .import-file-row')?.textContent.includes('Transient import retry.wav') && document.querySelectorAll('#import_file_rows .import-file-row').length===1 && !document.querySelector('#import_start').disabled"),60000);
        await cdp.evaluate("XMLHttpRequest.prototype.send=window.__originalPartialImportSend");
        const partialState=await cdp.evaluate("({message:document.querySelector('#import_result_text').textContent.trim(),failedFiles:[...document.querySelectorAll('#import_file_rows .import-file-row .import-file-meta strong')].map(node=>node.textContent),successfulResults:document.querySelectorAll('#import_result_tracks .import-result-track').length,startEnabled:!document.querySelector('#import_start').disabled})");
        assert.equal(partialState.failedFiles.length,1,"only the file with the transient server error should remain staged");
        assert.equal(partialState.failedFiles[0],partialRetryFiles[0].name);
        assert.equal(partialState.successfulResults,1,"the successful file should remain visible in partial results");
        assert.equal(partialState.startEnabled,true,"a partial import should leave its failed file retryable");
        await cdp.evaluate("document.querySelector('#import_file_rows')?.scrollIntoView({block:'center',behavior:'instant'})");
        await captureScreenshot(cdp,"desktop-import-partial-retry");
        const partialAfterFirst=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const successfulPartialEntry=Object.entries(partialAfterFirst.songs||{}).find(([,song])=>song.original_filename===partialRetryFiles[1].name);
        assert.ok(successfulPartialEntry,"the successful file should already be committed after the partial result");
        assert.equal(Object.keys(partialAfterFirst.songs||{}).length,partialBeforeCount+1,"the failed file must not create catalog state before retry");
        const partialMembershipAfterFirst=(partialAfterFirst.collections||[]).find(collection=>collection.id===destinationCollectionId)?.source_ids||[];
        assert.deepEqual(partialMembershipAfterFirst.filter(id=>!partialBeforeMembership.includes(id)),[successfulPartialEntry[0]],"only the successful file should be assigned to its destination before retry");
        await cdp.evaluate("document.querySelector('#import_start').click()");
        await waitFor("failed staged file retries successfully",async()=>await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_staged_review').hidden && document.querySelectorAll('#import_result_tracks .import-result-track').length===2 && document.querySelector('#import_result_text').textContent.includes('2 tracks imported')"),60000);
        const partialAfterRetry=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const retriedPartialEntry=Object.entries(partialAfterRetry.songs||{}).find(([,song])=>song.original_filename===partialRetryFiles[0].name);
        assert.ok(retriedPartialEntry,"retry should create the previously failed track");
        assert.equal(Object.keys(partialAfterRetry.songs||{}).length,partialBeforeCount+2,"retry should add exactly the failed item without duplicating the earlier success");
        const partialMembershipAfterRetry=(partialAfterRetry.collections||[]).find(collection=>collection.id===destinationCollectionId)?.source_ids||[];
        assert.deepEqual(partialMembershipAfterRetry.filter(id=>!partialBeforeMembership.includes(id)).sort(),[successfulPartialEntry[0],retriedPartialEntry[0]].sort(),"both files should appear exactly once in the destination after retry");
        await cdp.evaluate("document.querySelector('#import_result')?.scrollIntoView({block:'start',behavior:'instant'})");
        await captureScreenshot(cdp,"desktop-import-partial-retry-complete");
        const partialRetrySummary=await cdp.evaluate("({text:document.querySelector('#import_result_text').textContent.trim(),rows:document.querySelectorAll('#import_result_tracks .import-result-track').length})");
        console.log(JSON.stringify({importPartialRetry:{failedBeforeRetry:partialState.failedFiles,successfulRowsBeforeRetry:partialState.successfulResults,finalRows:partialRetrySummary.rows,summary:partialRetrySummary.text}}));
        const configuredImportRoots=await(await fetch(`${base}/api/library/import-roots`,{headers:{cookie}})).json();
        assert.equal(configuredImportRoots.roots.length,1,"the isolated browser server should expose its configured synthetic import root");
        const configuredRootControl=await cdp.evaluate("(()=>({options:[...document.querySelector('#import_server_root').options].map(option=>({id:option.value,name:option.textContent})),rootHidden:document.querySelector('#import_server_root_wrap').hidden,scanHidden:document.querySelector('#btn_scan_server_folder').hidden,destination:document.querySelector('#import_destination').value}))()");
        assert.ok(configuredRootControl.options.some(option=>option.id===configuredImportRoots.roots[0].id),`Import should show the authorized configured folder: ${JSON.stringify(configuredRootControl)}`);
        await cdp.evaluate(`(()=>{window.confirm=()=>true;const select=document.querySelector('#import_server_root');select.value=${JSON.stringify(configuredImportRoots.roots[0].id)};select.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#btn_scan_server_folder').click()})()`);
        await waitFor("configured server-folder scan settles",async()=>await cdp.evaluate("['done','error'].includes(document.querySelector('#import_result')?.dataset.phase)"),15000);
        const configuredResultState=await cdp.evaluate("({phase:document.querySelector('#import_result')?.dataset.phase,summary:document.querySelector('#import_result_text')?.textContent.trim(),rows:document.querySelectorAll('#import_result_tracks .import-result-track').length})");
        assert.equal(configuredResultState.phase,"done",`configured server-folder scan should complete successfully: ${JSON.stringify(configuredResultState)}`);
        assert.ok(configuredResultState.rows===partialRetrySummary.rows+1&&configuredResultState.summary.includes("1 track imported"),`configured server-folder scan should add one result while preserving earlier successful import rows: ${JSON.stringify({configuredResultState,previousRows:partialRetrySummary.rows})}`);
        const configuredImportLibrary=await(await fetch(`${base}/api/library`,{headers:{cookie}})).json();
        const configuredImportTrack=Object.entries(configuredImportLibrary.songs||{}).find(([,song])=>song.original_filename==="Configured folder smoke.wav");
        assert.ok(configuredImportTrack,"configured folder action should import its supported audio file into the authenticated library");
        assert.deepEqual(fs.readFileSync(configuredImportPath),configuredImportBytes,"server-folder import must preserve its original source file");
        const configuredFolderImport={root:configuredImportRoots.roots[0].name,filename:configuredImportTrack[1].original_filename,sourcePreserved:fs.existsSync(configuredImportPath),summary:(await cdp.evaluate("document.querySelector('#import_result_text').textContent.trim()"))};
        console.log(JSON.stringify({configuredFolderImport}));
        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library Shuffle workflow",async()=>await cdp.evaluate("!document.querySelector('#view_library').hidden&&document.querySelectorAll('#library_content tbody tr').length>0"));
        const shuffleExpectedIds=await cdp.evaluate("[...document.querySelectorAll('#library_content tbody tr')].map(row=>row.dataset.video)");
        await cdp.evaluate("document.querySelector('#library_shuffle').click()");
        await waitFor("Library Shuffle queues the visible playable tracks",async()=>await cdp.evaluate(`document.querySelectorAll('#queue_list .queue-item').length===${shuffleExpectedIds.length}`));
        const libraryShuffleIds=await cdp.evaluate("[...document.querySelectorAll('#queue_list .queue-item')].map(row=>row.dataset.vid)");
        assert.deepEqual([...libraryShuffleIds].sort(),[...shuffleExpectedIds].sort(),"Library Shuffle should enqueue every visible playable track exactly once");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");
        console.log(JSON.stringify({libraryShuffle:{tracks:libraryShuffleIds.length,unique:new Set(libraryShuffleIds).size,stopped:true}}));
        console.log(JSON.stringify({visibleControlNameAudits,keyboardFocusAudits}));

        assert.equal(cdp.exceptions.length, 0, `browser JavaScript exceptions: ${cdp.exceptions.join("; ")}`);

        console.log(JSON.stringify({ browser: path.basename(browserExecutable), tracks: fixtureCount, screenshots: screenshotDir, apiHomeCounts: apiStats.home_collection_counts, desktop: home, wideHome, savedHomePreferences: savedHomePreferences.home_sections, homeRule: homeRulePreferences.home_rules.frequently_played.rules[0], library, libraryAccessibleControls, libraryPerformance, compactLibrary, rowSelection, playbackTransition, naturalTransition, browserEffects, browserCrossfade, pausedDuringFade, crossfadeQueueEdit, collectionDestination: { importedReference: destinationImportSummary, sourceTracks: destinationScope.source_ids.length, uniqueCatalogTracks: Object.keys(destinationLibrary.songs).length }, filenameConflicts: { skipPrompt: conflictSkip.prompt, skipSummary: conflictSkip.summary, keptDistinctTracks: Object.keys(keptFilenameConflicts).length }, tags: { assigned: savedTags, searchRows: tagSearchRows, otherAccountTags: readerTags.length }, playlistRows, nestedSmart: { logic: nestedSmart.rules.rules[0].logic, conditions: nestedSmart.rules.rules[0].rules.length, editedValue: nestedSmart.rules.rules[0].rules[1].value }, builder, manualBuilder: { searchedRows: searchedBuilderRows, playlist: savedManualPlaylist }, importOrganizationVariants: organizationVariantSongs.map((song,index)=>({filename:song.original_filename,album:song.album,tags:organizationVariantLibrary.track_tags?.[organizationVariantIds[index]]||[],inPlaylist:importVariantPlaylist.includes(organizationVariantIds[index])})), playlistAssignments: {memberships:assignmentMemberships,distinctTracks:allAssignedIds.size,overlaps:[firstOverlap,secondOverlap],deniedStatus:deniedAssignment.status,retryPreservedSelection:true}, statistics: { last30Days: stats30d, last12Months: stats12m, otherAccount: emptyReaderStats, mobileLayout: mobileStatsLayout }, adminSettings, regularSettings, appearance, mobile, mobileLibrary, mobilePlaylists, mobileBuilderAvailable, mobileBuilderPlaylist, mobileAudioSettings, websiteRemoval:{removedFromLibrary:afterLibraryRemoval.songs?.[taggedTrackId]===undefined,serverCopyPreserved:fs.existsSync(managedAudioPath)}, exceptions: cdp.exceptions.length }, null, 2));
    } finally {
        if (cdp) {
            try { await cdp.send("Browser.close"); } catch (_) {}
        }
        if (cdp) cdp.close();
        await stopProcess(browser);
        await stopProcess(server);
        const resolvedTemp = path.resolve(temp);
        const tempPrefix = path.resolve(os.tmpdir()) + path.sep;
        if (resolvedTemp.startsWith(tempPrefix)) fs.rmSync(resolvedTemp, { recursive: true, force: true });
    }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
