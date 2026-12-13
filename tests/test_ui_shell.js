"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const ui = require("../static/ui-shell.js");
const browserAudio = require("../static/browser-audio.js");
const html = fs.readFileSync(path.join(__dirname,"../templates/library.html"),"utf8");

test("desktop and compact layout preserve a usable workspace",()=>{
    for (const width of [1180,1366,1920]) {
        const g=ui.geometry(width,{railWidth:340,queueWidth:440});
        assert.ok(width-g.railTrack-g.queueTrack>=420);
    }
    assert.equal(ui.geometry(1920,{}).railTrack,212);
    assert.equal(ui.geometry(1920,{}).queueTrack,276);
    const collapsed=ui.geometry(1366,{railCollapsed:true,queueOpen:false});
    assert.equal(collapsed.railTrack,60); assert.equal(collapsed.queueTrack,0);
    const narrow=ui.geometry(390,{});
    assert.equal(narrow.railTrack,0); assert.equal(narrow.railVisible,false);
    assert.equal(ui.geometry(390,{}, {rail:true}).railVisible,true);
    const compact=ui.geometry(800,{}, {queue:true});
    assert.equal(compact.queueVisible,true); assert.equal(compact.queueTrack,0);
});
test("preferences clamp invalid panel sizes",()=>{
    assert.deepEqual(ui.normalizePreferences(null),{railWidth:212,queueWidth:276,railCollapsed:false,queueOpen:true});
    assert.equal(ui.normalizePreferences({railWidth:999}).railWidth,340);
    assert.equal(ui.normalizePreferences({queueWidth:1}).queueWidth,260);
});
test("website component styles resolve their visual tokens",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(css,/--rail-track,212px/);
    assert.match(css,/--queue-track,276px/);
    assert.doesNotMatch(css,/var\(--(?:text|border|panel|content)(?:\s*,|\s*\))/,"production styles must use declared design tokens instead of legacy color tokens");
});
test("shared Settings category rows escape labels and use the shared icon family",()=>{
    assert.match(ui.settingRow({id:"category",icon:"music",label:"Playback <&>",description:"Audio settings",action:"playback"}),/class="setting-row settings-category"/);
    assert.match(ui.settingRow({id:"category",icon:"music",label:"Playback <&>",description:"Audio settings",action:"playback"}),/Playback &lt;&amp;&gt;/);
    assert.match(ui.settingRow({id:"category",icon:"music",label:"Playback",description:"Audio settings",action:"playback"}),/data-settings-action="playback"/);
});
test("shared count labels use clear singular and plural forms",()=>{
    assert.equal(ui.countLabel(0,"track"),"0 tracks");
    assert.equal(ui.countLabel(1,"track"),"1 track");
    assert.equal(ui.countLabel(112,"track"),"112 tracks");
    assert.equal(ui.countLabel(1,"playlist","playlists"),"1 playlist");
    assert.equal(ui.countLabel(2,"collection"),"2 collections");
});
test("count ranges avoid repeating the unit for complete and filtered libraries",()=>{
    assert.equal(ui.countRangeLabel(112,112,"track"),"112 tracks");
    assert.equal(ui.countRangeLabel(1,112,"track"),"1 of 112 tracks");
    assert.equal(ui.countRangeLabel(1,1,"track"),"1 track");
});
test("duration totals disclose unknown track coverage instead of counting it as zero",()=>{
    const summary=ui.durationSummary([
        {duration_seconds:60},{duration_seconds:150},{duration_seconds:0},{duration_seconds:null}
    ]);
    assert.deepEqual(summary,{totalSeconds:210,knownTracks:2,unknownTracks:2,totalTracks:4,label:"3:30 known · Duration missing for 2 tracks"});
    assert.equal(ui.durationSummary([{duration_seconds:0}]).label,"Duration unknown for 1 track");
    assert.equal(ui.durationSummary([]).label,"—");
    assert.equal(ui.formatDuration(0),"—");
    assert.equal(ui.formatDuration(61),"1:01");
});
test("shared TrackIdentity escapes text and labels unknown metadata",()=>{
    assert.equal(ui.trackIdentity("<Song & more>",""),'<span class="track-identity"><strong class="track-identity-title">&lt;Song &amp; more&gt;</strong><small class="track-identity-artist">Unknown artist</small></span>');
});
test("statistics chart axes use compact durations without changing precise labels",()=>{
    assert.equal(ui.statAxisDuration(3600000),"1h");
    assert.equal(ui.statAxisDuration(1800000),"30m");
    assert.equal(ui.statAxisDuration(90000),"1m");
    assert.equal(ui.statAxisDuration(0),"0s");
    assert.equal(ui.statDuration(3600000),"1 h 0 min");
    assert.equal(ui.statAxisCeiling(5000),60000,"a quiet chart should still have a readable one-minute scale");
    assert.equal(ui.statAxisCeiling(120000),120000,"a two-minute day should use a two-minute scale");
    assert.equal(ui.statAxisCeiling(45*60000),45*60000,"moderate activity should retain its quarter-hour steps");
    assert.equal(ui.statAxisCeiling(13*3600000),18*3600000,"long listening ranges should use six-hour steps");
});
test("connection states distinguish unavailability from a real empty library",()=>{
    assert.match(ui.connectionPresentation("unreachable",false)[1],/not been loaded/);
    assert.match(ui.connectionPresentation("unreachable",true)[1],/last loaded/);
    assert.match(ui.connectionPresentation("auth",false)[0],/Sign in/);
    assert.match(ui.connectionPresentation("forbidden",false)[0],/Access denied/);
});
test("actual inline browser script parses and IDs remain unique",()=>{
    const script=html.match(/<script>([\s\S]*?)<\/script>/)[1];
    assert.doesNotThrow(()=>new Function(script));
    const ids=[...html.matchAll(/\sid=["']([^"']+)["']/g)].map(m=>m[1]);
    assert.equal(ids.length,new Set(ids).size);
    for(const m of html.matchAll(/(?:\$|querySelector(?:All)?)\(\s*["']#([A-Za-z][\w-]*)["']/g)) assert.ok(m[1].endsWith("_")?ids.some(id=>id.startsWith(m[1])):ids.includes(m[1]),m[1]);
    assert.equal((html.match(/<audio id="audio"/g)||[]).length,1);
});
test("approved shell bindings and distinct playlist search are present",()=>{
    for(const id of ["nav_favorites","pinned_shortcuts","btn_toggle_rail","btn_toggle_inspector","btn_open_audio_studio","btn_close_inspector","inspector_tab_now","inspector_tab_queue","inspector_tab_audio","inspector_view_now","inspector_view_queue","inspector_view_audio","rail_resize","queue_resize","connection_details","library_state_panel","playlist_search","playlist_owner_chips","playlist_owner_filter","btn_toggle_playlist_visibility","library_scope","library_column_album","library_column_plays","library_column_duration","library_columns_reset","settings_tab_connection","settings_panel_connection","settings_connection_server","settings_connection_transport","settings_connection_status","settings_connection_message","settings_connection_last_success","settings_connection_retry","settings_connection_retry_status","settings_density","settings_audio_eq_enabled","settings_audio_normalization","settings_audio_reset","settings_audio_band_60","settings_audio_band_250","settings_audio_band_1000","settings_audio_band_4000","settings_audio_band_16000","account_open_admin","view_admin","admin_tab_overview","admin_tab_storage","admin_tab_users","admin_tab_sharing","admin_tab_backups","admin_tab_diagnostics","admin_panel_overview","admin_panel_storage","admin_panel_users","admin_panel_sharing","admin_panel_backups","admin_panel_diagnostics","admin_run_diagnostics","admin_diagnostics_results","admin_share_submit","admin_share_user_select","account_share_submit","account_storage_usage","server_storage_summary","server_storage_global_limit","server_storage_accounts","server_storage_save"]) assert.match(html,new RegExp('id="'+id+'"'));
    assert.match(html,/<section class="view page-frame admin-workspace" id="view_admin"[\s\S]*?<form id="create_user_form"/);
    const accountStart=html.indexOf('id="settings_panel_account"'),adminStart=html.indexOf('id="view_admin"');
    assert.ok(accountStart>=0&&adminStart>accountStart);
    assert.doesNotMatch(html.slice(accountStart,adminStart),/create_user_form|server_storage|server_backup/);
    assert.doesNotMatch(html,/id="settings_tab_server"/);
    assert.match(html,/Your storage allowance/);
    assert.match(html,/unique music files first contributed/);
    assert.ok(html.includes('playPlaylistRows(data,rows,rows[idx].video_id)'));
    assert.ok(!html.includes("setInspectorHidden("));
});
test("desktop navigation follows the approved core, collections and utility groups",()=>{
    const core=html.slice(html.indexOf('<nav class="rail-nav">'),html.indexOf('</nav>',html.indexOf('<nav class="rail-nav">')));
    const order=["nav_home","nav_library","nav_playlists","nav_stats"].map(id=>core.indexOf(`id="${id}"`));
    assert.ok(order.every((index,indexOf)=>index>=0&&(indexOf===0||index>order[indexOf-1])));
    const collections=html.indexOf('<div class="rail-shortcuts">');
    const utilities=html.indexOf('<nav class="rail-utility-nav"');
    assert.ok(collections>=0&&utilities>collections);
    assert.match(html.slice(collections,utilities),/Your collections[\s\S]*id="nav_favorites"[\s\S]*id="pinned_shortcuts_heading"[\s\S]*>Playlists</);
    assert.match(html.slice(utilities,html.indexOf('</nav>',utilities)),/id="nav_import"[\s\S]*id="nav_account"/);
    assert.match(html,/heading\.hidden = !allPlaylists\.some\(playlist => playlist\.pinned\)/);
});
test("desktop shell separates global music search from Library-only filtering",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/<button class="global-search-trigger" id="btn_global_search"[^>]*>[^<]*<span class="global-search-icon"[^>]*><\/span><span>Search your music<\/span><kbd>Ctrl K<\/kbd>/);
    assert.match(html,/<section class="view page-frame" id="view_library"[\s\S]*?<form class="cmd-search library-local-search" id="cmd_search_wrap"[^>]*>[\s\S]*?id="search"[^>]*placeholder="Find in library/);
    assert.match(css,/--header-search-max:420px; --library-search-width:220px/);
    assert.match(css,/\.app-console\[data-view=library\] \.library-local-search/);
    assert.match(css,/\.global-search-trigger \{[^}]*max-width:var\(--header-search-max\)/);
    assert.match(html,/document\.body\.dataset\.view = view/);
    assert.match(html,/\$\("#btn_global_search"\)\.addEventListener\("click"/);
    assert.match(html,/\$\("#cmd_search_wrap"\)\.addEventListener\("submit"/);
});
test("approved Home row contract uses shared vertical track rows without horizontal strips",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/<section class="view page-frame" id="view_home"/);
    assert.match(html,/home-quick-icon/);
    assert.match(css,/\.home-section \.home-track-list \{[^}]*display:grid[^}]*overflow:visible/);
    assert.match(css,/\.home-columns \{[^}]*grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/);
    assert.match(css,/\.home-columns > \[data-home-section=manual_playlists\][^}]*grid-column:1\/-1/);
    assert.match(css,/\.home-section \.home-track-list\.home-playlist-grid \{[^}]*grid-template-columns:repeat\(auto-fit,minmax/);
    assert.match(html,/MusicShell\.trackIdentity\(title,song\.artist\)/);
});
test("global Search track results reuse shared identity and artwork fallback",()=>{
    assert.match(html,/row\.className="global-search-track track-row track-row--search"/);
    assert.match(html,/main\.className="global-search-track-main track-row-main"/);
    assert.match(html,/MusicShell\.trackArtworkFallback\(\)\+MusicShell\.trackIdentity\(getSongTitle\(track\.video_id\),track\.artist\)/);
});
test("desktop Library table reuses shared TrackIdentity while retaining its metadata hooks",()=>{
    const shell=fs.readFileSync(path.join(__dirname,"../static/ui-shell.js"),"utf8");
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    const renderer=html.slice(html.indexOf("function renderSongs"),html.indexOf("function playLibraryRows"));
    for(const mode of ["tracks","artists","albums","tags"])assert.match(html,new RegExp(`data-library-browse-mode="${mode}"`));
    assert.match(html,/const browseMode=state\.homeCollection\?"tracks":state\.libraryBrowseMode/);
    assert.match(css,/\.library-browse-grid\s*\{[^}]*display:grid/);
    assert.match(css,/\.library-browse-labels\s*\{[^}]*display:grid/);
    assert.match(html,/<button class="btn btn-secondary btn-sm" type="button" id="library_import" hidden>Import music<\/button>/);
    assert.match(html,/\$\("#library_import"\)\.addEventListener\("click".*setView\("import"\)/);
    assert.match(html,/MusicShell\.trackIdentity\(title,\(t\.artist\|\|"Unknown artist"\).*\{title:"t-title",artist:"t-sub"\}\)/);
    assert.match(renderer,/class="rowcheck" data-index="\$\{idx\}" type="checkbox" aria-label="Select \$\{escapeHtml\(title\)\}"/);
    assert.match(shell,/function trackIdentity\(title, artist, classAliases = \{\}\)/);
    assert.doesNotMatch(renderer,/library-play-column/,"Library should not repeat a dedicated Play column");
    assert.match(renderer,/data-action="select"[\s\S]*double-click to play/);
    assert.match(renderer,/event\.ctrlKey\|\|event\.metaKey/);
    assert.match(renderer,/table\.addEventListener\("keydown"/);
    assert.match(renderer,/row\.addEventListener\("contextmenu"/);
});
test("queue, playlist builder and track rankings reuse shared TrackIdentity",()=>{
    assert.match(html,/MusicShell\.trackIdentity\(`\$\{idx\+1\}\. \$\{title\}`/);
    assert.equal((html.match(/MusicShell\.trackIdentity\(track\.title\|\|id/g)||[]).length,2,"both manual builder panes should use the shared identity");
    assert.match(html,/MusicShell\.trackIdentity\(name,detail/);
    assert.match(html,/MusicShell\.trackIdentity\(row\.title,\(row\.artist\|\|"Unknown artist"\)/);
});
test("personal and server settings reuse token-owned groups and rows",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/<details class="profile-menu" id="profile_menu">/);
    assert.match(html,/function renderProfileMenu\(\)[\s\S]*context\.role!=="admin"/);
    assert.match(css,/\.profile-menu-popover\s*\{[^}]*background:var\(--navigation\)/);
    assert.match(html,/class="panel settings-panel settings-group"/);
    assert.match(html,/id="settings_overview"/);
    assert.match(html,/MusicShell\.settingRow\(\{id:"settings_category_"\+tab/);
    assert.match(html,/\["playback","music","Playback"/);
    assert.match(html,/\["devices","device","Devices"/);
    assert.match(css,/--content-readable-max:860px/);
    assert.match(css,/\.settings-overview \{[^}]*max-width:var\(--content-readable-max\)/);
    assert.match(html,/class="account-row setting-row"/);
    assert.match(css,/\.settings-group \{[^}]*background:var\(--surface\)/);
    assert.match(css,/\.setting-row \{[^}]*border-top:1px solid var\(--line\)/);
});
test("playlist overview and details reuse collection tile and header owners",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/viewMode==="grid"\?" collection-tile"/);
    assert.match(html,/class="panel-header collection-header"/);
    assert.match(html,/class="playlist-detail-summary collection-summary"/);
    assert.match(html,/MusicShell\.trackIdentity\(title,t\.artist\|\|"Unknown artist"/);
    assert.match(css,/\.collection-tile\{[^}]*background:var\(--surface\)/);
});
test("shared playlist controls distinguish ownership and keep listeners read-only",()=>{
    assert.match(html,/data-playlist-owner-filter="all"/);
    assert.match(html,/data-playlist-owner-filter="mine"/);
    assert.match(html,/data-playlist-owner-filter="shared"/);
    assert.match(html,/const ownerLabel=pl\.is_owner===false\?`Shared by/);
    assert.match(html,/const isOwner=data\?\.is_owner!==false&&!data\?\.read_only/);
    assert.match(html,/!state\.currentPlaylistData\.read_only/);
    assert.match(html,/const visibility=data\.visibility==="shared"\?"private":"shared"/);
});
test("track actions reuse the shared token-owned action menu",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/class="menu action-menu" id="row_menu"/);
    assert.match(css,/\.action-menu \{[^}]*background:var\(--navigation\)/);
    assert.match(css,/\.action-menu \.menu-item \{[^}]*min-height:44px/);
});
test("website Import exposes per-file metadata override fields through shared styles",()=>{
    const css=fs.readFileSync(path.join(__dirname,"../static/ui-shell.css"),"utf8");
    assert.match(html,/<script src="\/static\/audio-tags\.js"><\/script>/);
    assert.match(html,/Review filename suggestions, browser-readable duration and embedded MP3, WAV or FLAC tags/);
    assert.match(html,/data-import-metadata-field="title"/);
    assert.match(html,/data-import-metadata-field="artist"/);
    assert.match(css,/\.import-file-edit-fields\{[^}]*grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/);
    assert.ok(css.includes(".import-file-edit-fields{grid-template-columns:minmax(0,1fr)}"));
});
test("browser audio effects persist by account and keep optional processing off by default",async()=>{
    const a=createHarness(html,ui);await settle();
    assert.equal(a.get("settings_audio_eq_enabled").checked,false);
    assert.equal(a.get("settings_audio_normalization").checked,false);
    a.get("settings_audio_eq_enabled").checked=true;
    a.get("settings_audio_band_60").value="7";
    a.get("settings_audio_band_60").emit("input");
    assert.deepEqual(JSON.parse(a.storage.get("browser_audio_settings:test-user")),{
        equalizerEnabled:true,bands:[7,0,0,0,0],normalizationEnabled:false,
    });
    a.app.state.library.context.user_id="second-user";
    a.app.loadBrowserAudioSettings();
    assert.equal(a.get("settings_audio_eq_enabled").checked,false);
    a.get("settings_audio_normalization").checked=true;
    a.get("settings_audio_normalization").emit("change");
    assert.deepEqual(JSON.parse(a.storage.get("browser_audio_settings:second-user")),{
        equalizerEnabled:false,bands:[0,0,0,0,0],normalizationEnabled:true,
    });
    a.app.chooseBrowserAudioPreset("Vocal");
    assert.deepEqual(a.app.getBrowserAudioSettings(),{equalizerEnabled:true,bands:[-2,-1,3,2,-1],normalizationEnabled:true});
    a.app.resetBrowserAudioSettings();
    assert.deepEqual(a.app.getBrowserAudioSettings(),{equalizerEnabled:false,bands:[0,0,0,0,0],normalizationEnabled:false});
});
test("playback workspace tabs persist and keep one view active",async()=>{
    const a=createHarness(html,ui);await settle();
    assert.equal(a.app.state.playbackPanelView,"now");
    assert.equal(a.get("inspector_view_now").hidden,false);
    assert.equal(a.get("inspector_view_queue").hidden,true);
    a.get("inspector_tab_audio").emit("click");
    assert.equal(a.app.state.playbackPanelView,"audio");
    assert.equal(a.get("inspector_view_audio").hidden,false);
    assert.equal(a.get("inspector_tab_audio").getAttribute("aria-selected"),"true");
    assert.equal(a.storage.get("playback_panel_view:test-user"),"audio");
    a.get("inspector_tab_queue").emit("click");
    assert.equal(a.get("inspector_view_audio").hidden,true);
    assert.equal(a.get("inspector_view_queue").hidden,false);
    assert.equal(a.storage.get("playback_panel_view:test-user"),"queue");
});
test("library collection scope filters rows and column choices persist by account",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.library.collections=[{id:"private:test-user",name:"Personal",source_ids:["track-0","track-2"]}];
    a.app.state.selectedSongs.add("track-1");
    a.get("library_scope").value="private:test-user";a.get("library_scope").emit("change");
    assert.equal(a.app.state.selectedSongs.size,0,"changing collection scope should clear the prior selection");
    a.app.state.songs=a.app.state.songs.map((song,index)=>({...song,collection_ids:index===0||index===2?["private:test-user"]:[]}));
    a.app.renderSongs();
    assert.deepEqual(a.app.state.visibleSongIds,["track-0","track-2"]);
    a.get("library_column_plays").checked=false;a.get("library_column_plays").emit("change");
    assert.deepEqual(a.app.state.libraryColumns,["album","duration"]);
    assert.equal(a.storage.get("sp_lite_library_columns:test-user"),JSON.stringify(["album","duration"]));
    assert.equal(a.storage.get("sp_lite_library_scope:test-user"),"private:test-user");
    a.get("settings_density").value="compact";a.get("settings_density").emit("change");
    assert.equal(a.app.state.libraryDensity,"compact");
    assert.equal(a.storage.get("sp_lite_density:test-user"),"compact");
});
test("large website libraries render bounded pages while selection covers all matches",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.songs=Array.from({length:10_000},(_,index)=>({
        video_id:`stress-${String(index).padStart(5,"0")}`,
        title:`Stress Track ${String(index).padStart(5,"0")}`,
        artist:`Stress Artist ${index%100}`,album:`Stress Album ${index%500}`,
        duration_seconds:180,play_count:0,added_at:"2026-01-01T00:00:00Z",tags:[],health_status:"ok",
    }));
    a.app.renderSongs();
    const renderedRows=()=> (a.get("library_content").innerHTML.match(/<tr data-index=/g)||[]).length;
    assert.equal(a.app.state.visibleSongIds.length,10_000,"the full matching ID set remains available to collection actions");
    assert.equal(renderedRows(),200,"initial table rendering should be bounded to one page");
    a.get("library_select_all").emit("click");
    assert.equal(a.app.state.selectedSongs.size,10_000,"Select all matching should include every offscreen track");
    a.get("library_load_more").listeners.click.at(-1)();
    assert.equal(renderedRows(),400,"Load more should reveal only the next page");
    assert.equal(a.app.state.selectedSongs.size,10_000,"paging must preserve the explicit full-match selection");
});

function createHarness(html, ui, width=1366, initialFailure=false) {
    class Element {
        constructor(id="") {
            this.id=id; this.hidden=false; this.dataset={}; this.attrs={}; this.listeners={}; this.options=[];
            this.value=""; this.innerHTML=""; this.textContent=""; this.style={setProperty:(name,value)=>{this.style[name]=value;}};
            this.classes=new Set();
            this.classList={toggle:(name,force)=>{const enabled=force===undefined?!this.classes.has(name):!!force;if(enabled)this.classes.add(name);else this.classes.delete(name);return enabled;},contains:n=>this.classes.has(n),add:n=>this.classes.add(n),remove:n=>this.classes.delete(n)};
            this.paused=true;this.volume=.22;this.muted=false;this.currentTime=0;this.duration=240;this._src="";this.playCalls=0;
        }
        set src(value){this._src=value;this.attrs.src=value;} get src(){return this._src;}
        setAttribute(name,value){this.attrs[name]=String(value);} getAttribute(name){return this.attrs[name]??null;}
        removeAttribute(name){delete this.attrs[name];if(name==="src")this._src="";}
        addEventListener(name,fn){(this.listeners[name]??=[]).push(fn);}
        emit(name,extra={}){for(const fn of this.listeners[name]||[])fn({target:this,currentTarget:this,preventDefault(){},stopPropagation(){},...extra});}
        appendChild(el){this.options.push(el);return el;} append(...els){els.forEach(el=>this.appendChild(el));}
        replaceChildren(){this.options=[];} querySelectorAll(){return [];} querySelector(){return null;}
        focus(){} select(){} setPointerCapture(){} contains(){return false;}
        play(){this.paused=false;this.playCalls++;return Promise.resolve();} pause(){this.paused=true;} load(){}
    }
    const nodes=new Map();
    const get=id=>{if(!nodes.has(id))nodes.set(id,new Element(id));return nodes.get(id);};
    const navIds=["nav_home","nav_library","nav_playlists","nav_stats","nav_account"];
    const iconNodes=[...html.matchAll(/<[^>]*data-icon="([^"]+)"[^>]*>/g)].map((m,i)=>{
        const id=m[0].match(/id="([^"]+)"/)?.[1];const el=get(id||"icon-"+i);el.dataset.icon=m[1];return el;
    });
    const sections=[...html.matchAll(/data-home-section="([^"]+)"/g)].map(m=>{const el=new Element();el.dataset.homeSection=m[1];return el;});
    const audioPresetButtons=[...html.matchAll(/<button[^>]*data-audio-preset="([^"]+)"[^>]*>/g)].map(m=>{const el=new Element();el.dataset.audioPreset=m[1];return el;});
    const filter=get("song_filter"); filter.options=["all","available","favorites","never","missing"].map(value=>({value}));filter.value="all";
    const document={
        getElementById:get, createElement:()=>new Element(),
        querySelector:s=>get(s.startsWith("#")?s.slice(1):s),
        querySelectorAll:s=>s==="[data-icon]"?iconNodes:s===".rail-nav .rail-item"?navIds.map(get):s===".settings-layout"?[get(".settings-layout"),get("admin_layout")]:s==="[data-home-section]"?sections:s==="[data-audio-preset]"?audioPresetButtons:[],
        addEventListener(){}
    };
    const storage=new Map();
    const localStorage={get length(){return storage.size;},key:i=>[...storage.keys()][i]??null,getItem:k=>storage.get(k)??null,setItem:(k,v)=>storage.set(k,String(v)),removeItem:k=>storage.delete(k)};
    const winEvents={};
    const window={innerWidth:width,localStorage,location:{href:"/",origin:"https://music.example",protocol:"https:"},confirm:()=>true,addEventListener:(name,fn)=>{(winEvents[name]??=[]).push(fn);}};
    const resize=w=>{window.innerWidth=w;(winEvents.resize||[]).forEach(fn=>fn());};
    const xhrRequests=[];
    class FakeXHR {
        constructor(){this.listeners={};this.status=0;this.responseText="";this.upload={listeners:{},addEventListener:(name,fn)=>{(this.upload.listeners[name]??=[]).push(fn);},emit:(name,event={})=>{for(const fn of this.upload.listeners[name]||[])fn(event);}};}
        open(method,url,async){this.method=method;this.url=url;this.async=async;}
        setRequestHeader(name,value){(this.headers??={})[name]=value;}
        addEventListener(name,fn){(this.listeners[name]??=[]).push(fn);}
        send(body){this.body=body;xhrRequests.push(this);}
        emit(name){for(const fn of this.listeners[name]||[])fn({target:this,currentTarget:this});}
        abort(){this.aborted=true;this.emit("abort");}
        respond(status,payload){this.status=status;this.responseText=JSON.stringify(payload);this.emit("load");}
    }
    let failed=initialFailure;
    const songs={},tags={};
    for(let i=0;i<120;i++){
        const id="track-"+i;
        songs[id]={title:"Synthetic track "+i,artist:"Artist "+(i%8),album:"Album "+(i%5),genre:i%2?"Rock":"Jazz",duration_seconds:180+i,added_at:"2026-12-01",play_count:i%9,favorite:i%4===0,health_status:i===119?"missing_file":"ok"};
        tags[id]=i%2?["energetic"]:["calm"];
    }
    const playlists=[{id:"pl1",name:"Pinned collection",type:"local",count:2,pinned:true}];
    let playlistIds=["track-1","track-2"];let rejectedMutation=false;
    const homeRules={favorites:{logic:"and",rules:[{field:"favorite",operator:"eq",value:true}],limit:5000},recently_played:{logic:"and",rules:[],limit:5000}};
    const homeSections=["recently_played","favorites"];
    const stats={total_songs:120,total_plays:100,total_duration_seconds:28800,favorite_songs:30,home_collections:{recently_played:[{video_id:"track-0"}],favorites:[{video_id:"track-0"}]},home_collection_counts:{favorites:30,recently_played:120},top_songs:[],top_artists:[]};
    const smartPlaylists=[];
    const payloads={"/api/library":{songs,track_tags:tags,context:{user_id:"test-user",username:"Test",role:"user"}},"/api/playlists":playlists,"/api/smart-playlists":smartPlaylists,"/api/preferences":{home_sections:homeSections,home_rules:homeRules,home_default_rules:homeRules,home_default_sections:homeSections},"/api/stats":stats,"/api/devices":{devices:[{id:"d1",name:"Browser"}],device:{id:"d1"}},"/api/playback-sessions":{sessions:[]},"/api/collections":{collections:[{id:"private:test-user",name:"My collection",owner_user_id:"test-user",owner_username:"Test",visibility:"private"}]},"/api/collections/private%3Atest-user/members":{members:[{user_id:"guest",username:"Guest",active:true}]},"/api/collections/private%3Atest-user/share-targets":{users:[{id:"test-user",username:"Test"},{id:"guest",username:"Guest"}]},"/api/users":{users:[{id:"test-user",username:"Test",role:"admin",active:true},{id:"guest",username:"Guest",role:"user",active:true}]},"/api/storage":{account:{user_id:"test-user",attributed_bytes:1024,limit_bytes:null,remaining_bytes:null,unlimited:true},server:{managed_music_bytes:1024,logical_library_bytes:2048,deduplication_saved_bytes:1024,global_limit_bytes:null,global_remaining_bytes:null,reserved_import_bytes:0,filesystem_total_bytes:10000,filesystem_free_bytes:5000,unattributed_file_count:1,unattributed_bytes:1024},accounts:[{user_id:"test-user",username:"Test",role:"admin",attributed_bytes:1024,limit_bytes:null,remaining_bytes:null,unlimited:true}]},"/api/system/info":{mode:"remote",bind_host:"127.0.0.1",port:8000,has_ffmpeg:false,paths:{media_root:"/synthetic/media"},capabilities:{range_streaming:true}},"/api/library/import-roots":{roots:[{id:"synthetic",name:"Music root"}]},"/api/backups":[{file:"library_backup_test.json",size_bytes:1024,modified_at:"2026-12-10"}],"/auth/sessions":{sessions:[{id:"s1",device_id:"d1",created_at:"2026-12-10",last_seen_at:"2026-12-10"}],current_session_id:"s1"}};
    let writes=0;const listeningRequests=[];const backupRequests=[];const conversionRequests=[];let uuidCounter=0;
    const fetch=async (url,options={})=>{
        if(failed)throw new TypeError("network disconnected");
        if(url.startsWith("/api/stats/activity?period=")){
            const period=url.split("=")[1],row={video_id:"track-0",title:"Synthetic track 0",artist:"Artist 0",listened_ms:3600000,plays:3,meaningful_plays:2,skips:1,last_played_at:"2026-12-10"};
            return {ok:true,json:async()=>({period,anchor:"2026-12-10",start:period==="30d"?"2026-11-11":null,totals:{sessions:4,listened_ms:period==="all"?7200000:3600000,plays:3,meaningful_plays:2,skips:1},trend_unit:period==="30d"?"day":"month",trend:[{bucket:period==="30d"?"2026-12-10":"2026-12",listened_ms:3600000}],top_tracks:{listened_ms:[row],meaningful_plays:[row],plays:[row]},top_artists:{listened_ms:[row],meaningful_plays:[row],plays:[row]},recent:[row]})};
        }
        if(url==="/api/listening-events"){const body=JSON.parse(options.body);listeningRequests.push(body);return {ok:true,json:async()=>({accepted:body.events.map(e=>e.id),rejected:[]})};}
        if(url==="/api/backup"&&options.method==="POST"){backupRequests.push("backup");return {ok:true,json:async()=>({backup_file:"safety_backup.json",size_bytes:2048})};}
        if(url==="/api/restore"&&options.method==="POST"){backupRequests.push("restore");return {ok:true,json:async()=>({restored_from:JSON.parse(options.body).backup_file})};}
        if(url.startsWith("/api/smart-playlists/")&&options.method==="PATCH"){
            const id=decodeURIComponent(url.slice("/api/smart-playlists/".length));
            const playlist=smartPlaylists.find(item=>item.id===id);
            if(!playlist)return {ok:false,text:async()=>"not found"};
            Object.assign(playlist,JSON.parse(options.body));writes++;return {ok:true,json:async()=>({ok:true})};
        }
        if(url.startsWith("/api/smart-playlists/")&&url.endsWith("/convert")&&options.method==="POST"){
            const body=JSON.parse(options.body);conversionRequests.push(body.name);
            return {ok:true,status:201,json:async()=>({id:"converted",name:body.name,count:2})};
        }
        if(url==="/api/playlist/local/converted")return {ok:true,json:async()=>({id:"converted",type:"local",name:conversionRequests.at(-1),tracks:[{video_id:"track-1",...songs["track-1"]}]})};
        if(url.startsWith("/api/devices/")&&options.method==="DELETE")return {ok:true,json:async()=>({ok:true})};
        if(url.startsWith("/auth/sessions/")&&options.method==="DELETE")return {ok:true,json:async()=>({ok:true})};
        if(url==="/auth/logout"&&options.method==="POST")return {ok:true,json:async()=>({ok:true})};
        if(url.endsWith("/played"))throw Error("Legacy event endpoint must not be used by browser");
        if(url==="/api/library/query"){
            const rule=JSON.parse(options.body);
            const matches=(song,node)=>node.rules?(node.logic==="or"?node.rules.some(r=>matches(song,r)):node.rules.every(r=>matches(song,r))):node.operator==="eq"?song[node.field]===node.value:String(song[node.field]||"").toLowerCase().includes(String(node.value).toLowerCase());
            return {ok:true,json:async()=>Object.entries(songs).filter(([id,song])=>matches(song,rule)).slice(0,rule.limit||5000).map(([video_id,song])=>({video_id,...song}))};
        }
        if(url==="/api/playlist/local/pl1")return {ok:true,json:async()=>({id:"pl1",type:"local",name:"Pinned collection",tracks:playlistIds.map(video_id=>({video_id,...songs[video_id]}))})};
        if(["/api/local-playlists/pl1/tracks","/api/local-playlists/pl1/reorder","/api/playlists/local/pl1/remove-tracks"].includes(url)){
            if(rejectedMutation)return {ok:false,text:async()=>"conflict"};
            const ids=JSON.parse(options.body).video_ids;
            if(url.endsWith("/reorder"))playlistIds=ids.slice();
            else if(url.endsWith("/remove-tracks"))playlistIds=playlistIds.filter(id=>!ids.includes(id));
            else playlistIds=[...new Set([...playlistIds,...ids])];
            writes++;return {ok:true,json:async()=>({ok:true})};
        }
        if(url==="/api/library/import")return {ok:true,json:async()=>({ok:true,imported_count:2,skipped_duplicates:1,imported:[{track_id:"track-0"},{track_id:"track-1"}]})};
        if(url==="/api/preferences" && options.method==="PUT") { writes++;const patch=JSON.parse(options.body);payloads[url]={...payloads[url],home_sections:patch.home_sections};return {ok:true,json:async()=>payloads[url]}; }
        if(!(url in payloads))throw Error("Unexpected request "+url);
        return {ok:true,status:200,redirected:false,json:async()=>payloads[url]};
    };
    const source=html.match(/<script>([\s\S]*?)<\/script>/)[1];
    // Run the real boot and event wiring. Timers are stubbed to avoid background playback persistence.
    const app=new Function("document","window","MusicShell","fetch","localStorage","navigator","setTimeout","clearTimeout","crypto","XMLHttpRequest","BrowserAudio",source+"\nreturn {state,refresh,refreshAndConnect,setView,renderSongs,renderPlaylistTracks,shellLayout,openHomePreferences,closeHomePreferences,saveHomePreferences,openHomeCollection,applyLibraryRule,clearLibraryFilters,runMusicImport,cancelMusicImport,renderPlaylistsList,selectPlaylist,openPlaylistBuilder,closePlaylistBuilder,updatePlaylistBuilderFilter,addBuilderSelection,removeBuilderTrack,moveBuilderTrack,reorderBuilderTrack,startBuilderPreview,previewController,setQueue,playCurrent,nextTrack,onEnded,setShuffle,smartShuffleUpcoming,removeQueueItem,clearUpcoming,appendQueue,stopPlayback,sendListeningCheckpoint,finishListeningEvent,listeningOutbox,loadStatsActivity,openStatsFocus,renderStats,restoreServerBackup,loadBrowserAudioSettings,saveBrowserAudioSettings,chooseBrowserAudioPreset,resetBrowserAudioSettings,getBrowserAudioSettings:()=>browserAudioSettings};")(document,window,ui,fetch,localStorage,{platform:"test"},()=>1,()=>{},{randomUUID:()=>String(++uuidCounter).padStart(32,"0")},FakeXHR,browserAudio);
    return {get,app,resize,setFailure:v=>{failed=v;},storage,window,writes:()=>writes,playlistIds:()=>playlistIds.slice(),rejectMutation:v=>{rejectedMutation=v;},listeningRequests,backupRequests,conversionRequests,smartPlaylists,xhrRequests};
}
async function settle(){for(let i=0;i<30;i++)await Promise.resolve();}

test("real bootstrap and responsive panel interactions with 120 synthetic tracks (DOM stub)",async()=>{
    const a=createHarness(html,ui);
    await settle();
    assert.equal(a.app.state.catalogReady,true);
    assert.equal(a.app.state.songs.length,120);
    assert.equal(a.get("view_title").textContent,"Home");
    assert.equal(a.get("library_controls").hidden,true);
    assert.equal(a.get("library_state_panel").hidden,true);
    assert.equal(a.get("pinned_shortcuts").options.length,1);
    assert.ok(a.get("nav_home").classList.contains("active"));
    a.get("nav_library").emit("click");
    assert.equal(a.get("view_title").textContent,"Library");
    assert.equal(a.get("library_controls").hidden,false);
    assert.equal(a.app.state.visibleSongIds.length,120);
    a.get("nav_favorites").emit("click");
    assert.equal(a.app.state.visibleSongIds.length,30);
    a.get("nav_home").emit("click");
    a.get("search").value="Album 3";
    a.get("cmd_search_wrap").emit("submit");
    assert.equal(a.app.state.visibleSongIds.length,24);
    assert.equal(a.get("audio").playCalls,0);
    a.get("btn_toggle_inspector").emit("click");
    assert.equal(a.get("inspector").hidden,true);
    a.get("btn_toggle_inspector").emit("click");
    assert.equal(a.get("inspector").hidden,false);
    a.get("rail_resize").emit("keydown",{key:"ArrowRight"});
    assert.equal(a.app.shellLayout.model().railWidth,228);
    a.resize(800);
    assert.equal(a.get("inspector").hidden,true);
    a.get("btn_toggle_inspector").emit("click");
    assert.equal(a.get("inspector").hidden,false);
    a.get("btn_toggle_rail").emit("click");
    assert.equal(a.get("shell").classList.contains("rail-overlay-open"),true);
    assert.equal(a.get("inspector").hidden,true);
    a.resize(1000);
    assert.equal(a.get("panel_scrim").hidden,true);
    a.resize(390);
    assert.equal(a.get("navigation_rail").hidden,true);
    a.get("btn_toggle_rail").emit("click");
    assert.equal(a.get("navigation_rail").hidden,false);
    a.get("nav_home").emit("click");
    assert.equal(a.get("navigation_rail").hidden,true);
    assert.equal(a.get("audio").playCalls,0);
});
test("failed startup, retry and stale catalog states (DOM stub)",async()=>{
    const a=createHarness(html,ui,1366,true);
    await settle();
    assert.equal(a.app.state.catalogReady,false);
    assert.equal(a.app.state.connectionPhase,"unreachable");
    assert.match(a.get("library_state_panel").textContent,/not been loaded/);
    a.setFailure(false);
    await a.app.refreshAndConnect();
    assert.equal(a.app.state.catalogReady,true);
    assert.equal(a.app.state.playbackSessionInitialized,true);
    assert.equal(a.app.state.songs.length,120);
    a.setFailure(true);
    await assert.rejects(a.app.refresh(),/Could not reach/);
    assert.equal(a.app.state.catalogReady,true);
    assert.match(a.get("library_state_panel").textContent,/last loaded/);
    assert.equal(a.app.state.songs.length,120);
});

test("Home draft reorders enabled sections and resets overrides without mutating saved state",()=>{
    const saved=["favorites","recently_played"],known=["recently_played","favorites","rarely_played"],rules={favorites:{limit:12}};
    const draft=ui.homeDraft(saved,known,rules);
    ui.moveHomeSection(draft,"recently_played",-1);
    assert.deepEqual(ui.homeDraftPayload(draft).home_sections,["recently_played","favorites"]);
    draft.rules.favorites.limit=5;
    assert.equal(rules.favorites.limit,12);
    assert.deepEqual(saved,["favorites","recently_played"]);
    const reset=ui.resetHomeDraft(draft,known,{favorites:{limit:5000}});
    assert.deepEqual(ui.homeDraftPayload(reset),{home_sections:known,home_rules:{favorites:null}});
});
test("Home view all queries complete rule result and does not play or replace queue",async()=>{
    const a=createHarness(html,ui);
    await settle();
    a.app.state.queue=["track-1","track-2"];a.app.state.queueIndex=1;
    await a.app.openHomeCollection("favorites","view");
    assert.equal(a.app.state.visibleSongIds.length,30);
    assert.equal(a.get("view_title").textContent,"Favorites");
    assert.equal(a.get("audio").playCalls,0);
    assert.deepEqual(a.app.state.queue,["track-1","track-2"]);
    a.get("clear_home_collection").emit("click");
    assert.equal(a.app.state.visibleSongIds.length,120);
});
test("Home customization cancel performs no writes; save persists chosen order",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.openHomePreferences();
    ui.moveHomeSection(a.app.state.homeDraft,"favorites",-1);
    a.app.closeHomePreferences();
    assert.equal(a.writes(),0);
    assert.deepEqual(a.app.state.homeSections,["recently_played","favorites"]);
    a.app.openHomePreferences();
    ui.moveHomeSection(a.app.state.homeDraft,"favorites",-1);
    await a.app.saveHomePreferences();
    assert.equal(a.writes(),1);
    assert.deepEqual(a.app.state.homeSections,["favorites","recently_played"]);
});

test("typed rule values preserve relative dates, empty equality and list values",()=>{
    assert.equal(ui.parseRuleValue("favorite","eq","false"),false);
    assert.equal(ui.parseRuleValue("last_played_at","eq",""),"");
    assert.equal(ui.parseRuleValue("last_played_at","older_than_days","90"),90);
    assert.deepEqual(ui.parseRuleValue("genre","in",'["Jazz","Rock"]'),["Jazz","Rock"]);
    assert.equal(ui.parseRuleValue("playlist_ids","contains","lp_evening"),"lp_evening");
    assert.throws(()=>ui.parseRuleValue("custom_tags","gt","warm"));
    assert.throws(()=>ui.parseRuleValue("play_count","gte",""));
    assert.throws(()=>ui.parseRuleValue("last_played_at","older_than_days","0"));
});
test("Library combines rule, quick and search filters and respects sorted result order",()=>{
    const songs=[{video_id:"a",title:"A",favorite:true,album:"Blue",health_status:"ok"},{video_id:"b",title:"B",favorite:false,album:"Blue",health_status:"ok"},{video_id:"c",title:"C",favorite:true,album:"Green",health_status:"ok"}];
    assert.deepEqual(ui.libraryRows(songs,{ruleIds:["c","a","b"],ruleSort:true,filter:"favorites"}).map(r=>r.video_id),["c","a"]);
    assert.deepEqual(ui.libraryRows(songs,{search:"blue",ruleIds:["c","a"],filter:"favorites"}).map(r=>r.video_id),["a"]);
    assert.deepEqual(ui.libraryRows(songs,{sort:"za"}).map(r=>r.video_id),["c","b","a"]);
    assert.deepEqual(ui.orderedSelection(["c","a","b"],new Set(["a","c","hidden"])),["c","a"]);
});
test("Advanced Library filters compose with search, retain hidden selections and preserve playback",async()=>{
    const a=createHarness(html,ui);await settle();
    a.get("nav_library").emit("click");
    a.app.state.selectedSongs.add("track-1");a.app.state.selectedSongs.add("track-0");
    const rule={logic:"and",rules:[{field:"favorite",operator:"eq",value:true}],limit:5000};
    assert.equal(await a.app.applyLibraryRule(rule),true);
    assert.equal(a.app.state.visibleSongIds.length,30);
    assert.deepEqual([...a.app.state.selectedSongs],["track-1","track-0"]);
    assert.equal(a.get("sel_count").textContent,"2");
    assert.equal(a.get("sel_hidden_count").textContent,"1 not shown by current filters");
    a.get("search").value="Album 3";a.get("search").emit("input");
    assert.equal(a.app.state.visibleSongIds.length,6);
    assert.deepEqual([...a.app.state.selectedSongs],["track-1","track-0"]);
    assert.equal(a.get("sel_hidden_count").textContent,"2 not shown by current filters");
    assert.equal(a.get("audio").playCalls,0);
    a.app.clearLibraryFilters();
    assert.equal(a.app.state.visibleSongIds.length,120);
    assert.equal(a.app.state.libraryRule,null);
    assert.equal(a.get("library_clear_filters").hidden,true);
});
test("confirmed import reports duplicates and exposes imported tracks without starting playback",async()=>{
    const a=createHarness(html,ui);await settle();
    await a.app.runMusicImport("/api/library/import",{},"Importing 3 files");
    assert.match(a.get("import_result_text").textContent,/2 tracks imported · 0 existing tracks added to destination · 1 duplicate already in destination/);
    assert.equal(a.get("import_view_tracks").hidden,false);
    a.get("import_view_tracks").emit("click");
    assert.deepEqual(a.app.state.visibleSongIds,["track-0","track-1"]);
    assert.equal(a.get("audio").playCalls,0);
    a.app.clearLibraryFilters();
    assert.equal(a.app.state.visibleSongIds.length,120);
});
test("file import reports upload percent and server processing before completion",async()=>{
    const a=createHarness(html,ui);await settle();
    const upload= new FormData();upload.append("files",new Blob(["synthetic audio"]),"fixture.wav");
    const completed=a.app.runMusicImport("/api/library/import",{method:"POST",body:upload,headers:{Accept:"application/json"}},"Importing 1 file");
    assert.equal(a.xhrRequests.length,1);
    const xhr=a.xhrRequests[0];
    xhr.upload.emit("progress",{lengthComputable:true,loaded:25,total:100});
    assert.equal(a.get("import_progress").hidden,false);
    assert.equal(a.get("import_progress").value,25);
    assert.match(a.get("import_result_text").textContent,/Uploading files · 25%/);
    assert.equal(a.get("import_cancel").hidden,false);
    xhr.upload.emit("load");
    assert.equal(a.get("import_progress").value,100);
    assert.match(a.get("import_result_text").textContent,/Processing on server/);
    assert.equal(a.get("import_cancel").hidden,true);
    xhr.respond(200,{ok:true,imported_count:1,skipped_duplicates:0,imported:[{track_id:"track-0"}]});
    await completed;
    assert.equal(a.get("import_progress").hidden,true);
    assert.equal(a.get("import_result").dataset.phase,"done");
});

test("cancel stops an active file transfer and warns to refresh before retry",async()=>{
    assert.match(html,/\$\("#import_cancel"\)\.addEventListener\("click",cancelMusicImport\)/);
    const a=createHarness(html,ui);await settle();
    const upload=new FormData();upload.append("files",new Blob(["synthetic audio"]),"fixture.wav");
    const completed=a.app.runMusicImport("/api/library/import",{method:"POST",body:upload,headers:{Accept:"application/json"}},"Importing 1 file");
    const xhr=a.xhrRequests[0];
    xhr.upload.emit("progress",{lengthComputable:true,loaded:25,total:100});
    assert.equal(a.app.cancelMusicImport(),true);
    await completed;
    assert.equal(xhr.aborted,true);
    assert.equal(a.get("import_result").dataset.phase,"error");
    assert.match(a.get("import_result_text").textContent,/Upload canceled or interrupted/);
    assert.match(a.get("import_result_text").textContent,/refresh before retrying/);
    assert.equal(a.get("import_cancel").hidden,true);
});

test("playlist overview filters and sorts without changing input; shuffled snapshot preserves membership",()=>{
    const rows=[{id:"a",type:"local",name:"Evening",count:2,updated_at:"2026-02-01T10:00:00"},{id:"b",type:"imported",name:"Morning",count:3,pinned:true,updated_at:"2026-03-01T10:00:00"}];
    assert.deepEqual(ui.playlistOverview(rows,[{id:"c",name:"Smart",count:9}],"","all","count").map(p=>p.id),["c","b","a"]);
    assert.deepEqual(ui.playlistOverview(rows,[],"mor","imported","name").map(p=>p.id),["b"]);
    assert.deepEqual(ui.playlistOverview(rows,[],"","all","updated").map(p=>p.id),["b","a"]);
    assert.deepEqual(ui.shuffledCopy(["a","b","c"],()=>0).slice().sort(),["a","b","c"]);
    assert.deepEqual(ui.moveItem(["a","b","c"],0,2),["b","c","a"]);
    assert.equal(ui.moveItem(["a"],0,3),null);
});
test("queue drag reorders upcoming tracks without changing current or played items",()=>{
    const queue=["played","current","next-a","next-b","next-a"];
    assert.deepEqual(ui.moveUpcomingQueueItem(queue,1,3,2),["played","current","next-b","next-a","next-a"]);
    assert.deepEqual(ui.moveUpcomingQueueItem(queue,1,2,4),["played","current","next-b","next-a","next-a"]);
    assert.equal(ui.moveUpcomingQueueItem(queue,1,1,3),null,"the active track cannot be dragged");
    assert.equal(ui.moveUpcomingQueueItem(queue,1,3,0),null,"played tracks cannot receive a drop");
    assert.equal(ui.moveUpcomingQueueItem(queue,1,9,2),null,"out-of-range drag positions are rejected");
    assert.deepEqual(ui.moveUpcomingQueueItem(["a","b","c"],-1,0,2),["b","c","a"],"a new queue can be reordered before playback starts");
});
test("intelligent shuffle spaces artists when possible and preserves every occurrence",()=>{
    const tracks=[{id:"a1",artist:"Artist A"},{id:"a2",artist:" artist a "},{id:"b1",artist:"Artist B"},{id:"c1",artist:"Artist C"}];
    const result=ui.intelligentShuffle(tracks,{avoidSameArtist:true},()=>0.5);
    assert.deepEqual(result.map(track=>track.id).sort(),["a1","a2","b1","c1"]);
    assert.equal(result.some((track,index)=>index>0&&track.artist.trim().toLowerCase()===result[index-1].artist.trim().toLowerCase()),false);
    assert.deepEqual(ui.intelligentShuffle([{id:"d"},{id:"d"}],{},()=>0.2).map(track=>track.id),["d","d"]);
    for(let seed=1;seed<=25;seed++){
        let value=seed;const next=()=>((value=(value*48271)%2147483647)/2147483647);
        const order=ui.intelligentShuffle(tracks,{avoidSameArtist:true},next).map(track=>track.artist.trim().toLowerCase());
        assert.equal(order.some((artist,index)=>index>0&&artist===order[index-1]),false,`same artist adjacent at seed ${seed}`);
    }
    const weighted=[{id:"favorite",favorite:true},{id:"regular",favorite:false}];
    let seed=9;const random=()=>{seed=(seed*48271)%2147483647;return seed/2147483647;};
    const favored=Array.from({length:500},()=>ui.intelligentShuffle(weighted,{avoidSameArtist:false,favorFavorites:true},random)[0].favorite).filter(Boolean).length;
    assert.ok(favored>290,`expected favorite preference to affect order, got ${favored}/500`);
    const history=[{id:"unplayed",play_count:0},{id:"frequent",play_count:20,last_played_at:"2026-12-09T00:00:00Z"}];
    seed=21;const discoveryRandom=()=>((seed=(seed*48271)%2147483647)/2147483647);
    const discovered=Array.from({length:300},()=>ui.intelligentShuffle(history,{avoidSameArtist:false,discoverLessPlayed:true},discoveryRandom,Date.parse("2026-12-10T00:00:00Z"))[0].id==="unplayed").filter(Boolean).length;
    assert.ok(discovered>180,`expected discovery preference to affect order, got ${discovered}/300`);
    const skipped=[{id:"often",skip_count:8},{id:"regular",skip_count:0}];
    seed=31;const skipRandom=()=>((seed=(seed*48271)%2147483647)/2147483647);
    const skippedFirst=Array.from({length:300},()=>ui.intelligentShuffle(skipped,{avoidSameArtist:false,downRankSkipped:true},skipRandom)[0].id==="often").filter(Boolean).length;
    assert.ok(skippedFirst<125,`expected skip down-ranking to affect order, got ${skippedFirst}/300`);
});

test("smart playlists can be pinned and converted with a chosen manual-copy name",async()=>{
    const a=createHarness(html,ui);await settle();
    a.smartPlaylists.push({id:"sp1",name:"Evening jazz",count:2,pinned:false,rules:{logic:"and",rules:[]}});
    a.app.refresh();await settle();a.app.renderPlaylistsList();
    const row=a.get("playlist_list").options.find(item=>item.dataset.playlistId==="sp1");
    assert.ok(row);row.options[2].emit("click");await settle();
    assert.equal(a.smartPlaylists[0].pinned,true);
    assert.equal(a.get("pinned_shortcuts").options.length,2);

    a.app.state.selectedPlaylist={type:"smart",id:"sp1"};
    a.get("btn_convert_smart_playlist").emit("click");
    assert.equal(a.get("modal_title").textContent,"Name Manual Copy");
    assert.equal(a.get("modal_name").value,"Evening jazz (Manual copy)");
    a.get("modal_name").value="Road trip mix";
    a.get("modal_save").emit("click");await settle();
    assert.deepEqual(a.conversionRequests,["Road trip mix"]);
    assert.deepEqual(a.app.state.selectedPlaylist,{type:"local",id:"converted"});
});
test("builder composes nested rules with search, retaining top-level sort and limit",()=>{
    const advanced={logic:"or",rules:[{field:"favorite",operator:"eq",value:true}],sort:{field:"title",direction:"desc"},limit:20};
    const query=ui.builderQuery("Jazz",{field:"artist",operator:"eq",value:"Aster"},advanced);
    assert.equal(query.logic,"and");assert.equal(query.rules.length,3);assert.equal(query.rules[2].logic,"or");
    assert.deepEqual(query.sort,advanced.sort);assert.equal(query.limit,20);
});
test("smart rule editor exposes all supported fields with typed comparison values",()=>{
    const supported={
        title:["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"],
        artist:["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"],
        album:["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"],
        genre:["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"],
        custom_tags:["contains","not_contains","eq","neq"],
        duration_seconds:["eq","neq","gt","gte","lt","lte"],
        added_at:["eq","neq","gt","gte","lt","lte","older_than_days","contains","not_contains","in","not_in"],
        play_count:["eq","neq","gt","gte","lt","lte"],
        skip_count:["eq","neq","gt","gte","lt","lte"],
        last_played_at:["eq","neq","gt","gte","lt","lte","older_than_days","contains","not_contains","in","not_in"],
        favorite:["eq","neq"],
        playlist_ids:["contains","not_contains","eq","neq"],
    };
    for(const [field,expected] of Object.entries(supported))assert.deepEqual(ui.ruleOperators(field).map(([operator])=>operator),expected,field);
    for(const field of ["duration_seconds","play_count","skip_count"])assert.equal(ui.parseRuleValue(field,"gte","12"),12);
    for(const field of ["added_at","last_played_at"])assert.deepEqual(ui.parseRuleValue(field,"in",'["2026-01-01",""]'),["2026-01-01",""]);
    assert.equal(ui.parseRuleValue("favorite","eq","FALSE"),false);
    assert.deepEqual(ui.parseRuleValue("custom_tags","eq",'["Jazz","Live"]'),["Jazz","Live"]);
    assert.deepEqual(ui.parseRuleValue("playlist_ids","neq",'["mix-a"]'),["mix-a"]);
    assert.equal(ui.parseRuleValue("title","eq",""),"");
    for(const [field,operator,value] of [["duration_seconds","gte","nope"],["favorite","eq","yes"],["added_at","older_than_days","0"],["artist","invalid","x"]])assert.throws(()=>ui.parseRuleValue(field,operator,value),field+" "+operator);
});
test("builder mutations follow visible order, confirm membership, and block filtered reorder",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("playlists");
    await a.app.selectPlaylist("local","pl1");await a.app.openPlaylistBuilder();
    a.app.state.builderSelectedTracks.add("track-4");a.app.state.builderSelectedTracks.add("track-3");
    await a.app.addBuilderSelection();
    assert.deepEqual(a.playlistIds(),["track-1","track-2","track-3","track-4"]);
    assert.match(a.get("builder_status").textContent,/2 tracks added/);
    a.get("builder_current_search").value="Synthetic";await a.app.moveBuilderTrack(0,1);
    assert.deepEqual(a.playlistIds(),["track-1","track-2","track-3","track-4"]);
    a.get("builder_current_search").value="";await a.app.reorderBuilderTrack(0,3);
    assert.deepEqual(a.playlistIds(),["track-2","track-3","track-4","track-1"]);
    await a.app.removeBuilderTrack(["track-3","track-4"]);
    assert.deepEqual(a.playlistIds(),["track-2","track-1"]);
    a.rejectMutation(true);
    await assert.rejects(a.app.moveBuilderTrack(0,1),/conflict/);
    assert.equal(a.app.state.builderNeedsReload,true);
    assert.deepEqual(a.playlistIds(),["track-2","track-1"]);
});
test("isolated preview keeps queue, source and position and resumes only previously playing music",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("playlists");
    await a.app.selectPlaylist("local","pl1");await a.app.openPlaylistBuilder();
    const main=a.get("audio"),preview=a.get("builder_preview_audio");
    a.app.state.queue=["track-8","track-9"];a.app.state.queueIndex=1;main.src="/library/song/track-9";main.currentTime=42;main.paused=false;
    await a.app.startBuilderPreview("track-1");
    assert.equal(main.paused,true);assert.equal(preview.paused,false);
    assert.equal(main.currentTime,42);assert.equal(main.src,"/library/song/track-9");
    assert.deepEqual(a.app.state.queue,["track-8","track-9"]);
    await a.app.startBuilderPreview("track-2");a.app.closePlaylistBuilder();
    assert.equal(preview.paused,true);assert.equal(main.paused,false);assert.equal(main.playCalls,1);
    assert.equal(main.currentTime,42);assert.equal(a.app.state.queueIndex,1);
    await a.app.openPlaylistBuilder();main.paused=true;await a.app.startBuilderPreview("track-1");a.app.previewController.stop(true);
    assert.equal(main.paused,true);assert.equal(main.playCalls,1);
});

test("playlist overview renders manual and smart collections in the same sorted order",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.smartPlaylists=[{id:"sp1",name:"A smart collection",count:50}];
    a.get("playlist_overview_sort").value="count";
    a.app.renderPlaylistsList();
    assert.deepEqual(a.get("playlist_list").options.map(el=>el.dataset.playlistId),["sp1","pl1"]);
});
test("playlist type chips filter and remembered grid mode stay account scoped",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.smartPlaylists=[{id:"sp1",name:"Smart test",count:3}];
    a.app.renderPlaylistsList();
    assert.equal(a.get("playlist_list").dataset.view,"list");
    a.get("playlist_type_chips").emit("click",{target:{dataset:{playlistFilter:"smart"}}});
    assert.equal(a.get("playlist_type_filter").value,"smart");
    assert.deepEqual(a.get("playlist_list").options.map(el=>el.dataset.playlistId),["sp1"]);
    a.get("playlist_view_toggle").emit("click");
    assert.equal(a.get("playlist_list").dataset.view,"grid");
    assert.equal(a.storage.get("sp_playlist_view:test-user"),"grid");
    a.app.state.library.context.user_id="second-user";
    a.app.renderPlaylistsList();
    assert.equal(a.get("playlist_list").dataset.view,"list");
    assert.deepEqual(a.get("playlist_list").options.map(el=>el.dataset.playlistId),["sp1"]);
});

test("queue occurrence arithmetic and boundaries",()=>{
    assert.deepEqual(ui.queueRemove(["a","b","a"],2,0),{queue:["b","a"],index:1,removedCurrent:false});
    assert.equal(ui.nextQueueIndex(["a","b"],1,1,"off"),-1);
    assert.equal(ui.nextQueueIndex(["a","b"],1,1,"all"),0);
    assert.equal(ui.nextQueueIndex(["a","b","c"],0,1,"off",x=>x!=="b"),2);
    assert.deepEqual(ui.shuffleUpcoming(["a","b","a","c"],1,()=>0),["a","b","c","a"]);
});
test("queue end, explicit skip in repeat-one and natural repeat-one",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.setQueue("Test",["track-1","track-2"],0);
    a.app.state.repeat="one";a.app.nextTrack(1);assert.equal(a.app.state.queueIndex,1);
    a.app.onEnded();assert.equal(a.app.state.queueIndex,1);assert.equal(a.get("audio").paused,false);
    a.app.state.repeat="off";const calls=a.get("audio").playCalls;a.app.onEnded();
    assert.equal(a.get("audio").playCalls,calls);assert.equal(a.get("audio").paused,true);assert.match(a.get("playback_state").textContent,/End of queue/);
    a.app.state.repeat="all";a.app.nextTrack(1);assert.equal(a.app.state.queueIndex,0);
});
test("shuffle changes only upcoming positions and removing a duplicate leaves active source",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.setQueue("Test",["track-1","track-2","track-1","track-3","track-4"],2);
    a.get("audio").currentTime=42;a.app.setShuffle(true);
    assert.deepEqual(a.app.state.queue.slice(0,3),["track-1","track-2","track-1"]);
    assert.deepEqual(a.app.state.queue.slice(3).sort(),["track-3","track-4"]);
    a.app.removeQueueItem(0);
    assert.equal(a.app.state.queueIndex,1);assert.equal(a.get("audio").currentTime,42);
    assert.equal(a.get("audio").src,"/library/song/track-1");
    a.app.clearUpcoming();assert.deepEqual(a.app.state.queue,["track-2","track-1"]);
});
test("smart shuffle changes only upcoming queue and stores account preferences",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.library={context:{user_id:"test-user"},songs:{"track-1":{artist:"Current"},"track-2":{artist:"A"},"track-3":{artist:"A"},"track-4":{artist:"B"},"track-5":{artist:"C"}}};
    a.app.setQueue("Test",["track-1","track-2","track-3","track-4","track-5"],0);
    a.get("settings_shuffle_favorites").checked=true;a.get("settings_shuffle_favorites").emit("change");
    assert.match(a.storage.get("sp_smart_shuffle:test-user"),/"favorFavorites":true/);
    a.get("btn_queue_smart_shuffle").emit("click");
    assert.equal(a.app.state.queue[0],"track-1");
    assert.deepEqual(a.app.state.queue.slice(1).sort(),["track-2","track-3","track-4","track-5"]);
    const artists=a.app.state.queue.slice(1).map(id=>a.app.state.library.songs[id].artist.toLowerCase());
    assert.equal(artists.some((artist,index)=>index>0&&artist===artists[index-1]),false);
});

test("seek jumps and paused time are excluded from listening accumulation",()=>{
    assert.equal(ui.listeningDelta(1,1.25,{elapsedMs:250}),250);
    assert.equal(ui.listeningDelta(1,3,{elapsedMs:100,seeking:true}),0);
    assert.equal(ui.listeningDelta(1,3,{elapsedMs:100}),0);
    assert.equal(ui.listeningDelta(1,1.25,{elapsedMs:250,paused:true}),0);
});
test("stable event ID survives failed transmission and checkpoint coalesces with terminal listen",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.setQueue("Test",["track-1"],0);
    const id=a.app.state.activeListeningEvent.id;
    a.app.state.activeListeningEvent.listenedMs=32000;
    a.setFailure(true);a.app.sendListeningCheckpoint();await settle();
    assert.equal(a.app.listeningOutbox.pending(),1);
    a.app.state.activeListeningEvent.listenedMs=42000;
    a.app.finishListeningEvent(false);await settle();
    a.setFailure(false);await a.app.listeningOutbox.flush();
    assert.equal(a.app.listeningOutbox.pending(),0);
    assert.equal(a.listeningRequests.length,1);
    assert.equal(a.listeningRequests[0].expected_user_id,"test-user");
    assert.equal(a.listeningRequests[0].events[0].id,id);
    assert.equal(a.listeningRequests[0].events[0].listened_ms,42000);
    assert.ok(!html.includes('state.lastPlayedMark'));
});
test("short plays become one skip, unplayed tracks create no event, and unload persists final event",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.setQueue("Test",["track-1"],0);
    a.app.state.activeListeningEvent.listenedMs=4000;
    a.app.sendListeningCheckpoint();
    assert.equal(a.app.listeningOutbox.pending(),0);
    a.app.finishListeningEvent(false,false);
    assert.equal(a.app.listeningOutbox.pending(),1);
    assert.equal(a.listeningRequests.length,0);
    await a.app.listeningOutbox.flush();
    assert.equal(a.listeningRequests[0].events[0].event_type,"skipped");
    a.app.setQueue("Test",["track-2"],0);
    a.app.finishListeningEvent(false);
    assert.equal(a.listeningRequests.length,1);
});

test("statistics buckets fill zero activity days and months across year boundary",()=>{
    const days=ui.statBuckets("2026-01-03","day",[{bucket:"2026-01-03",listened_ms:3600000}]);
    assert.equal(days.length,30);assert.equal(days[0].bucket,"2025-12-05");assert.equal(days[0].listened_ms,0);assert.equal(days[29].listened_ms,3600000);
    const months=ui.statBuckets("2026-01-31","month",[]);
    assert.equal(months[0].bucket,"2025-02");assert.equal(months[11].bucket,"2026-01");
    assert.equal(ui.statDuration(3660000),"1 h 1 min");
});
test("statistics scope changes use recorded time, separate collection counters, and never play music",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("stats");await settle();
    assert.equal(a.get("stat_listening_time").textContent,"1 h 0 min");
    assert.equal(a.get("stat_legacy_plays").textContent,"100");
    assert.equal(a.get("stat_total_plays").textContent,"3");
    assert.match(a.get("stat_daily_listening").innerHTML,/2026-12-10: 1 h 0 min/);
    a.get("stat_period").value="all";a.get("stat_period").emit("change");await settle();
    assert.equal(a.get("stat_listening_time").textContent,"2 h 0 min");
    assert.match(a.get("stat_trend_title").textContent,/last 12 months/);
    assert.equal(a.get("audio").playCalls,0);
});
test("statistics drilldown opens exact artist or track filter without changing playback",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("stats");await settle();
    a.app.state.queue=["track-1","track-2"];a.app.state.queueIndex=1;
    a.app.openStatsFocus("artist","Artist 0");
    assert.equal(a.app.state.visibleSongIds.length,15);
    a.app.openStatsFocus("track","track-0");
    assert.deepEqual(a.app.state.visibleSongIds,["track-0"]);
    a.app.clearLibraryFilters();assert.equal(a.app.state.visibleSongIds.length,120);
    assert.deepEqual(a.app.state.queue,["track-1","track-2"]);assert.equal(a.get("audio").playCalls,0);
});
test("failed statistics period change does not display previous period totals",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("stats");await settle();
    a.setFailure(true);a.get("stat_period").value="12m";a.get("stat_period").emit("change");await settle();
    assert.equal(a.get("stat_listening_time").textContent,"—");assert.match(a.get("stat_activity_status").textContent,/Could not load/);
    a.setFailure(false);await a.app.loadStatsActivity();assert.equal(a.get("stat_listening_time").textContent,"1 h 0 min");
});

test("revoking the current device stops playback, clears its session and signs out",async()=>{
    const a=createHarness(html,ui);await settle();
    a.get("nav_account").emit("click");await settle();
    a.get("settings_account_categories").emit("click",{target:{closest:()=>({hidden:false,dataset:{settingsAction:"account"}})}});await settle();
    a.app.state.playbackDeviceId="d1";a.app.state.queue=["track-0"];a.app.state.queueIndex=0;
    a.get("audio").src="/library/song/track-0";a.get("audio").paused=false;
    const button={dataset:{accountAction:"revoke-device",id:"d1"}};
    a.get(".settings-layout").emit("click",{target:{closest:()=>button}});
    await settle();
    assert.equal(a.get("audio").paused,true);assert.equal(a.get("audio").src,"");
    assert.equal(a.app.state.queue.length,0);assert.equal(a.window.location.href,"/auth/login");
    assert.equal(a.storage.has("music_device:test-user"),false);
});

test("revoking the current login session signs out after explicit confirmation",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("account");await settle();
    const button={dataset:{accountAction:"revoke-session",id:"s1"}};
    a.get(".settings-layout").emit("click",{target:{closest:()=>button}});await settle();
    assert.equal(a.window.location.href,"/auth/login");
    assert.equal(a.get("audio").paused,true);
});

test("canceling a device revocation leaves the device and playback untouched",async()=>{
    const a=createHarness(html,ui);await settle();a.app.setView("account");await settle();
    a.window.confirm=()=>false;
    a.app.state.playbackDeviceId="d1";a.app.state.queue=["track-0"];a.app.state.queueIndex=0;
    a.get("audio").src="/library/song/track-0";a.get("audio").paused=false;
    const button={dataset:{accountAction:"revoke-device",id:"d1"}};
    a.get(".settings-layout").emit("click",{target:{closest:()=>button}});await settle();
    assert.equal(a.window.location.href,"/");assert.equal(a.get("audio").paused,false);
    assert.equal(a.app.state.queue.length,1);
});

test("Settings expose personal account controls without server administration to regular users",async()=>{
    const a=createHarness(html,ui);await settle();
    a.get("nav_account").emit("click");await settle();
    assert.equal(a.get("settings_overview").hidden,false);
    assert.equal(a.get("settings_detail").hidden,true);
    assert.match(a.get("settings_preference_categories").innerHTML,/Playback[\s\S]*Appearance[\s\S]*Home[\s\S]*Library[\s\S]*Connection/);
    assert.match(a.get("settings_account_categories").innerHTML,/data-settings-action="admin" hidden/);
    a.get("settings_account_categories").emit("click",{target:{closest:()=>({hidden:false,dataset:{settingsAction:"account"}})}});await settle();
    assert.equal(a.get("settings_overview").hidden,true);
    assert.equal(a.get("settings_panel_account").hidden,false);
    assert.equal(a.get("settings_panel_account").hidden,false);
    assert.match(a.get("account_collections").innerHTML,/My collection/);
    assert.equal(a.get("share_collection_panel").hidden,false);
    assert.match(a.get("share_user_select").innerHTML,/Guest/);
    assert.equal(a.get("account_open_admin").hidden,true);
    a.get("settings_tab_connection").emit("click");
    assert.equal(a.get("settings_panel_connection").hidden,false);
    assert.equal(a.get("settings_connection_server").textContent,"https://music.example");
    assert.equal(a.get("settings_connection_transport").textContent,"HTTPS · encrypted in transit");
    assert.match(a.get("settings_connection_status").textContent,/connected/i);
    a.get("settings_connection_retry").emit("click");await settle();
    assert.equal(a.get("settings_connection_retry_status").textContent,"Connection refreshed.");
    a.get("settings_tab_appearance").emit("click");
    assert.equal(a.get("settings_panel_appearance").hidden,false);
    a.get("settings_toggle_navigation").emit("click");
    assert.equal(a.app.shellLayout.model().railCompact,true);
    a.get("settings_tab_devices").emit("click");
    assert.equal(a.get("settings_panel_devices").hidden,false);
    assert.equal(a.get("settings_panel_appearance").hidden,true);
    a.get("connection_settings").emit("click");await settle();
    assert.equal(a.get("view_account").hidden,false);
    assert.equal(a.get("settings_panel_connection").hidden,false,"the connection popover should open the Connection settings tab");
});

test("administrators enter a separate server workspace with role-gated sections",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.library.context.role="admin";
    a.get("nav_account").emit("click");await settle();
    assert.equal(a.get("settings_category_admin").hidden,false);
    a.get("settings_account_categories").emit("click",{target:{closest:()=>({hidden:false,dataset:{settingsAction:"account"}})}});await settle();
    assert.equal(a.get("account_open_admin").hidden,false);
    assert.equal(a.get("settings_panel_account").hidden,false);
    assert.doesNotMatch(a.get("settings_panel_account").innerHTML,/Create account|Global managed music limit/);
    a.get("account_open_admin").emit("click");await settle();
    assert.equal(a.get("view_admin").hidden,false);
    assert.equal(a.get("view_title").textContent,"Administration");
    assert.match(a.get("admin_collection_members").innerHTML,/Guest/);
    assert.match(a.get("server_status").innerHTML,/127\.0\.0\.1/);
    assert.match(a.get("server_import_roots").innerHTML,/Music root/);
    assert.match(a.get("account_users").innerHTML,/Test/);
    a.get("admin_tab_storage").emit("click");
    assert.equal(a.get("admin_panel_storage").hidden,false);
    assert.equal(a.get("admin_panel_overview").hidden,true);
    a.get("admin_tab_diagnostics").emit("click");
    a.get("admin_run_diagnostics").emit("click");await settle();
    assert.match(a.get("admin_diagnostics_results").innerHTML,/System information/);
    assert.match(a.get("admin_diagnostics_results").innerHTML,/Available/);
});

test("server restore creates a safety backup before restoring the selected library backup",async()=>{
    const a=createHarness(html,ui);await settle();
    a.app.state.library.context.role="admin";
    a.app.setView("account");await settle();
    a.get("server_backup_select").value="library_backup_test.json";
    await a.app.restoreServerBackup();
    assert.deepEqual(a.backupRequests,["backup","restore"]);
    assert.match(a.get("server_backup_status").textContent,/safety_backup\.json/);
});
