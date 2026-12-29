'use strict'
const $=id=>document.getElementById(id)
const paths={
 keys:'M2 5h20v14H2z M7 5v8m5-8v8m5-8v8 M9 13v6m6-6v6',stop:'M6 6h12v12H6z',
 down:'M6 9l6 6 6-6',bt:'M6 6l12 12-6 4V2l6 4L6 18',
 back:'M14.5 6l-6 6 6 6',forward:'M9 6l6 6-6 6',
 tune:'M3 6h4m4 0h10M3 12h10m4 0h4M3 18h4m4 0h10M9 4v4m6 2v4m-6 2v4',
 plus:'M12 4v16M4 12h16',close:'M6 6l12 12M6 18L18 6',
 volume:'M3 9h4l5-4v14l-5-4H3z M16 9q3 3 0 6M19 6q5 6 0 12',
 mute:'M3 9h4l5-4v14l-5-4H3z M16 10l5 5m-5 0l5-5',
 radio:'M4 8h16q1 0 1 1v10q0 1-1 1H4q-1 0-1-1V9q0-1 1-1L18 3M9 11.5a2.5 2.5 0 1 0 .01 0M15 12h3m-3 4h3',
 mic:'M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5.5 10.5a6.5 6.5 0 0 0 13 0M12 17v4m-3 0h6',
 folder:'M3 7q0-2 2-2h5l2 2h7q2 0 2 2v9q0 2-2 2H5q-2 0-2-2zM3 10h18',
 pulse:'M2 12h4l3-8 5.5 16 3-8H22',
 play:'M7 4.6Q7 3 8.5 4l12 7q1.6 1 0 2l-12 7Q7 21 7 19.4Z',
 pause:'M6 5h3v14H6zM15 5h3v14h-3z',
 done:'M5.5 12l4 4 9-9',
 beacon:'M10 7h4l2.7 14H7.3L10 7z M9 7h6M12 2v1M3 5l3 1M21 5l-3 1M9 12h6m-7 5h8',
 earth:'M12 2.5a9.5 9.5 0 1 0 .01 0M2.5 12h19M12 2.5q-8 9.5 0 19 8-9.5 0-19',
 paper:'M3 5h15v13q0 2 2 2H5q-2 0-2-2zM18 9h3v9q0 2-1 2M7 9h6M7 13h7M7 16h4',
 museum:'M2 8l10-5 10 5H2M6 11v6M12 11v6M18 11v6M3 20h18',
 edit:'M4 16L16 4q1-1 2 0l2 2q1 1 0 2L8 20l-5 1zM14 6l4 4',
 link:'M9 7l2-2a5.7 5.7 0 0 1 8 8l-2 2M7 9l-2 2a5.7 5.7 0 0 0 8 8l2-2M8.5 15.5l7-7'
}
function icon(n){
 return '<svg viewBox="0 0 24 24" aria-hidden="true" fill="'+(['play','pause'].includes(n)?'currentColor':'none')+'" stroke="currentColor" stroke-width="'+(n==='done'?3:2)+'" stroke-linejoin="round" stroke-linecap="round"><path d="'+paths[n]+'"/></svg>'
}
document.querySelectorAll('[data-icon]').forEach(el=>el.innerHTML=icon(el.dataset.icon))
const rows=[
 ['Қазақ радиосы','Новости и передачи','beacon','blue'],
 ['Шалқар','Традиции и культура','earth','purple'],
 ['Classic','Классическая музыка','museum','orange'],
 ['Радио NS','Хиты и шоу','mic','green'],
 ['Lux FM','Музыка и новости','pulse','pink'],
 ['Маяк','Разговоры и новости','beacon','blue'],['Вести FM','Новости и аналитика','paper','purple'],['Радио России','Общество и события','earth','orange'],['Радио Культура','Искусство и наука','museum','green'],['NPR','Новости и передачи','paper','purple'],['WNYC','Нью-Йорк','radio','blue'],['WBEZ','Чикаго','mic','orange'],['Мой поток','Личный адрес','link','black']]
