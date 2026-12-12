"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const BrowserAudio = require("../static/browser-audio.js");

class Param {
    constructor(value=0) { this.value=value; this.targets=[]; }
    setTargetAtTime(value,time,constant) { this.targets.push({value,time,constant}); this.value=value; }
}
class Node {
    constructor() { this.connections=[]; }
    connect(node) { this.connections.push(node); }
}
class Filter extends Node { constructor() { super(); this.frequency=new Param(); this.Q=new Param(); this.gain=new Param(); } }
class Analyser extends Node {
    constructor() { super(); this.fftSize=0; this.samples=new Float32Array(2048).fill(0.01); }
    getFloatTimeDomainData(target) { target.set(this.samples); }
}
class FakeContext {
    constructor() { this.sampleRate=48000; this.state="running"; this.currentTime=2; this.destination=new Node(); this.filters=[]; this.analysers=[]; this.gains=[]; }
    createMediaElementSource() { this.source=new Node(); return this.source; }
    createBiquadFilter() { const node=new Filter(); this.filters.push(node); return node; }
    createAnalyser() { const node=new Analyser(); this.analysers.push(node); return node; }
    createGain() { const node=new Node(); node.gain=new Param(1); this.gains.push(node); return node; }
    createDynamicsCompressor() { const node=new Node(); for(const name of ["knee","ratio","attack","release","threshold"])node[name]=new Param(); return node; }
    async resume() { this.state="running"; }
}

test("settings are bounded and malformed values fall back to neutral",()=>{
    assert.deepEqual(BrowserAudio.normalizeSettings({equalizerEnabled:true,bands:[-20,-6,3,18,"x"],normalizationEnabled:1}),{
        equalizerEnabled:true,bands:[-12,-6,3,12,0],normalizationEnabled:false,
    });
    assert.deepEqual(BrowserAudio.normalizeSettings(null),{equalizerEnabled:false,bands:[0,0,0,0,0],normalizationEnabled:false});
});

test("browser processing builds five peaking bands and optional normalization",async()=>{
    const audio={paused:true,ended:false,volume:0.25,addEventListener(){}};
    const context=new FakeContext();
    const statuses=[];
    const controller=BrowserAudio.createController(audio,{contextFactory:()=>context,onStatus:value=>statuses.push(value)});
    controller.setSettings({equalizerEnabled:true,bands:[6,-3,2,0,12],normalizationEnabled:true});
    assert.equal(await controller.unlock(),true);
    assert.equal(context.filters.length,5);
    assert.deepEqual(context.filters.map(filter=>filter.frequency.value),BrowserAudio.FREQUENCIES);
    assert.deepEqual(context.filters.map(filter=>filter.gain.value),[6,-3,2,0,12]);
    assert.equal(context.gains[0].gain.value,1);
    assert.equal(context.analysers[0].connections[0],context.gains[0]);
    assert.equal(context.gains[0].connections[0].connections[0],context.destination);
    assert.equal(controller.snapshot().supported,true);
    assert.equal(statuses.at(-1),"Equalizer and volume normalization are ready for this browser.");
});

test("normalization targets source loudness independently of master volume and disables cleanly",async()=>{
    const frames=[];
    const audio={paused:false,ended:false,volume:0.25,addEventListener(){}};
    const context=new FakeContext();
    const controller=BrowserAudio.createController(audio,{contextFactory:()=>context,requestFrame:callback=>frames.push(callback)});
    controller.setSettings({normalizationEnabled:true});
    await controller.unlock();
    frames.shift()();
    const quietGain=context.gains[0].gain.value;
    assert.ok(quietGain>1);
    context.analysers[0].samples.fill(0.04);
    frames.shift()();
    const louderGain=context.gains[0].gain.value;
    assert.ok(louderGain<quietGain);
    controller.setSettings({normalizationEnabled:false});
    assert.equal(context.gains[0].gain.value,1);
    assert.equal(context.gains[0].connections[0].threshold.value,0);
});

test("unsupported browsers leave ordinary media playback available",async()=>{
    const statuses=[];
    const controller=BrowserAudio.createController({paused:true,ended:false,volume:0.2,addEventListener(){}},{contextFactory:()=>null,onStatus:value=>statuses.push(value)});
    assert.equal(await controller.unlock(),false);
    assert.equal(controller.snapshot().supported,false);
    assert.match(statuses.at(-1),/unavailable/);
});

test("a partial Web Audio implementation falls back to direct media output",async()=>{
    const audio={paused:true,ended:false,volume:0.2,addEventListener(){}};
    const context=new FakeContext();
    context.createBiquadFilter=()=>{throw new Error("unsupported filter node");};
    const statuses=[];
    const controller=BrowserAudio.createController(audio,{contextFactory:()=>context,onStatus:value=>statuses.push(value)});
    assert.equal(await controller.unlock(),false);
    assert.equal(context.source.connections[0],context.destination);
    assert.equal(controller.snapshot().supported,false);
    assert.match(statuses.at(-1),/regular playback is unaffected/);
});

test("equalizer skips a band above the browser audio context Nyquist frequency",async()=>{
    const audio={paused:true,ended:false,volume:0.2,addEventListener(){}};
    const context=new FakeContext();
    context.sampleRate=24000;
    const controller=BrowserAudio.createController(audio,{contextFactory:()=>context});
    controller.setSettings({equalizerEnabled:true,bands:[0,0,0,0,12]});
    await controller.unlock();
    assert.equal(context.filters[4].gain.value,0);
});
