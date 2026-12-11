"use strict";

// Dependency-free rendered-browser smoke test. Requires the repository's Python
// venv and an installed Chrome/Chromium binary; uses a temporary app data root.
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const net = require("node:net");

const root = path.resolve(__dirname, "..");
const python = process.env.PYTHON || path.join(root, ".venv", "Scripts", "python.exe");
const chromeCandidates = [
    process.env.CHROME_PATH,
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe",
];
const chrome = chromeCandidates.find(candidate => candidate && fs.existsSync(candidate));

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
        if (result.exceptionDetails) throw new Error(result.exceptionDetails.text);
        return result.result?.value;
    }

    close() { try { this.socket.close(); } catch (_) {} }
}

async function main() {
    if (!chrome) throw new Error("Chrome/Edge was not found. Set CHROME_PATH to its executable.");
    if (!fs.existsSync(python)) throw new Error(`Python venv not found at ${python}. Set PYTHON to the project's Python executable.`);
    if (typeof WebSocket !== "function") throw new Error("Use Node.js 22 or newer for its built-in WebSocket client.");

    const temp = fs.mkdtempSync(path.join(os.tmpdir(), "personal-music-browser-"));
    const dataRoot = path.join(temp, "data");
    const chromeProfile = path.join(temp, "chrome-profile");
    const port = await freePort();
    const base = `http://127.0.0.1:${port}`;
    let server;
    let browser;
    let cdp;
    try {
        fs.mkdirSync(dataRoot, { recursive: true });
        server = spawn(python, ["-m", "uvicorn", "main:app", "--host", "127.0.0.1", "--port", String(port)], {
            cwd: root,
            stdio: "ignore",
            env: { ...process.env, MODE: "local", APP_BIND_HOST: "127.0.0.1", DATA_ROOT: dataRoot,
                MEDIA_ROOT: path.join(dataRoot, "songs"), BACKUP_ROOT: path.join(dataRoot, "backups"), TEMP_ROOT: path.join(dataRoot, "tmp") },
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
        for (let index = 0; index < 12; index++) {
            form.append("files", new Blob([wavFixture(index)], { type: "audio/wav" }), `Browser Fixture ${String(index + 1).padStart(2, "0")}.wav`);
        }
        const imported = await fetch(`${base}/api/library/import`, { method: "POST", headers: { cookie, accept: "application/json" }, body: form });
        await requireStatus(imported, 200, "synthetic audio import");
        assert.equal(JSON.parse(await imported.text()).imported_count, 12);
        const apiLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        assert.equal(Object.keys(apiLibrary.songs || {}).length, 12, "isolated server should expose the 12 imported tracks");
        const statsEvent = { id: require("node:crypto").randomUUID().replaceAll("-", ""), track_id: Object.keys(apiLibrary.songs)[0], event_type: "played", listened_ms: 5000, occurred_at: new Date().toISOString() };
        const eventSync = await fetch(`${base}/api/listening-events`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ events: [statsEvent] }) });
        await requireStatus(eventSync, 200, "synthetic listening-event setup");
        assert.deepEqual((await eventSync.json()).accepted, [statsEvent.id]);
        const apiStats = await (await fetch(`${base}/api/stats`, { headers: { cookie } })).json();
        const manual = await fetch(`${base}/api/local-playlists`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ name: "Smoke manual" }) });
        await requireStatus(manual, 200, "manual playlist setup");
        const smart = await fetch(`${base}/api/smart-playlists`, { method: "POST", headers: { cookie, "content-type": "application/json" }, body: JSON.stringify({ name: "Smoke smart", rules: { logic: "and", rules: [], limit: 500 } }) });
        await requireStatus(smart, 201, "smart playlist setup");
        const smartInfo = await smart.json();

        browser = spawn(chrome, ["--headless=new", "--no-sandbox", "--disable-gpu", "--disable-extensions", "--autoplay-policy=no-user-gesture-required", "--no-first-run", "--no-default-browser-check",
            "--remote-allow-origins=*", "--remote-debugging-port=0", `--user-data-dir=${chromeProfile}`, "about:blank"], { stdio: "ignore" });
        browser.once("error", error => { throw error; });
        const activeFile = path.join(chromeProfile, "DevToolsActivePort");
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
        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 1366, height: 768, deviceScaleFactor: 1, mobile: false });
        await cdp.send("Page.navigate", { url: base });
        await waitFor("authenticated Home render", async () => await cdp.evaluate("document.querySelector('#nav_home') && document.querySelector('#view_home') && !document.querySelector('#view_home').hidden"));
        await waitFor("catalog and Home data load", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelectorAll('#home_added .home-song-row').length>0"));

        const home = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(), addedTracks:document.querySelectorAll('#home_added .home-song-row').length, width:document.body.scrollWidth, viewport:innerWidth}))()`);
        assert.equal(home.title, "Home");
        assert.ok(home.addedTracks > 0, "Home should render imported synthetic tracks");
        assert.ok(home.width <= home.viewport + 1, `desktop page overflows horizontally: ${JSON.stringify(home)}`);

        await cdp.evaluate("document.querySelector('#home_configure').click()");
        await waitFor("Home customization dialog", async () => await cdp.evaluate("!document.querySelector('#home_preferences_modal').hidden && document.querySelectorAll('#home_section_options [data-home-enabled]').length===9"));
        await cdp.evaluate("(()=>{document.querySelector('#home_section_options [data-home-move=favorites]')?.click();const section=document.querySelector('#home_section_options [data-home-enabled=recently_added]');section.checked=false;section.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('#home_preferences_save').click()})()");
        await waitFor("saved Home layout", async () => await cdp.evaluate("document.querySelector('#home_preferences_modal').hidden && document.querySelector('[data-home-section=recently_added]').hidden && document.querySelector('[data-home-section=favorites]').style.order==='0' && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const savedHomePreferences = await (await fetch(`${base}/api/preferences`, { headers: { cookie } })).json();
        assert.ok(!savedHomePreferences.home_sections.includes("recently_added"), "disabled Home sections should persist to the server");
        assert.equal(savedHomePreferences.home_sections[0], "favorites", "Home section ordering should persist to the server");
        await cdp.evaluate("document.querySelector('#home_configure').click()");
        await waitFor("Home collection rule customization", async () => await cdp.evaluate("!document.querySelector('#home_preferences_modal').hidden && !!document.querySelector('#home_section_options [data-home-rule=frequently_played]')"));
        await cdp.evaluate("document.querySelector('#home_section_options [data-home-rule=frequently_played]').click()");
        await waitFor("Home rule editor", async () => await cdp.evaluate("!document.querySelector('#smart_modal').hidden && document.querySelector('#smart_modal_title').textContent.includes('Frequently played')"));
        await cdp.evaluate("(()=>{const row=document.querySelector('#smart_rules .smart-rule-condition');const field=row.querySelector('.smart-rule-field');field.value='title';field.dispatchEvent(new Event('change',{bubbles:true}));row.querySelector('.smart-rule-value').value='Browser Fixture 02';document.querySelector('#smart_preview').click()})()");
        await waitFor("Home rule preview", async () => await cdp.evaluate("document.querySelector('#smart_preview_result').textContent.includes('matching tracks')"));
        await cdp.evaluate("document.querySelector('#smart_modal_save').click()");
        await waitFor("Home rule added to draft", async () => await cdp.evaluate("document.querySelector('#smart_modal').hidden && !document.querySelector('#home_preferences_modal').hidden"));
        await cdp.evaluate("document.querySelector('#home_preferences_save').click()");
        await waitFor("Home rule preference saved", async () => await cdp.evaluate("document.querySelector('#home_preferences_modal').hidden && document.querySelector('#connection_details')?.dataset.phase==='ready'"));
        const homeRulePreferences = await (await fetch(`${base}/api/preferences`, { headers: { cookie } })).json();
        assert.equal(homeRulePreferences.home_rules.frequently_played.rules[0].field, "title");
        assert.equal(homeRulePreferences.home_rules.frequently_played.rules[0].value, "Browser Fixture 02", "edited Home collection rules should persist through the user workflow");

        await cdp.evaluate("document.querySelector('#nav_library').click()");
        await waitFor("Library navigation", async () => await cdp.evaluate("!document.querySelector('#view_library').hidden"));
        const library = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(), rows:document.querySelectorAll('#library_content tbody tr').length, overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(library.title, "Library");
        assert.equal(library.rows, 12, "Library table should render all imported tracks");
        assert.ok(library.overflow <= 1, `Library page overflows horizontally: ${JSON.stringify(library)}`);
        await cdp.evaluate("document.querySelector('#library_play_all').click()");
        await waitFor("real streamed playback", async () => await cdp.evaluate("!document.querySelector('#audio').paused && document.querySelector('#audio').readyState>=2 && document.querySelector('#audio').currentTime>0.1"));
        const firstPlayingTitle = await cdp.evaluate("document.querySelector('#np_title').textContent.trim()");
        await cdp.evaluate("document.querySelector('#btn_next').click()");
        await waitFor("online Next playback transition", async () => await cdp.evaluate(`!document.querySelector('#audio').paused && document.querySelector('#np_title').textContent.trim()!==${JSON.stringify(firstPlayingTitle)} && document.querySelector('#audio').readyState>=2`));
        const playbackTransition = await cdp.evaluate("({title:document.querySelector('#np_title').textContent.trim(),paused:document.querySelector('#audio').paused,readyState:document.querySelector('#audio').readyState})");
        await cdp.evaluate("document.querySelector('#btn_stop').click()");
        await cdp.evaluate("(()=>{window.prompt=()=> 'Smoke destination';document.querySelector('#btn_new_collection').click()})()");
        await waitFor("new collection destination", async () => await cdp.evaluate("document.querySelectorAll('#import_destination option').length===2 && [...document.querySelectorAll('#import_destination option')].some(option=>option.textContent==='Smoke destination')"));
        const destinationCollectionId = await cdp.evaluate("document.querySelector('#import_destination').value");
        const collectionScope = await cdp.evaluate("({options:document.querySelectorAll('#library_scope option').length,scope:document.querySelector('#library_scope').value,destinations:document.querySelectorAll('#import_destination option').length})");
        assert.equal(collectionScope.options, 3, "All music and both readable collections should be available scopes");
        assert.equal(collectionScope.destinations, 2, "both owned collections should be valid import destinations");
        await cdp.evaluate("(()=>{const select=document.querySelector('#library_scope');select.value=select.options[1].value;select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length"), 12, "selecting the user's collection should retain its authorized tracks");
        const linkedFixture = Buffer.from(wavFixture(0)).toString("base64");
        await cdp.evaluate(`(()=>{const select=document.querySelector('#import_destination');select.value=select.options[1].value;select.dispatchEvent(new Event('change',{bubbles:true}));const binary=atob('${linkedFixture}');const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));const file=new File([bytes],'Linked existing track.wav',{type:'audio/wav'});const transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("existing track added to destination collection", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_result_text')?.textContent.includes('1 existing tracks added to destination')"));
        const destinationImportSummary = await cdp.evaluate("document.querySelector('#import_result_text').textContent.trim()");
        const destinationLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        const destinationScope = (destinationLibrary.collections || []).find(collection => collection.id === destinationCollectionId);
        assert.equal(destinationLibrary.collections.find(collection => collection.id === "private:" + apiLibrary.context.user_id).source_ids.length, 12, "the original collection should retain all tracks");
        assert.equal(destinationScope.source_ids.length, 1, "the new collection should reference the deduplicated track");
        assert.equal(Object.keys(destinationLibrary.songs).length, 12, "adding another collection reference must not duplicate a logical track");
        await cdp.evaluate(`(()=>{const select=document.querySelector('#library_scope');select.value='${destinationCollectionId}';select.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        assert.equal(await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length"), 1, "the destination scope should contain the existing deduplicated track");
        await cdp.evaluate("(()=>{const select=document.querySelector('#library_scope');select.value='';select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await cdp.evaluate("(()=>{const input=document.querySelector('#library_column_album');input.checked=false;input.dispatchEvent(new Event('change',{bubbles:true}))})()");
        assert.equal(await cdp.evaluate("document.querySelector('th[data-library-column=album]').hidden"), true, "column preferences should hide the selected table column");
        await cdp.evaluate("document.querySelector('#library_columns_reset').click()");
        assert.equal(await cdp.evaluate("document.querySelector('th[data-library-column=album]').hidden"), false, "reset should restore default columns");

        const skipConflictFixture = Buffer.from(wavFixture(31)).toString("base64");
        await cdp.evaluate(`(() => {window.confirm=message=>{window.__conflictPrompt=message;return false};const binary=atob('${skipConflictFixture}');const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));const file=new File([bytes],'Browser Fixture 01.wav',{type:'audio/wav'});const transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("skipped filename conflict import", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_result_text')?.textContent.includes('1 same-name conflicts skipped')"));
        const conflictSkip = await cdp.evaluate("({prompt:window.__conflictPrompt,summary:document.querySelector('#import_result_text').textContent.trim()})");
        assert.ok(conflictSkip.prompt.includes("Choose OK to keep"), "conflict prompt should explain both keep and skip choices");
        assert.equal((await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs && Object.keys((await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs).length, 12, "skipping a conflict must preserve the existing library");

        const keepConflictFixture = Buffer.from(wavFixture(32)).toString("base64");
        await cdp.evaluate(`(() => {window.confirm=()=>true;const binary=atob('${keepConflictFixture}');const bytes=Uint8Array.from(binary,ch=>ch.charCodeAt(0));const file=new File([bytes],'Browser Fixture 01.wav',{type:'audio/wav'});const transfer=new DataTransfer();transfer.items.add(file);const input=document.querySelector('#import_music_files');Object.defineProperty(input,'files',{configurable:true,value:transfer.files});input.dispatchEvent(new Event('change',{bubbles:true}))})()`);
        await waitFor("kept filename conflict import", async () => await cdp.evaluate("document.querySelector('#import_result')?.dataset.phase==='done' && document.querySelector('#import_result_text')?.textContent.includes('1 tracks imported')"));
        const keptFilenameConflicts = (await (await fetch(`${base}/api/library`, { headers: { cookie } })).json()).songs;
        assert.equal(Object.keys(keptFilenameConflicts).length, 13, "choosing keep should preserve both distinct recordings");

        await cdp.evaluate("document.querySelector('#library_content tbody tr button[data-action=more]').click()");
        await waitFor("track action menu", async () => await cdp.evaluate("!document.querySelector('#row_menu').hidden && document.querySelector('#row_menu [data-act=tags]')"));
        await cdp.evaluate("document.querySelector('#row_menu [data-act=tags]').click()");
        await waitFor("personal tag editor", async () => await cdp.evaluate("!document.querySelector('#tags_modal').hidden"));
        await cdp.evaluate("(() => {document.querySelector('#tags_modal_input').value='Road trip, mellow, ROAD TRIP';document.querySelector('#tags_modal_save').click()})()");
        await waitFor("saved personal tags", async () => await cdp.evaluate("document.querySelector('#library_content tbody tr .t-sub')?.textContent.includes('Road trip, mellow')"));
        const taggedTrackId = await cdp.evaluate("document.querySelector('#library_content tbody tr button[data-action=more]').dataset.video");
        const taggedLibrary = await (await fetch(`${base}/api/library`, { headers: { cookie } })).json();
        const savedTags = taggedLibrary.track_tags?.[taggedTrackId] || [];
        assert.deepEqual(savedTags, ["Road trip", "mellow"], "tag editor should normalize and deduplicate personal tags");
        await cdp.evaluate("(() => {const search=document.querySelector('#search');search.value='mellow';search.dispatchEvent(new Event('input',{bubbles:true}))})()");
        await waitFor("tag-aware Library search", async () => await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length===1 && document.querySelector('#library_content tbody tr .t-sub')?.textContent.includes('mellow')"));
        const tagSearchRows = await cdp.evaluate("document.querySelectorAll('#library_content tbody tr').length");
        assert.equal(tagSearchRows, 1, "search should find a track through its personal tag");
        await cdp.evaluate("(() => {const search=document.querySelector('#search');search.value='';search.dispatchEvent(new Event('input',{bubbles:true}))})()");

        await cdp.evaluate("document.querySelector('#nav_playlists').click()");
        await waitFor("playlist overview", async () => await cdp.evaluate("!document.querySelector('#view_playlists').hidden && document.querySelectorAll('#playlist_list .list-row').length >= 2"));
        const playlistRows = await cdp.evaluate(`Array.from(document.querySelectorAll('#playlist_list .list-row')).map(row=>row.dataset.playlistId)`);
        assert.ok(playlistRows.length >= 2, "manual and smart playlists should both render");

        await cdp.evaluate("document.querySelector('#btn_new_smart_playlist').click()");
        await waitFor("smart playlist rule editor", async () => await cdp.evaluate("!document.querySelector('#smart_modal').hidden && document.querySelector('#smart_rules .smart-rule-group')"));
        await cdp.evaluate("(()=>{document.querySelector('#smart_name').value='Chrome nested';const root=document.querySelector('#smart_rules .smart-rule-group');root.querySelector('.smart-rule-condition button').click();[...root.querySelectorAll('.smart-rule-group-controls button')].find(button=>button.textContent.trim()==='Add group').click();const groups=document.querySelectorAll('#smart_rules .smart-rule-group');const nested=groups[1];nested.querySelector('.smart-rule-logic').value='or';nested.querySelector('.smart-rule-logic').dispatchEvent(new Event('change',{bubbles:true}));const add=[...nested.querySelectorAll('.smart-rule-group-controls button')].find(button=>button.textContent.trim()==='Add condition');add.click();add.click();const rows=nested.querySelectorAll('.smart-rule-condition');rows[0].querySelector('.smart-rule-field').value='title';rows[0].querySelector('.smart-rule-field').dispatchEvent(new Event('change',{bubbles:true}));rows[0].querySelector('.smart-rule-value').value='Browser Fixture 02';rows[1].querySelector('.smart-rule-field').value='album';rows[1].querySelector('.smart-rule-field').dispatchEvent(new Event('change',{bubbles:true}));rows[1].querySelector('.smart-rule-value').value='never-match-smoke'})()");
        await cdp.evaluate("document.querySelector('#smart_preview').click()");
        try {
            await waitFor("smart playlist rule preview", async () => await cdp.evaluate("!document.querySelector('#smart_preview_result').hidden && document.querySelector('#smart_preview_result').textContent.includes('matching tracks')"));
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
        await waitFor("named manual playlist builder", async () => await cdp.evaluate("!document.querySelector('#playlist_builder').hidden && document.querySelector('#playlist_title')?.textContent.trim()==='Browser named copy' && document.querySelectorAll('#builder_current .builder-current-row').length===13 && !document.querySelector('#playlist_builder_close').disabled"));
        const builder = await cdp.evaluate("({title:document.querySelector('#playlist_title').textContent.trim(), tracks:document.querySelectorAll('#builder_current .builder-current-row').length})");
        assert.equal(builder.title, "Browser named copy");
        assert.equal(builder.tracks, 13, "the builder should include the kept distinct same-name recording");
        await cdp.evaluate("document.querySelector('#playlist_builder_close').click()");

        // Exercise the regular manual playlist builder against the live rendered
        // page and isolated API, not only the smart-playlist conversion snapshot.
        await cdp.evaluate(`(()=>{const row=[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Smoke manual'));row?.querySelector('.list-item')?.click()})()`);
        await waitFor("empty manual playlist selection", async () => await cdp.evaluate("document.querySelector('#playlist_title')?.textContent.trim()==='Smoke manual' && document.querySelector('#btn_build_playlist')"));
        const manualPlaylistId = await cdp.evaluate("[...document.querySelectorAll('#playlist_list .list-row')].find(item=>item.innerText.includes('Smoke manual'))?.dataset.playlistId");
        assert.ok(manualPlaylistId, "the manual playlist should have a stable ID in the overview");
        await cdp.evaluate("document.querySelector('#btn_build_playlist').click()");
        try {
            await waitFor("manual playlist builder load", async () => await cdp.evaluate("!document.querySelector('#playlist_builder').hidden && document.querySelectorAll('#builder_available .builder-track-row').length===13 && document.querySelectorAll('#builder_current .builder-current-row').length===0 && !document.querySelector('#builder_select_available').disabled"));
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
        await waitFor("builder search reset", async () => await cdp.evaluate("document.querySelectorAll('#builder_available .builder-track-row').length===13"));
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
        await waitFor("selected playlist track removal", async () => await cdp.evaluate("document.querySelectorAll('#builder_current .builder-current-row').length===1 && document.querySelector('#builder_status').textContent.includes('1 tracks removed')"));
        const savedManualPlaylist = await (await fetch(`${base}/api/playlist/local/${encodeURIComponent(manualPlaylistId)}`, { headers: { cookie } })).json();
        assert.equal(savedManualPlaylist.tracks.length, 1, "the UI removal should leave exactly one saved track in the server playlist");
        assert.deepEqual(savedManualPlaylist.tracks.map(track => track.video_id), manualBuilderState.slice(1), "the server should retain the track that was not selected for removal");
        await cdp.evaluate("document.querySelector('#playlist_builder_done').click()");

        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await waitFor("Statistics activity", async () => await cdp.evaluate("!document.querySelector('#view_stats').hidden && document.querySelector('#stat_total_plays').textContent.trim()==='1' && document.querySelector('#stat_chart_detail')"));
        await cdp.evaluate("(()=>{const metric=document.querySelector('#stat_metric');metric.value='plays';metric.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("play-count rankings refresh", async () => await cdp.evaluate("document.querySelector('#stat_metric').value==='plays' && document.querySelectorAll('#stat_top_songs .stat-row').length===1"));
        const stats30d = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(),period:document.querySelector('#stat_period').value,status:document.querySelector('#stat_activity_status').textContent.trim(),plays:document.querySelector('#stat_total_plays').textContent.trim(),tracks:document.querySelectorAll('#stat_top_songs .stat-row').length,bars:document.querySelectorAll('#stat_daily_listening .stat-chart-bar').length,overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(stats30d.title, "Statistics");
        assert.equal(stats30d.period, "30d");
        assert.equal(stats30d.plays, "1");
        assert.equal(stats30d.tracks, 1, "only the recorded played session should appear in play-count rankings; short transitions do not become plays");
        assert.equal(stats30d.bars, 30, "the daily trend should render the complete date window");
        assert.ok(stats30d.overflow <= 1, `Statistics page overflows horizontally: ${JSON.stringify(stats30d)}`);
        await cdp.evaluate("(() => {const period=document.querySelector('#stat_period');period.value='12m';period.dispatchEvent(new Event('change',{bubbles:true}))})()");
        await waitFor("monthly statistics refresh", async () => await cdp.evaluate("document.querySelector('#stat_period').value==='12m' && document.querySelector('#stat_trend_title').textContent.includes('last 12 months') && document.querySelector('#stat_chart_detail') && document.querySelector('#stat_total_plays').textContent.trim()==='1'"));
        await cdp.evaluate("(() => {const metric=document.querySelector('#stat_metric');metric.value='plays';metric.dispatchEvent(new Event('change',{bubbles:true}))})()");
        const stats12m = await cdp.evaluate(`(() => ({period:document.querySelector('#stat_period').value,title:document.querySelector('#stat_trend_title').textContent.trim(),metric:document.querySelector('#stat_metric').value,bars:document.querySelectorAll('#stat_daily_listening .stat-chart-bar').length,overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(stats12m.period, "12m");
        assert.equal(stats12m.metric, "plays");
        assert.equal(stats12m.bars, 12, "the monthly trend should render twelve calendar months");
        assert.ok(stats12m.overflow <= 1, `monthly Statistics page overflows horizontally: ${JSON.stringify(stats12m)}`);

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
        await waitFor("administrator Settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && document.querySelector('#account_identity')?.textContent.includes('browser-test') && document.querySelector('#account_devices')?.children.length>0 && !document.querySelector('#settings_tab_server').hidden"));
        const adminSettings = await cdp.evaluate(`(() => ({title:document.querySelector('#view_title')?.textContent.trim(),serverHidden:document.querySelector('#settings_tab_server').hidden,adminPanelHidden:document.querySelector('#admin_accounts_panel').hidden}))()`);
        assert.equal(adminSettings.title, "Settings");
        assert.equal(adminSettings.serverHidden, false, "administrators should see server settings");
        assert.equal(adminSettings.adminPanelHidden, false, "administrators should see account administration");
        await cdp.evaluate(`(()=>{document.querySelector('#server_storage_global_limit').value='128';document.querySelector('[data-storage-user-limit]').value='64';document.querySelector('#server_storage_save').click()})()`);
        await waitFor("administrator storage limits saved", async () => await cdp.evaluate("document.querySelector('#server_storage_status')?.textContent.includes('Storage limits saved') && document.querySelector('#server_storage_summary')?.textContent.includes('Managed music on server')"));
        const adminStorage = await cdp.evaluate(`(()=>({summary:document.querySelector('#server_storage_summary').textContent,globalLimit:document.querySelector('#server_storage_global_limit').value,accountRows:document.querySelectorAll('#server_storage_accounts [data-storage-user-limit]').length,accountLimit:document.querySelector('[data-storage-user-limit]')?.value}))()`);
        assert.match(adminStorage.summary,/deduplication/i);
        assert.equal(adminStorage.globalLimit,"128");
        assert.equal(adminStorage.accountRows,1);
        assert.equal(adminStorage.accountLimit,"64");
        await cdp.evaluate("document.querySelector('#settings_tab_appearance').click()");
        await waitFor("Appearance settings tab", async () => await cdp.evaluate("!document.querySelector('#settings_panel_appearance').hidden"));
        await cdp.evaluate("(()=>{const select=document.querySelector('#settings_density');select.value='compact';select.dispatchEvent(new Event('change',{bubbles:true}))})()");
        const appearance = await cdp.evaluate(`(() => ({selected:document.querySelector('#settings_tab_appearance').getAttribute('aria-selected'),controls:document.querySelectorAll('#settings_panel_appearance button').length,density:document.body.dataset.density,preference:Object.keys(localStorage).find(key=>key.startsWith('sp_lite_density:')),overflow:document.body.scrollWidth-innerWidth}))()`);
        assert.equal(appearance.selected, "true");
        assert.equal(appearance.controls, 2);
        assert.equal(appearance.density, "compact", "density selection should update the rendered interface");
        assert.ok(appearance.preference?.startsWith("sp_lite_density:"), "density should persist under the signed-in account key");
        assert.ok(appearance.overflow <= 1, `Appearance settings overflow: ${JSON.stringify(appearance)}`);
        await cdp.evaluate("document.querySelector('#settings_tab_playback').click()");
        await waitFor("smart shuffle settings", async () => await cdp.evaluate("!document.querySelector('#settings_panel_playback').hidden"));
        const smartShuffle = await cdp.evaluate(`(() => {const options=[...document.querySelectorAll('#settings_panel_playback fieldset.settings-smart-shuffle input[type=checkbox]')];options[1].checked=true;options[1].dispatchEvent(new Event('change',{bubbles:true}));let seed=17;const ordered=MusicShell.intelligentShuffle([{id:'a1',artist:'A'},{id:'a2',artist:'A'},{id:'b',artist:'B'},{id:'c',artist:'C'}],{avoidSameArtist:true},()=>((seed=seed*48271%2147483647)/2147483647));const key=Object.keys(localStorage).find(value=>value.startsWith('sp_smart_shuffle:'));return {controls:options.length,key,saved:localStorage.getItem(key),order:ordered.map(row=>row.artist)}})()`);
        assert.equal(smartShuffle.controls, 4, "browser Playback settings should expose all smart-shuffle options");
        assert.ok(smartShuffle.key?.startsWith("sp_smart_shuffle:"), "smart-shuffle settings should use an account-scoped key");
        assert.match(smartShuffle.saved, /"favorFavorites":true/);
        assert.equal(smartShuffle.order.some((artist,index)=>index>0&&artist.trim().toLowerCase()===smartShuffle.order[index-1].trim().toLowerCase()), false, "smart shuffle should space artists whenever a valid ordering exists");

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
        await cdp.send("Network.setCookie", { name: "session", value: readerCookie.slice("session=".length), url: base, httpOnly: true, sameSite: "Lax" });
        await cdp.send("Page.navigate", { url: base });
        await waitFor("regular account session", async () => await cdp.evaluate("document.querySelector('#connection_details')?.dataset.phase==='ready' && document.querySelector('#nav_account')"));
        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("regular-user access settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && document.querySelector('#account_identity')?.textContent.includes('browser-reader') && document.querySelector('#account_devices')?.children.length>0 && document.querySelector('#settings_tab_server').hidden"));
        const regularSettings = await cdp.evaluate(`(() => ({username:document.querySelector('#account_identity').textContent.trim(),serverHidden:document.querySelector('#settings_tab_server').hidden,adminPanelHidden:document.querySelector('#admin_accounts_panel').hidden,ownStorageVisible:!!document.querySelector('#account_storage_usage')?.textContent.trim(),adminStorageRows:document.querySelectorAll('#server_storage_accounts [data-storage-user-limit]').length}))()`);
        assert.equal(regularSettings.serverHidden, true, "regular users must not see admin server settings");
        assert.equal(regularSettings.adminPanelHidden, true, "regular users must not see account administration");
        assert.equal(regularSettings.ownStorageVisible,true,"regular users should see their own storage allowance");
        assert.equal(regularSettings.adminStorageRows,0,"regular sessions must not retain other accounts' quota details");
        await cdp.evaluate("document.querySelector('#nav_stats').click()");
        await waitFor("account-isolated empty listening history", async () => await cdp.evaluate("!document.querySelector('#view_stats').hidden && document.querySelector('#stat_activity_status')?.textContent.includes('No recorded listening events')"));
        const emptyReaderStats = await cdp.evaluate(`(() => ({plays:document.querySelector('#stat_total_plays').textContent.trim(),tracks:document.querySelectorAll('#stat_top_songs .stat-row').length,recent:document.querySelector('#stat_recent').textContent.trim()}))()`);
        assert.equal(emptyReaderStats.plays, "0");
        assert.equal(emptyReaderStats.tracks, 0, "another account must not see the administrator's listening history");

        await cdp.send("Emulation.setDeviceMetricsOverride", { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
        await sleep(250);
        const mobile = await cdp.evaluate(`({width:document.body.scrollWidth,viewport:innerWidth,rail:document.querySelector('#navigation_rail')?.getBoundingClientRect().width,player:document.querySelector('#playback_bar')?.getBoundingClientRect().width})`);
        assert.ok(mobile.width <= mobile.viewport + 1, `mobile page overflows horizontally: ${JSON.stringify(mobile)}`);
        await cdp.evaluate("document.querySelector('#nav_account').click()");
        await waitFor("mobile Account settings", async () => await cdp.evaluate("!document.querySelector('#view_account').hidden && !document.querySelector('#settings_tab_playback').hidden"));
        await cdp.evaluate("document.querySelector('#settings_tab_playback').click()");
        await waitFor("mobile Playback settings", async () => await cdp.evaluate("!document.querySelector('#settings_panel_playback').hidden && document.querySelector('#settings_audio_band_16000')"));
        const mobileAudioSettings = await cdp.evaluate("({width:document.body.scrollWidth,viewport:innerWidth,bands:document.querySelector('#settings_panel_playback').scrollWidth})");
        assert.ok(mobileAudioSettings.width <= mobileAudioSettings.viewport + 1, `mobile audio settings overflow: ${JSON.stringify(mobileAudioSettings)}`);
        assert.equal(cdp.exceptions.length, 0, `browser JavaScript exceptions: ${cdp.exceptions.join("; ")}`);

        console.log(JSON.stringify({ browser: path.basename(chrome), tracks: 12, apiHomeCounts: apiStats.home_collection_counts, desktop: home, savedHomePreferences: savedHomePreferences.home_sections, homeRule: homeRulePreferences.home_rules.frequently_played.rules[0], library, playbackTransition, naturalTransition, browserEffects, browserCrossfade, pausedDuringFade, crossfadeQueueEdit, collectionDestination: { importedReference: destinationImportSummary, sourceTracks: destinationScope.source_ids.length, uniqueCatalogTracks: Object.keys(destinationLibrary.songs).length }, filenameConflicts: { skipPrompt: conflictSkip.prompt, skipSummary: conflictSkip.summary, keptDistinctTracks: Object.keys(keptFilenameConflicts).length }, tags: { assigned: savedTags, searchRows: tagSearchRows, otherAccountTags: readerTags.length }, playlistRows, nestedSmart: { logic: nestedSmart.rules.rules[0].logic, conditions: nestedSmart.rules.rules[0].rules.length, editedValue: nestedSmart.rules.rules[0].rules[1].value }, builder, manualBuilder: { searchedRows: searchedBuilderRows, playlist: savedManualPlaylist }, statistics: { last30Days: stats30d, last12Months: stats12m, otherAccount: emptyReaderStats }, adminSettings, regularSettings, appearance, mobile, mobileAudioSettings, exceptions: cdp.exceptions.length }, null, 2));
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
