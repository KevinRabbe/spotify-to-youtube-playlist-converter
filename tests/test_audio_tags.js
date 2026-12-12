"use strict";
const test=require("node:test");
const assert=require("node:assert/strict");
const tags=require("../static/audio-tags.js");

function id3TextFrame(id,value){
    const data=Buffer.concat([Buffer.from([3]),Buffer.from(value,"utf8")]);
    const header=Buffer.alloc(10);header.write(id,0,"ascii");header.writeUInt32BE(data.length,4);
    return Buffer.concat([header,data]);
}
function id3File(title="Tagged title",artist="Tagged artist",album="Tagged album"){
    const body=Buffer.concat([id3TextFrame("TIT2",title),id3TextFrame("TPE1",artist),id3TextFrame("TALB",album)]);
    const header=Buffer.from([0x49,0x44,0x33,3,0,0,(body.length>>21)&0x7f,(body.length>>14)&0x7f,(body.length>>7)&0x7f,body.length&0x7f]);
    return new Blob([header,body]);
}
function flacFile(){
    const comments=["TITLE=Flac title","ARTIST=Flac artist","ALBUM=Flac album"].map(value=>{const bytes=Buffer.from(value);const length=Buffer.alloc(4);length.writeUInt32LE(bytes.length);return Buffer.concat([length,bytes]);});
    const vendor=Buffer.from("fixture");const vendorLength=Buffer.alloc(4);vendorLength.writeUInt32LE(vendor.length);const count=Buffer.alloc(4);count.writeUInt32LE(comments.length);
    const block=Buffer.concat([vendorLength,vendor,count,...comments]);const header=Buffer.from([0x84,(block.length>>16)&255,(block.length>>8)&255,block.length&255]);
    return new Blob([Buffer.from("fLaC"),header,block]);
}
function wavInfoFile(){
    const chunk=(id,value)=>{const bytes=Buffer.from(value+"\0","latin1"),header=Buffer.alloc(8);header.write(id,0,"ascii");header.writeUInt32LE(bytes.length,4);return Buffer.concat([header,bytes,bytes.length%2?Buffer.from([0]):Buffer.alloc(0)]);};
    const info=Buffer.concat([Buffer.from("INFO"),chunk("INAM","Wav title"),chunk("IART","Wav artist"),chunk("IPRD","Wav album")]);
    const list=Buffer.alloc(8);list.write("LIST",0,"ascii");list.writeUInt32LE(info.length,4);
    const body=Buffer.concat([list,info]);const header=Buffer.alloc(12);header.write("RIFF",0,"ascii");header.writeUInt32LE(body.length+4,4);header.write("WAVE",8,"ascii");
    return new Blob([header,body]);
}

test("ID3 previews title, artist and album without trusting filename data",async()=>{
    const file=new File([await id3File().arrayBuffer()],"Wrong name.mp3");
    assert.deepEqual(await tags.read(file),{supported:true,tags:{title:"Tagged title",artist:"Tagged artist",album:"Tagged album"}});
});
test("FLAC Vorbis comments provide the same metadata preview",async()=>{
    const file=new File([await flacFile().arrayBuffer()],"recording.flac");
    assert.deepEqual(await tags.read(file),{supported:true,tags:{title:"Flac title",artist:"Flac artist",album:"Flac album"}});
});
test("WAV INFO chunks provide the same metadata preview",async()=>{
    const file=new File([await wavInfoFile().arrayBuffer()],"recording.wav");
    assert.deepEqual(await tags.read(file),{supported:true,tags:{title:"Wav title",artist:"Wav artist",album:"Wav album"}});
});
test("unsupported formats disclose unavailable browser tag preview",async()=>{
    const file=new File([Buffer.from("audio")],"recording.ogg");
    assert.deepEqual(await tags.read(file),{supported:false,tags:{}});
});