let st={ui:'ru',band:'ru',ids:[3,4,2,5,6,7,8],ready:false,linking:false,playing:false,station:3,mode:-1,volume:65,level:0,url:'',message:'Приёмник не подключён'}
let drag=false,oldVol=65,openPanel='',prevKey='',before=null
const veil=document.querySelector('.veil')
function send(a,value=''){
 if(window.Device)Device.action(a,String(value))
}
function paintVolume(v){
 $('slider').value=v
 $('value').textContent=v+'%'
 $('value').classList.toggle('boost',v>100)
 $('slider').style.setProperty('--v',v/10+'%')
 $('speaker').innerHTML=icon(v?'volume':'mute')
 $('speaker').parentElement.setAttribute('aria-label',t(v?'Выключить звук':'Включить звук'))
}
const labels=[]
const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT)
while(walker.nextNode()){
 const node=walker.currentNode, ru=node.nodeValue.trim()
 if(words[ru])labels.push([node,ru])
}
const attrs=Array.from(document.querySelectorAll('[aria-label]'),el=>[el,el.getAttribute('aria-label')])
function switchUi(to){
 lang=to;document.documentElement.lang=lang
 for(const [node,key] of labels)node.nodeValue=t(key)
 for(const [el,key] of attrs)el.setAttribute('aria-label',t(key))
}
function buttons(target,cmd,current){
 $(target).innerHTML=languages.map((c,i)=>'<button data-a="'+cmd+'" data-id="'+c+'" aria-pressed="'+(current===c)+'">'+nativeNames[i]+'</button>').join('')
}
function render(next){
 st=next
 const languageChanged=st.ui!==lang
 if(languageChanged)switchUi(st.ui)
 const ids=st.ids,s=st.station
 const name=({16:t('Микрофон'),17:t('Тест пьезо'),18:t('Аудиофайл'),19:'MIDI'})[st.mode]||t(rows[s][0])
 $('title').textContent=name
 $('title').classList.toggle('long',name.length>9)
 const connect=t(st.ready?'На связи':st.linking?'Отмена':'Подключить')
 $('connect').querySelector('span').textContent=connect
 $('link2').textContent=st.ready?t('Отключить'):connect
 $('link3').textContent=t(st.linking?'Отменить поиск':'Найти приёмник')
 const msg=message(st.message)
 const normal=['MIDI','В эфире','Выберите источник','Буферизация…','Пауза','Проверка пьезо','Звуковой файл','Микрофон включён','Завершено','Приёмник не подключён','Отключено','Подключаемся…','Поиск КОМПРОМ…','Поиск остановлен','Соединение закрыто'].includes(st.message)
 $('state').textContent=st.ready?(normal?msg:t('Ошибка эфира')):t(st.linking?'Поиск радио…':'Нет соединения')
 document.body.classList.toggle('connected',st.ready)
 $('report').textContent=st.ready?'Bluetooth LE · MTU '+st.mtu+'\n'+t('Буфер')+' '+st.fill*20+' '+t('мс')+' · '+t('Потери')+' '+st.lost+(st.stale?'\n'+t('Нет ответа от платы'):''):msg
 $('note').hidden=normal
 $('note').textContent=msg
 if(!drag)paintVolume(st.volume)
 renderFx()
 $('playIcon').innerHTML=icon(st.playing?'pause':'play')
 $('playIcon').parentElement.setAttribute('aria-label',t(st.playing?'Остановить':'Слушать'))
 $('signal').hidden=!st.playing
 $('meter').style.setProperty('--level',st.level+'%')
 $('meterText').textContent=t('Уровень')+' '+st.level+'%'
 const key=[s,ids.join(),st.mode,st.playing,st.band,lang].join()
 if(key===prevKey)return
 prevKey=key
 $('sectionTitle').textContent=t(st.band==='en'?'Станции':'Казахстан')
 $('band').textContent=nativeNames[languages.indexOf(st.band)]
 buttons('bands','band',st.band);buttons('locales','ui',lang)
 if(openPanel==='settings')$('sheetTitle').textContent=t('Настройки')
 $('channels').innerHTML=ids.map((j,index)=>{
   const [label,sub,pic,c]=rows[j]
   let selected=j===s && st.mode<16, active=selected&&st.playing
   return (j===5?'<h3 class="other">'+t('Другие станции')+'</h3>':'')+'<div class="station '+(selected?'active':'')+'"><button class="choose" data-a="choose" data-id="'+j+'" aria-pressed="'+selected+'"><span class="num">'+String(index+1).padStart(2,'0')+'</span><span class="chip '+c+'">'+icon(pic)+'</span><span class="copy">'+t(label)+'<small>'+t(active?'Сейчас в эфире':sub)+'</small></span><span class="end">'+icon(selected?(active?'pause':'done'):'play')+'</span></button></div>'
 }).join('')
 document.querySelector('.link').innerHTML=icon(st.url?'edit':'plus')+t('Поток')
}
function hide(){
 if(!openPanel)return false
 $(openPanel).hidden=true;$('master').hidden=true
 veil.hidden=true
 document.querySelector('main').removeAttribute('inert')
 openPanel=''
 if(before)before.focus({preventScroll:true})
 return true
}
function show(id,title){
 hide();before=document.activeElement
 $('sheetTitle').textContent=t(title)
 veil.hidden=false;$(id).hidden=false;openPanel=id
 document.querySelector('main').setAttribute('inert','')
 $('master').hidden=!['sound','midi'].includes(id)
 renderFx()
 document.querySelector('.sheet').scrollTop=0
 document.querySelector('.close').focus({preventScroll:true})
}
function online(){
 if(st.ready)return true
 show('connectHelp','Подключение')
 return false
}
function action(a,b){
 if(a==='sound'||a==='midi'){show(a,a==='sound'?'Звук':'MIDI-плеер');return}
 if(['less','unity','more'].includes(a)){
  setFx('volume',a==='unity'?100:Math.max(0,Math.min(1000,st.volume+(a==='less'?-5:5))))
  renderFx();return
 }
 if(a==='resetEQ'||a==='resetMidi'){
  for(const id of Object.keys(schema))if(schema[id][5]===(a==='resetEQ'?'eq':'synth'))setFx(id,schema[id][3])
  renderFx();return
 }
 if(a==='option'){setFx(b.dataset.key,+b.dataset.id);renderFx();return}
 if(a==='midifile'||a==='midiplay'||a==='midistop'||a==='test'&&openPanel==='sound'){
   if(online())send(a);return
 }
 if(a==='close'){hide();return}
 if(a==='ui'){send('ui',b.dataset.id);return}
 if(a==='band'){hide();$('page').scrollTop=0;send('band',b.dataset.id);return}
 if(a==='language'){show('language','Язык радио');return}
 if(a==='settings'){show('settings','Настройки');return}
 if(a==='add'){
   $('address').value=st.url
   $('hint').textContent=t('Нужен адрес HTTPS без плейлиста.')
   document.querySelector('.remove').hidden=!st.url
   show('stream','Свой поток');return
 }
 hide()
 if(a==='mute'){
  if(st.volume)oldVol=st.volume
  let v=st.volume?0:oldVol;paintVolume(v);send('volume',v);return
 }
 if(a==='choose'||a==='prev'||a==='next')$('page').scrollTop=0
 if(a==='link'&&st.ready&&b.id==='connect'){show('settings','Приёмник');return}
 if(['mic','file','play','test','radio'].includes(a)&&!online())return
 if(a==='mic'&&st.mode!==16){show('voice','Передать голос?');return}
 send(a,a==='choose'?b.dataset.id:'')
}
document.addEventListener('click',e=>{
 if(e.target===veil){hide();return}
 let b=e.target.closest('[data-a]');if(b)action(b.dataset.a,b)
})
document.addEventListener('keydown',e=>{if(e.key==='Escape')hide()})
$('slider').oninput=e=>{drag=true;paintVolume(+e.target.value);send('volume',e.target.value)}
$('slider').onchange=$('slider').onblur=$('slider').onpointercancel=()=>{drag=false}
$('stream').onsubmit=e=>{
 e.preventDefault()
 try{
   const u=new URL($('address').value.trim())
   if(u.protocol!=='https:'||u.username||u.password||!u.hostname||u.href.length>2048)throw Error()
   send('url',u.href);hide()
 }catch(_){$('hint').textContent=t('Введите корректную ссылку HTTPS без логина и пароля.')}
}
const schema={
 low:['Нижняя граница',50,1000,230,'Гц','eq',10],high:['Верхняя граница',1200,3600,3050,'Гц','eq',50],
 trim:['Уровень звука',0,200,100,'%','eq'],auto:['Автогромкость',0,1,1,['Выкл','Вкл'],'eq'],
 shape:['',0,2,1,['Синус','Треугольник','Импульс'],'synth'],duty:['Ширина импульса',10,90,50,'%','synth'],
 speed:['Темп',25,250,100,'%','synth'],shift:['Полутоны',-24,24,0,'','synth'],
 voices:['Голоса',1,8,4,'','synth'],mtrim:['Уровень MIDI',0,200,100,'%','synth'],
 loop:['Повтор',0,1,0,['Выкл','Вкл'],'synth'],volume:['Общая громкость',0,1000,65,'%','gain']
}
function setFx(id,v){
 if(id==='volume'){st.volume=v;send('volume',v);paintVolume(v)}
 else {st.fx[id]=v;send('param',id+'='+v)}
}
function slide(el,v,unit){
 el.value=v;el.style.setProperty('--v',(v-el.min)*100/(el.max-el.min)+'%')
 const o=el.parentNode.querySelector('output')
 o.textContent=v+(unit==='Гц'?' '+t(unit):unit)
 o.classList.toggle('boost',el.id==='fxvolume'&&v>100)
}
let built=''
function stamp(s){return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')}
function renderFx(){
 const live=st.mode===19
 const time=stamp(st.elapsed||0)
 $('clock').textContent=live?time:''
 $('clock').parentNode.classList.toggle('live',live)
 if($('master').hidden)return
 if(!st.fx)st.fx={}
 $('timing').textContent=live?(st.playing?'':t('Пауза')+' · ')+time+' / '+stamp(st.duration||0):st.message==='Не удалось открыть MIDI'?t(st.message):st.midiReady?t('Сыграть снова'):'MID / MIDI · SMF 0, 1'
 $('mPlay').innerHTML=icon(live&&st.playing?'pause':'play')
 const rebuild=lang!==built
 if(rebuild){for(const id of ['eq','synth','gain'])$(id).innerHTML='';built=lang}
 for(const [id,[name,min,max,def,unit,group,step]] of Object.entries(schema)){
   const v=id==='volume'?st.volume:st.fx[id]===undefined?def:st.fx[id]
   const options=Array.isArray(unit)
   if(rebuild){
    const box=document.createElement(options?'div':'label')
    box.className='fx';box.id='row'+id
    box.innerHTML=(name?t(name):'')+(options?'<div class="langs">'+unit.map((s,i)=>'<button data-a="option" data-key="'+id+'" data-id="'+i+'">'+t(s)+'</button>').join('')+'</div>':'<output></output><input id="fx'+id+'" type="range" min="'+min+'" max="'+max+'" step="'+(step||1)+'">')
    $(group).appendChild(box)
    if(!options){
     const el=$('fx'+id)
     el.oninput=()=>{el.active=true;setFx(id,+el.value);slide(el,+el.value,unit)}
     el.onchange=el.onblur=el.onpointercancel=()=>{el.active=false}
    }
   }
   if(options)$('row'+id).querySelectorAll('button').forEach((b,i)=>b.setAttribute('aria-pressed',i===v))
   else if(!$('fx'+id).active)slide($('fx'+id),v,unit)
 }
 $('rowduty').hidden=st.fx.shape!==2
}
window.back=hide
window.render=render
render(st)
