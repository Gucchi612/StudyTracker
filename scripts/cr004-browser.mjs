import {spawn,execFileSync} from 'node:child_process'
import fs from 'node:fs'
import assert from 'node:assert/strict'
import {setup,cleanup,sql} from './cr004-fixture.mjs'
import {tmpdir} from 'node:os'
const mode=process.argv[2], extra=process.argv[3]==='extra', trace=process.argv[3]==='trace'
assert(['even','skew','large','ui'].includes(mode))
const dir=fs.mkdtempSync(tmpdir()+'/cr004-')+'/', origin='http://127.0.0.1:18761'
let chrome
let n=0,sessionId,buffer='',loaded,dialog
const pending=new Map()
function call(method,params={}){return new Promise((resolve,reject)=>{
 let id=++n;pending.set(id,{resolve,reject})
 chrome.stdio[3].write(JSON.stringify({id,method,params,sessionId})+'\0')
})}
async function launch(){
 sessionId=undefined
 buffer=''
 chrome=spawn('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',['--headless','--remote-debugging-pipe','--no-first-run','--no-default-browser-check','--disable-background-networking','--disable-sync','--disable-component-update','--disable-extensions','--user-data-dir='+dir+'profile'+process.pid,'about:blank'],{stdio:['ignore','ignore','ignore','pipe','pipe']})
chrome.stdio[4].setEncoding('utf8').on('data',chunk=>{
 buffer+=chunk
 while(buffer.includes('\0')){
 let i=buffer.indexOf('\0'), m=JSON.parse(buffer.slice(0,i));buffer=buffer.slice(i+1)
 if(m.id){let p=pending.get(m.id);pending.delete(m.id);if(m.error)p.reject(Error(m.error.message));else p.resolve(m.result)}
 if(m.method==='Page.loadEventFired')loaded?.()
 if(m.method==='Page.javascriptDialogOpening'){dialog?.()}
 }
})
 const targetId=(await call('Target.createTarget',{url:'about:blank'})).targetId
 sessionId=(await call('Target.attachToTarget',{targetId,flatten:true})).sessionId
 await call('Page.enable');await size(1280)

 await call('Network.enable')
 await call('Network.setBlockedURLs',{urls:['https://*']})
}
async function js(expression){
 let res=await call('Runtime.evaluate',{expression,awaitPromise:true,returnByValue:true})
 if(res.exceptionDetails)throw Error(res.exceptionDetails.exception?.description||expression)
 return res.result.value
}
async function measure(action,del=false){
 let timer
 const waiting=new Promise((resolve,reject)=>{loaded=resolve;timer=setTimeout(()=>reject(Error('load timeout '+action)),8000)})
 const confirm=new Promise(r=>dialog=r)
 let start=performance.now()
 let sent=action.startsWith('/')?call('Page.navigate',{url:origin+action}):js(action)
 if(del){await confirm;start=performance.now();await call('Page.handleJavaScriptDialog',{accept:true})}
 await Promise.all([sent,waiting]);clearTimeout(timer)
 let result=await js(`(async()=>{await document.fonts.ready;await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)));return [document.readyState,document.querySelector('main')?.offsetWidth,location.pathname+location.search,document.styleSheets.length,Array.from(document.scripts).every(s=>!s.src||performance.getEntriesByName(s.src).length>0)]})()`)
 let ms=performance.now()-start
 if(trace && action.includes('a.today')){
  const [firstByte,lastByte,loaded]=await js("performance.getEntriesByType('navigation').map(n=>[n.responseStart,n.responseEnd,n.loadEventEnd])[0]")
  console.log('trace',...[ms,firstByte,lastByte,loaded].map(x=>+x.toFixed(2)))
 }
 assert(result[0]==='complete'&&result[1]&&result[3]>=2&&result[4],JSON.stringify(result))
 return [ms,result[2]]
}
const sel=s=>'document.querySelector('+JSON.stringify(s)+')'
const click=s=>sel(s)+'.click()'
const go=async p=>{await measure(p)}
const size=async(width,height=900)=>call("Emulation.setDeviceMetricsOverride",{width,height,deviceScaleFactor:1,mobile:false})
try{
 await launch()
 console.log((await call('Browser.getVersion')).product)
 console.log('first',await measure('/'))
 setup(mode==='ui'?'even':mode)
 try {
   const marker='CR004確認用資格 '+crypto.randomUUID()
   sql("update study.certifications set name='"+marker+"' where id=99 and name='CR004確認用資格 99'")
   assert(await js("fetch('/certifications/99').then(r=>r.text()).then(t=>t.includes('"+marker+"'))"))
   if (mode==='ui') {await ui(); await mixedTabs()}
   else await bench()
 } finally {cleanup()}
} catch(e){console.error(e);process.exitCode=1} finally{chrome.kill()}

