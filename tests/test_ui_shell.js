"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const ui = require("../static/ui-shell.js");
const html = fs.readFileSync(path.join(__dirname,"../templates/library.html"),"utf8");

test("desktop and compact layout preserve a usable workspace",()=>{
    for (const width of [1180,1366,1920]) {
        const g=ui.geometry(width,{railWidth:340,queueWidth:440});
        assert.ok(width-g.railTrack-g.queueTrack>=420);
    }
    assert.equal(ui.geometry(1920,{}).railTrack,216);
    assert.equal(ui.geometry(1920,{}).queueTrack,300);
    const collapsed=ui.geometry(1366,{railCollapsed:true,queueOpen:false});
    assert.equal(collapsed.railTrack,60); assert.equal(collapsed.queueTrack,0);
    const narrow=ui.geometry(390,{});
    assert.equal(narrow.railTrack,0); assert.equal(narrow.railVisible,false);
    assert.equal(ui.geometry(390,{}, {rail:true}).railVisible,true);
    const compact=ui.geometry(800,{}, {queue:true});
    assert.equal(compact.queueVisible,true); assert.equal(compact.queueTrack,0);
});
test("preferences clamp invalid panel sizes",()=>{
    assert.deepEqual(ui.normalizePreferences(null),{railWidth:216,queueWidth:300,railCollapsed:false,queueOpen:true});
    assert.equal(ui.normalizePreferences({railWidth:999}).railWidth,340);
    assert.equal(ui.normalizePreferences({queueWidth:1}).queueWidth,260);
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
    const ids=[...html.matchAll(/\bid=["']([^"']+)["']/g)].map(m=>m[1]);
    assert.equal(ids.length,new Set(ids).size);
    for(const m of html.matchAll(/(?:\$|querySelector(?:All)?)\(\s*["']#([A-Za-z][\w-]*)["']/g)) assert.ok(ids.includes(m[1]),m[1]);
    assert.equal((html.match(/<audio id="audio"/g)||[]).length,1);
});
test("approved shell bindings and distinct playlist search are present",()=>{
    for(const id of ["nav_favorites","pinned_shortcuts","btn_toggle_rail","btn_toggle_inspector","btn_close_inspector","rail_resize","queue_resize","connection_details","library_state_panel","playlist_search"]) assert.match(html,new RegExp('id="'+id+'"'));
    assert.ok(html.includes('setQueue(data.name, rows.map(x => x.video_id), idx)'));
    assert.ok(!html.includes("setInspectorHidden("));
});
