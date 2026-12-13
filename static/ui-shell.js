/* Shared website shell. No playback ownership or server mutations. */
(function (root, factory) {
    const api = factory();
    if (typeof module === "object" && module.exports) module.exports = api;
    else root.MusicShell = api;
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
    "use strict";
    const paths = {
        home: '<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z"/>',
        music: '<path d="M9 18V5l12-2v13M9 5l12-2"/><ellipse cx="6" cy="18" rx="3" ry="3"/><ellipse cx="18" cy="16" rx="3" ry="3"/>',
        list: '<path d="M4 6h16M4 12h16M4 18h10"/>',
        stats: '<path d="M4 20V4m0 16h16M8 16v-5m5 5V7m5 9V3"/>',
        settings: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3M5 5l2 2m10 10 2 2M19 5l-2 2M7 17l-2 2"/><circle cx="12" cy="12" r="8"/>',
        menu: '<path d="M4 6h16M4 12h16M4 18h16"/>',
        queue: '<path d="M3 5h18M3 10h18M3 15h11M16 14l5 4-5 4z"/>',
        play: '<path d="m8 5 12 7-12 7z" fill="currentColor" stroke="none"/>',
        stop: '<rect x="6" y="6" width="12" height="12" rx="1" fill="currentColor"/>',
        pause: '<path d="M9 5v14m6-14v14" stroke-width="4"/>',
        previous: '<path d="M5 5v14m14-14L8 12l11 7z" fill="currentColor"/>',
        next: '<path d="M19 5v14M5 5l11 7-11 7z" fill="currentColor"/>',
        shuffle: '<path d="M3 5h2c5 0 9 14 14 14h2m-4-4 4 4-4 4M3 19h2c2 0 4-3 6-7s5-7 8-7h2m-4-4 4 4-4 4"/>',
        repeat: '<path d="m17 2 4 4-4 4M3 11V8a2 2 0 0 1 2-2h16M7 22l-4-4 4-4m14-1v3a2 2 0 0 1-2 2H3"/>',
        repeatOne: '<path d="m17 2 4 4-4 4M3 11V8a2 2 0 0 1 2-2h16M7 22l-4-4 4-4m14-1v3a2 2 0 0 1-2 2H3M11 10l2-1v6"/>',
        volume: '<path d="M3 9h4l5-4v14l-5-4H3zM16 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14"/>',
        mute: '<path d="M3 9h4l5-4v14l-5-4H3zM16 9l5 6m0-6-5 6"/>',
        refresh: '<path d="M20 7v5h-5M4 17v-5h5"/><path d="M5 8a8 8 0 0 1 13-3l2 3M19 16a8 8 0 0 1-13 3l-2-3"/>',
        close: '<path d="m6 6 12 12M18 6 6 18"/>',
        heart: '<path d="M20.8 4.7a5.4 5.4 0 0 0-7.6 0L12 5.9l-1.2-1.2a5.4 5.4 0 0 0-7.6 7.6L12 21l8.8-8.7a5.4 5.4 0 0 0 0-7.6z"/>',
        heartFilled: '<path d="M20.8 4.7a5.4 5.4 0 0 0-7.6 0L12 5.9l-1.2-1.2a5.4 5.4 0 0 0-7.6 7.6L12 21l8.8-8.7a5.4 5.4 0 0 0 0-7.6z" fill="currentColor"/>',
        clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
        album: '<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="12" cy="12" r="4"/>',
        spark: '<path d="m12 3 1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z"/>',
        more: '<circle cx="5" cy="12" r="1.5" fill="currentColor"/><circle cx="12" cy="12" r="1.5" fill="currentColor"/><circle cx="19" cy="12" r="1.5" fill="currentColor"/>',
        up: '<path d="m6 15 6-6 6 6"/>', down: '<path d="m6 9 6 6 6-6"/>',
        pin: '<path d="m16 3 5 5-4 2-2 5-2 2-6-6 2-2 5-2zM9 15l-6 6"/>',
        edit: '<path d="m14 5 5 5M4 20l5-1 12-12-5-5L4 14z"/>',
        search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
        user: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
        device: '<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M9 17h6"/>',
        shield: '<path d="M12 22s8-4 8-11V5l-8-3-8 3v6c0 7 8 11 8 11z"/><path d="m9 12 2 2 4-4"/>'
    };
    function icon(name) {
        return paths[name] ? '<svg class="ui-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">' + paths[name] + '</svg>' : "";
    }
    function setIcon(element, name, label) {
        if (!element) return;
        element.innerHTML = icon(name);
        if (label) { element.title = label; element.setAttribute("aria-label", label); }
    }
    function settingRow({id, icon:iconName, label, description, action, hidden=false}={}) {
        const escape = value => String(value ?? "").replace(/[&<>"']/g, ch => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[ch]));
        const safeId=escape(id), safeAction=escape(action);
        return `<button type="button" class="setting-row settings-category" id="${safeId}" data-settings-action="${safeAction}"${hidden?" hidden":""}><span class="settings-category-icon">${icon(iconName)}</span><span class="settings-category-copy"><strong>${escape(label)}</strong><small>${escape(description)}</small></span><span class="settings-category-chevron" aria-hidden="true">›</span></button>`;
    }
    function countLabel(value, singular, plural) {
        const count = Math.max(0, Math.floor(Number(value) || 0));
        return count + " " + (count === 1 ? singular : (plural || singular + "s"));
    }
    function countRangeLabel(visible, total, singular) {
        const shown = Math.max(0, Math.floor(Number(visible) || 0));
        const all = Math.max(0, Math.floor(Number(total) || 0));
        return shown === all ? countLabel(all, singular) : shown + " of " + countLabel(all, singular);
    }
    function formatDuration(seconds) {
        const value = Number(seconds);
        if (!Number.isFinite(value) || value <= 0) return "—";
        const safe = Math.floor(value), hours = Math.floor(safe / 3600), minutes = Math.floor(safe % 3600 / 60), remainder = safe % 60;
        return hours > 0 ? `${hours}:${String(minutes).padStart(2, "0")}:${String(remainder).padStart(2, "0")}` : `${minutes}:${String(remainder).padStart(2, "0")}`;
    }
    function durationLabelFromCounts(totalSeconds, knownTracks, unknownTracks) {
        const known = Math.max(0, Math.floor(Number(knownTracks) || 0));
        const unknown = Math.max(0, Math.floor(Number(unknownTracks) || 0));
        const duration = formatDuration(totalSeconds);
        if (unknown > 0) return known > 0 ? `${duration} known · Duration missing for ${countLabel(unknown, "track")}` : `Duration unknown for ${countLabel(unknown, "track")}`;
        return known > 0 ? duration : "—";
    }
    function durationSummary(rows, getDuration = row => row?.duration_seconds) {
        let totalSeconds = 0, knownTracks = 0, unknownTracks = 0;
        for (const row of rows || []) {
            const value = Number(getDuration(row));
            if (Number.isFinite(value) && value > 0) { totalSeconds += Math.floor(value); knownTracks++; }
            else unknownTracks++;
        }
        return { totalSeconds, knownTracks, unknownTracks, totalTracks:knownTracks + unknownTracks,
            label:durationLabelFromCounts(totalSeconds, knownTracks, unknownTracks) };
    }
    function trackIdentity(title, artist, classAliases = {}) {
        const text = value => String(value || "").replace(/[&<>"']/g, ch => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[ch]));
        const aliases = value => String(value || "").split(/\s+/).filter(name => /^[a-zA-Z0-9_-]+$/.test(name)).join(" ");
        const titleAlias = aliases(classAliases.title), artistAlias = aliases(classAliases.artist);
        return '<span class="track-identity"><strong class="track-identity-title' + (titleAlias ? " " + titleAlias : "") + '">' + text(title || "Untitled track") + '</strong><small class="track-identity-artist' + (artistAlias ? " " + artistAlias : "") + '">' + text(artist || "Unknown artist") + '</small></span>';
    }
    function trackArtworkFallback() {
        return '<span class="track-art-fallback" aria-hidden="true"></span>';
    }
    const defaults = Object.freeze({ railWidth:212, queueWidth:276, railCollapsed:false, queueOpen:true });
    function clamp(value,min,max,fallback) {
        const n = Number(value);
        return Math.max(min, Math.min(max, Number.isFinite(n) ? n : fallback));
    }
    function normalizePreferences(raw) {
        const p = raw && typeof raw === "object" ? raw : {};
        return {
            railWidth:clamp(p.railWidth ?? defaults.railWidth,184,340,212),
            queueWidth:clamp(p.queueWidth ?? defaults.queueWidth,260,440,276),
            railCollapsed:p.railCollapsed === true,
            queueOpen:p.queueOpen !== false
        };
    }
    function geometry(width, raw, overlay = {}) {
        const p = normalizePreferences(raw);
        const mode = width >= 1180 ? "wide" : width >= 780 ? "middle" : "narrow";
        const railCompact = mode !== "narrow" && (width < 960 ? !overlay.rail : p.railCollapsed);
        const railVisible = mode !== "narrow" || !!overlay.rail;
        const queueVisible = mode === "wide" ? p.queueOpen : !!overlay.queue;
        const railWidth = railCompact ? 60 : p.railWidth;
        const queueWidth = mode === "wide" ? Math.min(p.queueWidth, Math.max(260,width-railWidth-420)) : Math.min(p.queueWidth,width);
        return { mode, railCompact, railVisible, queueVisible, railWidth, queueWidth,
            railTrack:mode === "narrow" ? 0 : (width < 960 ? 60 : railWidth),
            queueTrack:mode === "wide" && queueVisible ? queueWidth : 0 };
    }
    function connectionPresentation(phase, ready) {
        const states = {
            loading:["Connecting","Loading your music library…"],
            refreshing:["Refreshing","Refreshing your music library…"],
            ready:["Connected","Music library is up to date."],
            unreachable:["Disconnected",ready?"Server unavailable. Showing the last loaded library. Retry to refresh.":"Could not reach the server. Your library has not been loaded."],
            forbidden:["Access denied","The server refused access to this library."],
            auth:["Sign in required","Your session has expired. Sign in again."],
            error:["Could not refresh",ready?"Could not refresh. Showing the last loaded library.":"Could not load the library. Retry to continue."]
        };
        return states[phase] || states.error;
    }
    function createLayout(doc, win, onChange) {
        const get = id => doc.getElementById(id);
        const shell = get("shell"), rail = get("navigation_rail"), inspector = get("inspector");
        const railToggle = get("btn_toggle_rail"), queueToggle = get("btn_toggle_inspector"), scrim = get("panel_scrim");
        const storageKey = "personal_music_shell_v1";
        let prefs = normalizePreferences();
        try {
            const saved = win.localStorage.getItem(storageKey);
            prefs = normalizePreferences(saved ? JSON.parse(saved) : {queueOpen:win.localStorage.getItem("sp_lite_inspector_hidden") !== "1"});
        } catch (_) {}
        let overlays = {rail:false,queue:false}, previousMode = "";
        const save = () => { try { win.localStorage.setItem(storageKey,JSON.stringify(prefs)); } catch (_) {} };
        const model = () => geometry(win.innerWidth,prefs,overlays);
        function render() {
            let g = model();
            const breakpoint = g.mode + (g.mode === "middle" && win.innerWidth < 960 ? "-compact" : "");
            if (previousMode && previousMode !== breakpoint) {
                overlays = {rail:false,queue:false}; g = model();
            }
            previousMode = breakpoint;
            shell.dataset.layout = g.mode;
            shell.classList.toggle("rail-overlay-open",g.mode === "middle" && win.innerWidth < 960 && !!overlays.rail);
            shell.style.setProperty("--rail-track",g.railTrack+"px");
            shell.style.setProperty("--queue-track",g.queueTrack+"px");
            shell.style.setProperty("--queue-overlay-width",g.queueWidth+"px");
            rail.hidden = !g.railVisible;
            rail.classList.toggle("rail-compact",g.railCompact);
            inspector.hidden = !g.queueVisible;
            railToggle.setAttribute("aria-expanded",String(g.railVisible && !g.railCompact));
            queueToggle.setAttribute("aria-expanded",String(g.queueVisible));
            queueToggle.classList.toggle("active",g.queueVisible);
            scrim.hidden = !(g.mode === "narrow" && g.railVisible || g.mode !== "wide" && g.queueVisible || g.mode === "middle" && !!overlays.rail);
            get("rail_resize").hidden = g.mode === "narrow" || win.innerWidth < 960 || g.railCompact;
            get("queue_resize").hidden = g.mode !== "wide";
            get("rail_resize").setAttribute("aria-valuenow",String(g.railWidth));
            get("queue_resize").setAttribute("aria-valuenow",String(g.queueWidth));
            if (onChange) onChange(g);
            return g;
        }
        function toggleRail() {
            const g = model();
            if (g.mode === "narrow") { overlays.rail = !overlays.rail; if (overlays.rail) overlays.queue = false; }
            else if (win.innerWidth < 960) {
                overlays.rail = !overlays.rail; if(overlays.rail) overlays.queue=false;
            } else { prefs.railCollapsed = !prefs.railCollapsed; save(); }
            render();
        }
        function setQueueOpen(open) {
            if (model().mode === "wide") { prefs.queueOpen = !!open; save(); }
            else { overlays.queue = !!open; if(open) overlays.rail = false; }
            render();
        }
        function closeOverlays() { overlays = {rail:false,queue:false}; render(); }
        function resizePanel(side,value) {
            if (side === "rail") prefs.railWidth = clamp(value,184,340,212);
            else prefs.queueWidth = clamp(value,260,440,276);
            render();
        }
        function bindResize(id,side) {
            const el = get(id);
            let drag = null;
            el.addEventListener("pointerdown", e => {
                if(e.button !== 0) return;
                const g = model();
                drag = {x:e.clientX,width:side==="rail"?g.railWidth:g.queueWidth,id:e.pointerId};
                el.setPointerCapture(e.pointerId);
                e.preventDefault();
            });
            el.addEventListener("pointermove", e => {
                if(drag && drag.id === e.pointerId) resizePanel(side,drag.width+(e.clientX-drag.x)*(side==="rail"?1:-1));
            });
            const end = e => { if(drag && drag.id===e.pointerId) { drag=null; save(); } };
            el.addEventListener("pointerup",end); el.addEventListener("pointercancel",end); el.addEventListener("lostpointercapture",end);
            el.addEventListener("keydown", e => {
                if(!["ArrowLeft","ArrowRight"].includes(e.key)) return;
                e.preventDefault(); e.stopPropagation();
                const g=model(), delta=(e.key==="ArrowRight"?16:-16)*(side==="rail"?1:-1);
                resizePanel(side,(side==="rail"?g.railWidth:g.queueWidth)+delta); save();
            });
        }
        railToggle.addEventListener("click",toggleRail);
        queueToggle.addEventListener("click",()=>setQueueOpen(!model().queueVisible));
        get("btn_close_inspector").addEventListener("click",()=>{setQueueOpen(false);queueToggle.focus();});
        scrim.addEventListener("click",closeOverlays);
        win.addEventListener("resize",render);
        doc.addEventListener("keydown",e=>{if(e.key==="Escape"&&(overlays.rail||overlays.queue)) closeOverlays();});
        bindResize("rail_resize","rail"); bindResize("queue_resize","queue");
        render();
        return {render,model,toggleRail,setQueueOpen,closeOverlays,resizePanel};
    }
    function homeDraft(enabled, known, rules) {
        const ids = [...new Set(enabled.filter(id => known.includes(id)))];
        return { order:[...ids,...known.filter(id => !ids.includes(id))], enabled:[...ids], rules:JSON.parse(JSON.stringify(rules || {})), changes:{} };
    }
    function moveHomeSection(draft,id,direction) {
        const index=draft.order.indexOf(id), next=index+direction;
        if(index<0||next<0||next>=draft.order.length)return;
        [draft.order[index],draft.order[next]]=[draft.order[next],draft.order[index]];
    }
    function homeDraftPayload(draft) {
        return {home_sections:draft.order.filter(id=>draft.enabled.includes(id)),home_rules:draft.changes};
    }
    function resetHomeDraft(draft,order,rules) {
        const reset=homeDraft(order,draft.order,rules);
        reset.changes=Object.fromEntries(Object.keys(rules).map(id=>[id,null]));
        return reset;
    }
    const numericFields=["duration_seconds","play_count","skip_count"];
    const dateFields=["added_at","last_played_at"];
    const listFields=["custom_tags","playlist_ids"];
    const comparisonLabels={eq:"is",neq:"is not",contains:"contains",not_contains:"does not contain",gt:"greater than",gte:"at least",lt:"less than",lte:"at most",in:"is one of",not_in:"is not one of",older_than_days:"more than N days ago"};
    function ruleOperators(field) {
        const keys=field==="favorite"?["eq","neq"]:numericFields.includes(field)?["eq","neq","gt","gte","lt","lte"]:dateFields.includes(field)?["eq","neq","gt","gte","lt","lte","older_than_days","contains","not_contains","in","not_in"]:listFields.includes(field)?["contains","not_contains","eq","neq"]:["contains","not_contains","eq","neq","gt","gte","lt","lte","in","not_in"];
        return keys.map(key=>[key,comparisonLabels[key]]);
    }
    function parseRuleValue(field,operator,raw) {
        raw=String(raw??"").trim();
        if(!ruleOperators(field).some(([op])=>op===operator))throw Error("This comparison is not valid for the selected property.");
        if(operator==="older_than_days"){
            const n=Number(raw);
            if(!raw||!Number.isInteger(n)||n<1||n>36500)throw Error("Enter 1 to 36500 days.");
            return n;
        }
        if(numericFields.includes(field)){
            const n=Number(raw);
            if(!raw||!Number.isFinite(n))throw Error("Enter a valid number.");
            return n;
        }
        if(field==="favorite"){
            if(!/^(true|false)$/i.test(raw))throw Error("Choose true or false.");
            return raw.toLowerCase()==="true";
        }
        if(["in","not_in"].includes(operator)||listFields.includes(field)&&["eq","neq"].includes(operator)){
            let values;
            try{values=JSON.parse(raw);}catch(_){throw Error("Enter a JSON list of text values, for example [\"Jazz\",\"Rock\"].");}
            if(!Array.isArray(values)||values.some(v=>typeof v!=="string"))throw Error("Enter a list of text values.");
            return values;
        }
        if(!raw&&!["eq","neq"].includes(operator))throw Error("Enter a comparison value.");
        return raw;
    }
    function libraryRows(songs,{search="",filter="all",sort="recent",homeIds=null,ruleIds=null,ruleSort=false}={}) {
        const byId=new Map(songs.map(row=>[row.video_id,row]));
        let rows=(homeIds||ruleIds&&ruleSort)?(homeIds||ruleIds).map(id=>byId.get(id)).filter(Boolean):songs.slice();
        if(ruleIds){const allowed=new Set(ruleIds);rows=rows.filter(row=>allowed.has(row.video_id));}
        const q=search.trim().toLowerCase();
        if(q)rows=rows.filter(row=>[row.title,row.artist,row.album,row.genre,...(row.tags||[])].some(value=>String(value||"").toLowerCase().includes(q)));
        if(filter==="available")rows=rows.filter(row=>row.health_status==="ok");
        else if(filter==="missing")rows=rows.filter(row=>row.health_status!=="ok");
        else if(filter==="favorites")rows=rows.filter(row=>row.favorite);
        else if(filter==="never")rows=rows.filter(row=>!row.play_count);
        else if(filter.startsWith("tag:")){const tag=decodeURIComponent(filter.slice(4)).toLowerCase();rows=rows.filter(row=>(row.tags||[]).some(v=>String(v).toLowerCase()===tag));}
        if(homeIds||ruleSort)return rows;
        const compareText=(a,b)=>String(a||"").localeCompare(String(b||""),undefined,{sensitivity:"base"});
        const comparators={recent:(a,b)=>compareText(b.added_at,a.added_at),oldest:(a,b)=>compareText(a.added_at,b.added_at),az:(a,b)=>compareText(a.title,b.title),za:(a,b)=>compareText(b.title,a.title),artist:(a,b)=>compareText(a.artist,b.artist)||compareText(a.title,b.title),album:(a,b)=>compareText(a.album,b.album)||compareText(a.title,b.title),plays:(a,b)=>(b.play_count||0)-(a.play_count||0),most:(a,b)=>(b.play_count||0)-(a.play_count||0),least:(a,b)=>(a.play_count||0)-(b.play_count||0),duration:(a,b)=>(a.duration_seconds||0)-(b.duration_seconds||0),duration_desc:(a,b)=>(b.duration_seconds||0)-(a.duration_seconds||0)};
        return rows.sort(comparators[sort]||comparators.recent);
    }
    function orderedSelection(visible,selected){return visible.filter(id=>selected.has(id));}
    function playlistOverview(manual,smart,query="",filter="all",sort="pinned"){
        const q=query.trim().toLowerCase();
        const rows=[...manual,...smart.map(p=>({...p,type:"smart"}))].filter(p=>(filter==="all"||filter==="imported"&&p.type!=="local"&&p.type!=="smart"||p.type===filter)&&String(p.name||"").toLowerCase().includes(q));
        const name=(a,b)=>String(a.name||"").localeCompare(String(b.name||""),undefined,{sensitivity:"base"});
        return rows.sort((a,b)=>sort==="count"?(b.count||0)-(a.count||0)||name(a,b):sort==="name"?name(a,b):sort==="updated"?(Date.parse(b.updated_at||"")||0)-(Date.parse(a.updated_at||"")||0)||name(a,b):Number(!!b.pinned)-Number(!!a.pinned)||name(a,b));
    }
    function shuffledCopy(values,random=Math.random){
        const result=values.slice();
        for(let i=result.length-1;i>0;i--){const k=Math.floor(random()*(i+1));[result[i],result[k]]=[result[k],result[i]];}
        return result;
    }
    function intelligentShuffle(tracks,options={},random=Math.random,now=Date.now()){
        const remaining=tracks.slice(),result=[];
        const enabled={avoidSameArtist:options.avoidSameArtist!==false,favorFavorites:!!options.favorFavorites,discoverLessPlayed:!!options.discoverLessPlayed,downRankSkipped:!!options.downRankSkipped};
        const artistOf=track=>String(track.artist||"").trim().toLocaleLowerCase();
        const weight=track=>{
            let value=3;
            if(enabled.favorFavorites&&track.favorite)value+=2;
            if(enabled.discoverLessPlayed){
                const plays=Math.max(0,Number(track.play_count)||0);
                value+=plays<=0?3:plays<=2?2:plays<=10?1:0;
                const last=Date.parse(track.last_played_at||"");
                const age=Number.isFinite(last)?Math.max(0,Math.floor((now-last)/86400000)):-1;
                value+=age>=90?2:age>=30?1:0;
            }
            if(enabled.downRankSkipped)value=Math.max(1,value-Math.max(0,Math.min(2,Number(track.skip_count)||0)));
            return value;
        };
        while(remaining.length){
            const previous=artistOf(result[result.length-1]||{});
            let candidates=remaining.map((track,index)=>index);
            if(enabled.avoidSameArtist&&previous){const spaced=candidates.filter(index=>artistOf(remaining[index])!==previous);if(spaced.length)candidates=spaced;}
            if(enabled.avoidSameArtist){
                const counts=new Map();for(const track of remaining){const artist=artistOf(track);if(artist)counts.set(artist,(counts.get(artist)||0)+1);}
                const orderedCounts=[...counts.values()].sort((a,b)=>b-a),maximum=orderedCounts[0]||0,second=orderedCounts[1]||0,afterCount=remaining.length-1;
                const viable=candidates.filter(index=>{
                    const artist=artistOf(remaining[index]),count=artist?counts.get(artist)||0:0;
                    const maxAfter=count===maximum?Math.max(maximum-1,second):maximum;
                    const blockedAfter=artist?count-1:0;
                    return maxAfter<=Math.ceil(afterCount/2)&&(!artist||blockedAfter<=Math.floor(afterCount/2));
                });
                if(viable.length)candidates=viable;
            }
            const weighted=[];
            for(const index of candidates)for(let n=0;n<weight(remaining[index]);n++)weighted.push(index);
            const selected=weighted[Math.min(weighted.length-1,Math.floor(random()*weighted.length))];
            result.push(remaining.splice(selected,1)[0]);
        }
        return result;
    }
    function moveItem(values,from,to){
        if(!Number.isInteger(from)||!Number.isInteger(to)||from<0||to<0||from>=values.length||to>=values.length||from===to)return null;
        const result=values.slice(),[item]=result.splice(from,1);result.splice(to,0,item);return result;
    }
    function moveUpcomingQueueItem(queue,currentIndex,from,to){
        if(!Array.isArray(queue)||!Number.isInteger(currentIndex)||!Number.isInteger(from)||!Number.isInteger(to))return null;
        if(from<=currentIndex||to<=currentIndex)return null;
        return moveItem(queue,from,to);
    }
    function builderQuery(query,quick,advanced){
        const filters=[];
        if(query.trim())filters.push({logic:"or",rules:["title","artist","album","genre","custom_tags"].map(field=>({field,operator:"contains",value:query.trim()}))});
        if(quick)filters.push(quick);
        if(advanced)filters.push({logic:advanced.logic||"and",rules:advanced.rules||[]});
        return {logic:"and",rules:filters,limit:advanced?.limit||5000,...(advanced?.sort?{sort:advanced.sort}:{})};
    }
    function createPreviewController(main,preview,{onState=()=>{},onError=()=>{},beforeStart=()=>{},canResume=()=>true,audioElements=[]}={}){
        let snapshot=null,generation=0,trackId=null;
        const currentMain=()=>typeof main==="function"?main():main;
        function stop(resume=true){
            if(!snapshot)return;
            const saved=snapshot;snapshot=null;trackId=null;generation++;
            preview.pause();preview.removeAttribute("src");preview.load();onState(null);
            const active=currentMain();
            if(resume&&saved.wasPlaying&&active.getAttribute("src")===saved.source&&canResume()){
                active.play().catch(()=>onError("Preview stopped. Press Play to resume your music."));
            }
        }
        function fail(message){stop(true);onError(message);}
        async function start(id,source){
            if(!snapshot){
                beforeStart();
                const active=currentMain();
                snapshot={source:active.getAttribute("src"),wasPlaying:!active.paused};
                active.pause();
            }
            const request=++generation;trackId=id;preview.pause();
            const active=currentMain();
            preview.volume=active.volume;preview.muted=active.muted;
            preview.src=source;onState(id);
            try{await preview.play();if(request===generation&&!snapshot)preview.pause();}
            catch(error){if(request===generation&&snapshot)fail("Preview unavailable. Main playback restored.");}
        }
        preview.addEventListener("ended",()=>{if(snapshot&&preview.ended!==false)stop(true);});
        preview.addEventListener("error",()=>{if(snapshot&&preview.error)fail("Preview could not be played. Main playback restored.");});
        for(const element of (audioElements.length?audioElements:[currentMain()]))element.addEventListener("volumechange",()=>{const active=currentMain();preview.volume=active.volume;preview.muted=active.muted;});
        return {start,stop,active:()=>!!snapshot,track:()=>trackId};
    }
    function nextQueueIndex(queue,index,direction,repeat,available=()=>true){
        const step=direction<0?-1:1;
        let pos=index<0?(step>0?-1:queue.length):index;
        for(let i=0;i<queue.length;i++){
            pos+=step;
            if(pos<0||pos>=queue.length){if(repeat!=="all")return -1;pos=pos<0?queue.length-1:0;}
            if(available(queue[pos]))return pos;
        }
        return -1;
    }
    function shuffleUpcoming(queue,index,random=Math.random){
        const split=Math.max(0,index+1);
        return [...queue.slice(0,split),...shuffledCopy(queue.slice(split),random)];
    }
    function queueRemove(queue,index,removeIndex){
        if(!Number.isInteger(removeIndex)||removeIndex<0||removeIndex>=queue.length)return null;
        const result=queue.slice();result.splice(removeIndex,1);
        return {queue:result,index:removeIndex<index?index-1:removeIndex===index?-1:index,removedCurrent:removeIndex===index};
    }
    function listeningDelta(previous,current,{paused=false,seeking=false,rate=1,elapsedMs=0}={}){
        if(paused||seeking||previous==null||!Number.isFinite(current)||!Number.isFinite(previous))return 0;
        const delta=current-previous;
        const plausible=Math.min(4,Math.max(.35,elapsedMs/1000*Math.max(.25,rate)+.35));
        return delta>0&&delta<=plausible?Math.round(delta*1000):0;
    }
    function createListeningOutbox({storage,scope,send,onStatus=()=>{},onAccepted=()=>{}}){
        // Independent storage keys avoid overwriting unrelated events in another tab.
        // Stable event IDs make retrying an acknowledged request idempotent.
        let running=null;
        const memory=new Map();
        const prefix=user=>"music_listening_outbox_v1:"+encodeURIComponent(user)+":";
        function records(user){
            if(!user)return [];
            const p=prefix(user), result=new Map();
            try{
                for(let i=0;i<storage.length;i++){
                    const key=storage.key(i);
                    if(!key||!key.startsWith(p))continue;
                    const value=storage.getItem(key);
                    if(value){const event=JSON.parse(value);if(event&&typeof event.id==="string")result.set(key,event);}
                }
            }catch(_){}
            for(const [key,event] of memory)if(key.startsWith(p))result.set(key,event);
            return [...result.entries()];
        }
        function enqueue(event){
            const user=scope();
            if(!user)return false;
            const key=prefix(user)+event.id, saved=records(user).find(([k])=>k===key)?.[1];
            if(saved&&saved.final&&!event.final)return true;
            const value={...event,listened_ms:Math.max(saved?.listened_ms||0,event.listened_ms)};
            try{storage.setItem(key,JSON.stringify(value));memory.delete(key);}
            catch(_){memory.set(key,value);onStatus("Listening history is pending in memory; local storage is unavailable.");}
            return true;
        }
        function flush(){
            if(running)return running;
            const user=scope();
            if(!user||!records(user).length)return Promise.resolve(false);
            running=(async()=>{
                let acceptedAny=false;
                try{
                    while(scope()===user&&records(user).length){
                        const batch=records(user).slice(0,100);
                        const response=await send(user,batch.map(([,e])=>{const {final,...payload}=e;return payload;}));
                        if(scope()!==user)return false;
                        const accepted=new Set(response.accepted||[]),rejected=new Set(response.rejected||[]);
                        if(!batch.some(([,e])=>accepted.has(e.id)||rejected.has(e.id)))throw Error("No listening events acknowledged");
                        for(const [key,event] of batch){
                            if(!accepted.has(event.id)&&!rejected.has(event.id))continue;
                            const latest=records(user).find(([k])=>k===key)?.[1];
                            if(JSON.stringify(latest)!==JSON.stringify(event))continue;
                            try{storage.removeItem(key);}catch(_){throw Error("Unable to clear acknowledged event");}
                            memory.delete(key);
                        }
                        acceptedAny=acceptedAny||accepted.size>0;
                        if(rejected.size)onStatus("Some listening events were rejected by the server.");
                        else onStatus(records(user).length?"Listening history synchronization pending.":"Listening history synchronized.");
                    }
                    if(acceptedAny&&scope()===user)onAccepted();
                    return true;
                }catch(_){if(scope()===user)onStatus("Listening history pending; will retry on playback or reconnect.");return false;}
            })().finally(()=>{running=null;});
            return running;
        }
        return {enqueue,flush,pending:()=>records(scope()).length};
    }
    function statDuration(ms){
        const seconds=Math.max(0,Math.floor((Number(ms)||0)/1000));
        const hours=Math.floor(seconds/3600),minutes=Math.floor(seconds%3600/60);
        return hours?hours+" h "+minutes+" min":minutes?minutes+" min "+seconds%60+" s":seconds+" s";
    }
    function statAxisDuration(ms){
        const seconds=Math.max(0,Math.floor((Number(ms)||0)/1000));
        const hours=Math.floor(seconds/3600),minutes=Math.floor(seconds%3600/60);
        return hours?hours+"h":minutes?minutes+"m":seconds+"s";
    }
    function statAxisCeiling(ms){
        const value=Math.max(60000,Number(ms)||0);
        const step=value<=5*60000?60000:value<=30*60000?5*60000:value<=60*60000?15*60000:value<=12*3600000?3600000:6*3600000;
        return Math.ceil(value/step)*step;
    }
    function statBuckets(anchor,unit,values){
        const date=new Date(anchor+"T00:00:00Z");
        if(!Number.isFinite(date.getTime()))return [];
        const daily=unit==="day",count=daily?30:12;
        const byBucket=new Map((values||[]).map(row=>[row.bucket,Math.max(0,Number(row.listened_ms)||0)]));
        const result=[];
        for(let i=count-1;i>=0;i--){
            const d=new Date(date.getTime());
            if(daily)d.setUTCDate(d.getUTCDate()-i);
            else{d.setUTCDate(1);d.setUTCMonth(d.getUTCMonth()-i);}
            const bucket=d.toISOString().slice(0,daily?10:7);
            result.push({bucket,listened_ms:byBucket.get(bucket)||0});
        }
        return result;
    }
    return {icon,setIcon,settingRow,trackIdentity,trackArtworkFallback,countLabel,countRangeLabel,formatDuration,durationLabelFromCounts,durationSummary,normalizePreferences,geometry,connectionPresentation,createLayout,homeDraft,moveHomeSection,homeDraftPayload,resetHomeDraft,ruleOperators,parseRuleValue,libraryRows,orderedSelection,playlistOverview,shuffledCopy,intelligentShuffle,moveItem,moveUpcomingQueueItem,builderQuery,createPreviewController,nextQueueIndex,shuffleUpcoming,queueRemove,listeningDelta,createListeningOutbox,statDuration,statAxisDuration,statAxisCeiling,statBuckets};
});