async function waitFor(expr) {
 for(let i=0;i<200;i++){if(await js(expr))return; await new Promise(r=>setTimeout(r,15))}
 throw Error('timeout '+expr+' '+await js("document.querySelector('main').innerText.slice(-150)"))
}
async function menu(){await js(click('.menu-toggle'));await waitFor("document.querySelector('#navigation').classList.contains('show')&&!document.querySelector('.showing')")}
async function ui(){
 await call("Page.bringToFront")
 const close=async()=>waitFor("!document.getElementById('navigation').classList.contains('show')&&!document.querySelector('.offcanvas-backdrop')&&!document.getElementById('navigation').classList.contains('hiding')")
 const key=async(key,code)=>{for(let type of ['keyDown','keyUp'])await call('Input.dispatchKeyEvent',{type,key,code:key,text:key==="Enter"&&type==="keyDown"?String.fromCharCode(13):"",windowsVirtualKeyCode:code})}
 for(const w of [1280,768,390,375,320]){
 await size(w)
 for(const path of ['/dashboard','/certifications','/certifications/1','/certifications/1/edit','/certifications/new','/study-records','/study-records/new','/study-records/1/edit','/materials','/materials/new','/materials/1000001','/materials/1000001/edit','/study-timer']){
 await go(path)
 const info=await js(`[document.body.scrollWidth,innerWidth,document.querySelector('.menu-toggle').getBoundingClientRect().right,getComputedStyle(document.querySelector("#navigation")).visibility,document.querySelectorAll('.cert-icon').length,document.querySelector('main').innerText.includes("資格ID"),document.querySelector('h1').innerText]`)
 assert(info[0]<=info[1]&&info[2]>w*.8&&info[3]==='hidden'&&!info[5]&&!info[6].includes('処理できません'),path+' '+JSON.stringify(info))
 }
 await js("document.querySelector('.menu-toggle').focus()")
 await key("Enter",13)
 await waitFor("document.getElementById('navigation').classList.contains('show')&&!document.getElementById('navigation').classList.contains('showing')")
 await key('Tab',9)
 await waitFor("document.getElementById('navigation').getBoundingClientRect().right===innerWidth")
 console.log(w,await js('[document.activeElement.className,document.getElementById("navigation").getBoundingClientRect().right,innerWidth]'))
 assert(await js('document.getElementById("navigation").contains(document.activeElement)&&document.getElementById("navigation").getBoundingClientRect().right===innerWidth'))
 await key('Escape',27);await close()
 assert(await js("document.activeElement.matches('.menu-toggle')"))
 await menu();await js(click('.btn-close'));await close()
 await menu();for(let type of ['mousePressed','mouseReleased'])await call('Input.dispatchMouseEvent',{type,x:5,y:100,button:'left',clickCount:1});await close()
 console.log(w,'layout and menu OK')
 }
 await js('owner.value="1";category.value="OTHER";owner.dispatchEvent(new Event("change"));category.dispatchEvent(new Event("input",{bubbles:true}));sound.checked=false;start.click()')
 await waitFor('!pause.hidden&&document.querySelector(".icon-select img").src.endsWith("/1/icon")')
 await menu();await new Promise(r=>setTimeout(r,1100));await key('Escape',27);await close()
 assert(await js("clock.innerText!=='00:00:00'&&!pause.hidden"))
 await js('pause.click()');await waitFor('!resume.hidden')
 await menu();await measure(click('#navigation a[href="/dashboard"]'));await go('/study-timer')
 await waitFor('!resume.hidden&&owner.value==="1"')
 await js("localStorage.removeItem('studytracker.timer.v2')")
 console.log('timer OK')
 await go('/certifications/new')
 await js(`(()=>{const c=document.createElement('canvas');c.width=20;c.height=80;c.getContext('2d').fillRect(0,0,20,30);return new Promise(r=>c.toBlob(b=>{let d=new DataTransfer();d.items.add(new File([b],'test.png',{type:'image/png'}));icon.files=d.files;icon.dispatchEvent(new Event('change'));r()}))})()`)
 await waitFor('document.querySelector(".icon-picker img").src.startsWith("blob:")')
 await js(click('#reset-icon'))
 assert(await js('document.querySelector(".icon-picker img").src.endsWith("default-certification.png")'))
 console.log('preview OK')
 await go('/materials/new?certificationId=1')
 await js("document.querySelector('[name=operation]').value='url';document.querySelector('[name=operation]').dispatchEvent(new Event('change'));document.querySelector('[name=imageUrl]').value='https://example.invalid/test.png';previewButton.click()")
 await waitFor("previewNotice.textContent.includes('取得できません') && bookPreview.src.endsWith('.svg')")
 await go('/study-records/new?certificationId=1')
 await waitFor('!materialId.disabled && materialId.options.length>1')
 await js("materialId.value='1000001';certificationId.value='2';certificationId.dispatchEvent(new Event('change'))")
 await waitFor("!materialId.disabled && !materialId.value && Array.from(materialId.options).some(o=>o.value==='1000002') && !Array.from(materialId.options).some(o=>o.value==='1000001')")
 await go('/study-timer')
 await js("owner.value='1';category.value='OTHER';owner.dispatchEvent(new Event('input',{bubbles:true}))")
 await waitFor("!startMaterial.disabled && startMaterial.options.length>1")
 await js("startMaterial.value='1000001';start.click()")
 await waitFor("!pause.hidden")
 await go('/study-timer')
 await waitFor("startMaterial.value==='1000001'")
 await js("end.click()")
 await waitFor("reviewMaterial.value==='1000001'&&!send.disabled")
 await js("reviewMaterial.value='';reviewMaterial.dispatchEvent(new Event('change'))")
 await waitFor("!send.disabled && JSON.parse(localStorage['studytracker.timer.v2']).config.materialId===null")
 console.log('教材選択・復元・解除・画像代替 OK')
}

