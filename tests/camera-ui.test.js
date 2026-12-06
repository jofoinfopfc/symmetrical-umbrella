const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const html = fs.readFileSync('app/src/main/assets/admin.html', 'utf8');
const script = html.match(/<script>([\s\S]+?)<\/script>/)[1];

async function browser() {
    const elements = new Map();
    const calls = [];
    const slots = [{id:1, enabled:false, hasUrl:false}, {id:5, enabled:false, hasUrl:true}];
    function box() {
        return { value:'', checked:false, disabled:false, children:[], label:'', style:{setProperty(){}},
            set textContent(s) { this.label = s; this.children = []; }, get textContent(){return this.label;},
            append(x) { if (!this.children.length) this.value=String(x.value); this.children.push(x); } };
    }
    function el(id){if(!elements.has(id))elements.set(id,box());return elements.get(id);}
    let fail = false;
    vm.runInNewContext(script, {
        document:{hidden:true, getElementById:el, createElement:box}, setTimeout(){}, setInterval(){},
        async fetch(path, opts) {
            calls.push({path, opts});
            let payload = {};
            if(path==='/api/cameras')payload=slots;
            if(path==='/api/cameras/1' && !fail){slots[0].enabled=true;slots[0].hasUrl=true;}
            const rejected=fail && path==='/api/cameras/1';
            return {status:rejected?400:200, ok:!rejected, headers:{get:()=> 'text/plain'},
                json:async()=>payload, text:async()=> 'Camera 1: use a valid RTSP URL.'};
        },
    });
    await new Promise(resolve=>setImmediate(resolve));
    return {el,calls,fail:()=>{fail=true;}, submit:()=>el('camera-form').onsubmit({preventDefault(){}})};
}

test('empty slot is ready to enable and save without editing JSON', async()=>{
    const {el,calls,submit}=await browser();
    assert.equal(el('camera-enabled').checked,true);
    assert.equal(el('camera-save').disabled,false);
    el('config').value='{}';
    el('camera-url').value=' rtsp://cam.local/sub ';
    await submit();
    const {opts}=calls.find(c=>c.path==='/api/cameras/1');
    assert.equal(opts.method,'POST');
    assert.equal(opts.headers['X-Admin-Request'],'1');
    assert.deepEqual(JSON.parse(opts.body),{rtspUrl:'rtsp://cam.local/sub',enabled:true});
    assert.equal(el('camera-url').value,'');
    assert.match(el('camera-result').textContent,/Camera 1 saved/);
    await el('save').onclick();
    assert.match(el('msg').textContent,/Reload advanced configuration/);
    assert.ok(!calls.some(c=>c.path==='/api/config'&&c.opts.method==='POST'));
});

test('saved URL stays hidden when selecting another slot', async()=>{
    const {el,submit,calls}=await browser();
    el('camera-url').value='rtsp://unsaved.local/sub';
    el('camera-slot').value='5'; el('camera-slot').onchange();
    assert.equal(el('camera-url').value,'');
    assert.match(el('camera-hint').textContent,/saved URL/);
    assert.equal(el('camera-enabled').checked,false);
    el('camera-enabled').checked=true;
    await submit();
    assert.deepEqual(JSON.parse(calls.find(c=>c.path==='/api/cameras/5').opts.body),{rtspUrl:'', enabled:true});
});

test('rejected save shows validation error and keeps editable draft', async()=>{
    const {el,fail,submit}=await browser();
    fail(); el('camera-url').value='invalid';
    await submit();
    assert.match(el('camera-result').textContent,/valid RTSP URL/);
    assert.equal(el('camera-url').value,'invalid');
    assert.equal(el('camera-save').disabled,false);
});
