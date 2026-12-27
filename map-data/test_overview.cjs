// Test the actual offline map script and selection bridge with a small DOM/Canvas mock.
// This checks geometry and events, not GPU rendering or Android WebView.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, 'source/legacy');
class Element {
  constructor(tag) {
    this.tag = tag; this.children = []; this.events = {}; this.style = {};
    this.classList = { add: ()=>{}, toggle: ()=>{} };
    this.clientWidth = 420; this.clientHeight = 720;
  }
  append(...children){this.children.push(...children)}
  addEventListener(name,fn){this.events[name]=fn}
  setPointerCapture(){}
  setAttribute(){}
  getContext(){return new Proxy({}, {get:(target,key)=>target[key]||(()=>{}), set:(target,key,value)=>(target[key]=value,true)})}
  set textContent(value){this._text=value;this.children=[]}
  get textContent(){return this._text}
}
const container = new Element('div');
const calls = [];
const bridge = {
  ready: ()=>calls.push(['ready']), fail:m=>calls.push(['fail',m]), pin:i=>calls.push(['pin',i]),
  cluster:ids=>calls.push(['cluster',ids]), shape:i=>calls.push(['shape',i]), pick:(lat,lng)=>calls.push(['pick',lat,lng])
};
const document = { body:new Element('body'), createElement:tag=>new Element(tag),getElementById:()=>container};
class Img {
  constructor(){this.width=2944;this.height=3584;this.complete=false}
  set src(value){assert.equal(value,'overview.webp');this.complete=true;queueMicrotask(()=>this.onload())}
}
const context = vm.createContext({
  window:{Android:bridge,devicePixelRatio:1,ResizeObserver:undefined,addEventListener:()=>{}},
  document, console, Image:Img, URLSearchParams, location:{href:'https://appassets.androidplatform.net/assets/map/index.html?overview=1',search:'?overview=1'},
  fetch:async uri=>({ok:uri==='overview.json',json:async()=>JSON.parse(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/map',uri),'utf8'))}),
  setTimeout,clearTimeout,Math,JSON
});
vm.runInContext(fs.readFileSync(path.join(root,'overview.js'),'utf8'),context);
const html=fs.readFileSync(path.join(root,'index.html'),'utf8');
vm.runInContext(html.match(/<script>([\s\S]*?)<\/script>/)[1],context);
setTimeout(()=>{
  assert.deepEqual(calls,[['ready']]);
  vm.runInContext('render({dark:true,pins:[{id:7,lat:48.008,lng:37.804,color:"#3f6593",title:"Test"}],shapes:[],cluster:false,fit:false,zoom:12,center:[48.008,37.804],pick:true})',context);
  const canvas=container.children[0],markers=container.children[1];
  assert.equal(markers.children.length,1);
  markers.children[0].onclick();
  assert.deepEqual(calls[1],['pin',7]);
  const event={type:'pointerdown',pointerId:1,offsetX:210,offsetY:360};
  canvas.events.pointerdown(event);
  canvas.events.pointerup({...event,type:'pointerup'});
  assert.equal(calls[2][0],'pick');
  assert.ok(Math.abs(calls[2][1]-48.008)<1e-8);
  assert.ok(Math.abs(calls[2][2]-37.804)<1e-8);
  console.log('OK: offline overview initializes, renders pin and returns selected coordinates');
},40);