// CR004-12。各操作は予熱を除く10回を記録する。確認ダイアログは承認後から測る。
async function bench() {
 const large = mode === 'large'
 const date = new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Tokyo'}).format(new Date())
 const details='/dashboard?month='+date.slice(0,7)+'&date='+date
 const rec='/study-records', mat='/materials', first='/materials/1000001'
 const times={}
 const record=(name,ms)=>(times[name]??=[]).push(ms)
 async function screen(name,from,selector,expected,setup,restore,del=false){
  for(let i=0;i<11;i++){
   await go(from)
   await setup?.()
   const [ms]=await measure(click(selector),del)
   const body=await js("document.querySelector('main').innerText")
   assert(body.includes(expected),name+' '+body.slice(0,90))
   record(name,ms)
   await restore?.()
  }
  report(name)
 }
 function report(name){
  const a=times[name].slice(1)
  assert.equal(a.length,10)
  console.log(name,Math.max(...a).toFixed(2),a.filter(x=>x>2000).length,JSON.stringify(a.map(v=>+v.toFixed(2))))
 }
 async function inline(name,action,done){
  const start=performance.now()
  await js(action)
  await waitFor(done)
  await js("new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>r(document.querySelector('main').offsetWidth))))")
  record(name,performance.now()-start)
 }
 const nav = name=>'#navigation a[href="'+name+'"]'
 const submit='button[type=submit]'
 if(trace){
  for(let i=1;i<=3;i++) await screen('日別明細'+i,'/dashboard','a.today','CR004教材')
  return
 }
 if(extra){
  await screen('日別明細','/dashboard','a.today','CR004教材')
  await screen('明細次頁',details,'#day-details nav a','2 /')
  await screen('教材詳細・集計',rec+'?certificationId=1','a[href="/materials/1000001"]','学習履歴')
  if(large)return
  return timerBench()
 }
 await screen('資格詳細','/certifications','main a[href="/certifications/1"]','教材をすべて表示')
 await screen('教材一覧','/dashboard',nav(mat),'教材を登録',menu)
 await screen('教材詳細・集計','/certifications/1','a[href^="/materials/1"]','学習履歴')
 for(let i=0;i<11;i++){
  await go(rec+'/new')
  await inline('教材候補','certificationId.value="1";certificationId.dispatchEvent(new Event("change"))','!materialId.disabled&&materialId.options.length>1')
 }
 report('教材候補')
 if(large)return
 await screen('ダッシュボード','/certifications',nav('/dashboard'),'学習カレンダー',menu)
 await screen('記録一覧','/dashboard',nav(rec),'CR004教材',menu)
 await screen('記録絞込',rec,'.record-filter button','CR004教材',()=>js('filter.value="1"'))
 await screen('記録次頁',rec+'?certificationId=1','a[href*="page=2"]','2 /')
 await screen('日別明細','/dashboard','a.today','CR004教材')
 await screen('明細次頁',details,'#day-details nav a','2 /')
 await screen('記録登録',rec+'/new?certificationId=1',submit,'学習記録を登録しました',async()=>{
  await waitFor('!materialId.disabled')
  await js('materialId.value="1000001";durationMinutes.value="45";category.value="OTHER";memo.value="CR004タイマー"')
 },()=>assert(sql("delete from study.study_records where id>10000 and certification_id=1 and memo='CR004タイマー' and material_id=1000001 returning id")))
 await screen('記録編集',rec+'/1/edit',submit,'学習記録を更新しました',async()=>{
  await waitFor('!materialId.disabled')
  await js('durationMinutes.value="45"')
 },()=>assert(sql("update study.study_records set duration_minutes=30 where id=1 and memo='CR004試験メモ' and duration_minutes=45 returning id")))
 const row=sql("select row_to_json(r) from study.study_records r order by study_date desc,id desc limit 1")
 assert.equal(JSON.parse(row).memo,'CR004試験メモ')
 await screen('記録削除',rec,'.delete-confirmation button','学習記録を削除しました',null,
   ()=>sql("insert into study.study_records overriding system value select * from json_populate_record(null::study.study_records,'"+row+"')"),true)
 const cert=sql("select row_to_json(c) from study.certifications c where id=100")
 assert.equal(JSON.parse(cert).name,'CR004確認用資格 100')
 sql("update study.study_records set certification_id=99 where certification_id=100 and memo='CR004試験メモ'")
 await screen('資格削除','/certifications/100','.delete-confirmation button','資格を削除しました',null,()=>
   sql("begin; insert into study.certifications overriding system value select * from json_populate_record(null::study.certifications,'"+cert+"'); insert into study.certification_icons select 100,image_data from study.certification_icons where certification_id=1;commit;"),true)
 sql("update study.study_records set certification_id=100 where memo='CR004試験メモ' and "+(mode==='even'?'id%100=0':'id>9000 and (id-9001)%99=98'))
 await screen('共通ナビ','/dashboard',nav('/study-timer'),'学習タイマー',menu)
 await screen('教材検索',mat,'.book-search button','CR004教材',()=>js('document.querySelector("[name=q]").value="教材 1"'))
 await screen('教材次頁',mat,'a[href*="page=2"]','2 /')
 await screen('教材履歴次頁',first,'a[href*="page=2"]','学習履歴')
 for(let i=0;i<11;i++){
  await go(first)
  await inline('画像取得',"(async()=>{const res=await fetch('/materials/1000001/image',{cache:'no-store'});if(!res.ok)throw Error();await createImageBitmap(await res.blob())})()","true")
 }
 report('画像取得')
 await screen('画像付き教材登録',mat+'/new?certificationId=1','.book-form button.btn-primary','CR004教材 追加',async()=>{
  await js(`(async()=>{const f=document.querySelector('.book-form').elements;
   f.name.value='CR004教材 追加'; f.materialType.value='WORKBOOK'; f.operation.value='file';f.operation.dispatchEvent(new Event('change'));
   const d=new DataTransfer();d.items.add(new File([await (await fetch('/images/default-certification.png')).blob()],'test.png',{type:'image/png'}));f.image.files=d.files})()`)
 },()=>assert(sql("delete from study.learning_materials where certification_id=1 and name='CR004教材 追加' returning id")))
 await timerBench()
 async function timerBench(){
 for(let i=0;i<11;i++){
  await go('/study-timer')
  await js('owner.value="1";category.value="OTHER";category.dispatchEvent(new Event("input",{bubbles:true}));sound.checked=false')
  await waitFor('!startMaterial.disabled')
  await js('startMaterial.value="1000001";start.click()')
  await waitFor('!pause.hidden&&startMaterial.value==="1000001"')
  const begin=performance.now()
  await go('/study-timer')
  await waitFor('!pause.hidden&&startMaterial.value==="1000001"')
  await js("new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>r(document.querySelector('main').offsetWidth))))")
  record('タイマー復元',performance.now()-begin)
  await js("end.click()")
  await waitFor("!send.disabled && reviewMaterial.value==='1000001'")
  await js('memo.value="CR004タイマー";memo.dispatchEvent(new Event("input"))')
  const [ms,url]=await measure(click('#send'))
  assert(url.startsWith(rec))
  record('タイマー登録',ms)
  assert.equal(sql("delete from study.study_records where id>10000 and certification_id=1 and memo='CR004タイマー' and material_id=1000001 returning id").split('\n').filter(Boolean).length,1)
 }
 report('タイマー復元')
 report('タイマー登録')
 assert.equal(sql("select count(*),count(material_id),sum(duration_minutes) from study.study_records"),'10000|8000|300000')
}
}

async function mixedTabs(){
 const key="studytracker.timer.v2"
 const read="JSON.parse(localStorage['"+key+"'])"
 const legacy=execFileSync('git',['show','v1.3.1:src/main/resources/static/study-timer-storage.mjs'],{encoding:'utf8'})
     .replace(/^import .*$/m,'').replaceAll('export ','')
 // 保存済みの確認画面を旧版形式に戻し、新版で移行する。
 await js(`(()=>{const s=${read};s.version=1;delete s.config.materialId;localStorage.removeItem('${key}');localStorage['studytracker.timer']=JSON.stringify(s)})()`)
 await go('/study-timer')
 await waitFor("!send.hidden&&!send.disabled&&!localStorage['studytracker.timer']")
 const saved=await js("localStorage['"+key+"']")
 assert.equal(JSON.parse(saved).version,2)
 const main=sessionId
 const {targetId}=await call('Target.createTarget',{url:'about:blank'})
 sessionId=(await call('Target.attachToTarget',{targetId,flatten:true})).sessionId
 const old=sessionId
 await call('Page.enable')
 await go('/certifications')
 await js("localStorage['studytracker.timer']='{'")
 sessionId=main
 await waitFor("send.hidden&&message.textContent.includes('競合')")
 assert.equal(await js("localStorage['"+key+"']"),saved)
 sessionId=old
 await js(`(()=>{${legacy}
    return store(localStorage,navigator.locks).resetBroken('{')})()`)
 sessionId=main
 await waitFor("!send.hidden&&!send.disabled")
 assert.equal(await js("localStorage['"+key+"']"),saved)
 await js("reviewMaterial.value='1000100';reviewMaterial.dispatchEvent(new Event('change'))")
 await waitFor(read+".config.materialId==='1000100'&&!send.disabled")
 const closed=new Promise(r=>chrome.once('exit',r))
 await call('Browser.close')
 await closed
 await launch()
 await go('/study-timer')
 await waitFor("reviewMaterial.value==='1000100'&&!send.disabled")
 console.log("v1移行・旧タブ解除・Chrome再起動 OK")
 await js("localStorage.removeItem('"+key+"')")
 await go('/study-timer')
 await js("owner.value='1';category.value='OTHER';owner.dispatchEvent(new Event('input',{bubbles:true}))")
 await waitFor("!startMaterial.disabled")
 await js("startMaterial.value='1000100';start.click()")
 await waitFor("!pause.hidden")
 assert.equal(sql("delete from study.learning_materials where id=1000100 and name='CR004教材 100' returning id"),"1000100")
 await go('/study-timer')
 await waitFor("!pause.hidden&&startMaterial.value==='?'")
 await js("end.click()")
 await waitFor("reviewMaterial.value==='?'&&send.disabled")
 const total=await js(read+".total")
 assert(total>0)
 await js("reviewMaterial.value='1000001';reviewMaterial.dispatchEvent(new Event('change'))")
 await waitFor("!send.disabled")
 assert.equal(await js(read+".total"),total)
 await js("memo.value='CR004タイマー';memo.dispatchEvent(new Event('input'))")
 await waitFor(read+".memo==='CR004タイマー'")
 await measure("send.click();send.click()")
 assert.equal(sql("select count(*) from study.study_records where id>10000 and memo='CR004タイマー' and material_id=1000001"),"1")
 console.log('計測中削除・再選択・二重クリック OK')
 const ownerId=sql("insert into study.certifications(name,target_minutes,status,result,created_at,updated_at) values('CR004確認用資格 新規',60,'NOT_STARTED','NOT_TAKEN',now(),now()) returning id")
 assert(/^\d+$/.test(ownerId))
 await go('/study-timer')
 await js("owner.value='"+ownerId+"';category.value='OTHER';owner.dispatchEvent(new Event('input',{bubbles:true}));start.click()")
 await waitFor("!pause.hidden")
 sql("update study.certifications set name='CR004確認用資格 改名' where id="+ownerId+" and name='CR004確認用資格 新規'")
 await go('/study-timer')
 await waitFor("owner.selectedOptions[0]?.text.includes('改名')&&!pause.hidden")
 assert.equal(sql("delete from study.certifications where id="+ownerId+" and name='CR004確認用資格 改名' returning id"),ownerId)
 await go('/study-timer')
 await waitFor("message.textContent.includes('手動登録')&&!pause.hidden")
 await js('end.click()')
 await waitFor("!send.hidden&&send.disabled&&"+read+".total>0")
 console.log('資格改名・資格削除時の計測保護 OK')
 await go('/materials/1000199')
 await measure(click('.delete-confirmation button'),true)
 assert.equal(sql("select count(*) from study.learning_materials where id=1000199"),'0')
 console.log('確認削除 OK')
}
