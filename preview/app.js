(() => {
'use strict';
const $ = (id) => document.getElementById(id);
const assets = JSON.parse($('embedded-assets').textContent);
const models = {
 qwen:{name:'千问 3.8 LiveTranslate',short:'千问 3.8',model:'qwen3.8-livetranslate-flash-realtime',keyName:'千问 3.8'},
 doubao:{name:'豆包同声传译 2.0',short:'豆包同传 2.0',model:'AST 2.0 · volc.service_type.10053 · S2T',keyName:'豆包同声传译 2.0'},
 openai:{name:'OpenAI · Realtime Translate',short:'OPENAI',model:'gpt-realtime-translate',keyName:'OpenAI'},
 gemini:{name:'Google · Gemini Live Translate',short:'GOOGLE GEMINI',model:'gemini-3.5-live-translate-preview',keyName:'Google Gemini'}
};
const regions={beijing:'阿里云百炼 · 北京（兼容域名）',singapore:'阿里云百炼 · 新加坡（兼容域名）',qianwen:'千问平台 · 按量付费 API'};
const languages={en:'英语',ja:'日语',ko:'韩语',de:'德语',fr:'法语',es:'西班牙语',pt:'葡萄牙语',id:'印尼语',ru:'俄语',it:'意大利语',ar:'阿拉伯语',tr:'土耳其语',ms:'马来语',vi:'越南语',th:'泰语',nl:'荷兰语',ro:'罗马尼亚语',pl:'波兰语',cs:'捷克语','yue-CN':'粤语','sh-CN':'上海话'};
const views = [
 {id:'home',title:'字幕主界面',sub:'中文优先 · 上 2/3 下 1/3',description:'中文置顶，占字幕区约三分之二；外文在下方作为对照。默认白底黑字，适合墨水屏阅读。',tips:['中文在上，外文在下','字幕面板约 2:1','停止按钮固定，不随字幕滚走'],image:'main-demo'},
 {id:'models',title:'模型与凭据',sub:'千问 / 豆包 / OpenAI / Google',description:'按你指定的顺序选择模型。APK 新增真实会话连接测试；HTML 仅模拟测试流程，不接收真实 Key。',tips:['先千问、豆包，再 OpenAI、Google','APK 测试不录音，可能计费','HTML 的测试结果明确标为演示'],image:'settings-empty'},
 {id:'qwen',title:'千问配置',sub:'3.8 · 平台与地域',description:'按当前 APK 展示千问 3.8 的平台选择。三个平台的示例凭据分别保存，切换不会串用。',tips:['北京 / 新加坡 / 千问平台','平台和 Key 需要匹配','这里不验证账户或额度'],image:'settings-qwen'},
 {id:'doubao',title:'豆包配置',sub:'2.0 · 指定源语言',description:'豆包文字同传需要指定源语言。界面默认英语，目标固定中文，使用语音控制台的 API Key。',tips:['默认英语 → 中文','不是方舟聊天模型 Key','所有示例字幕仍为预设英语'],image:'settings-doubao'},
 {id:'appearance',title:'字幕字号',sub:'18–36 sp · 即时预览',description:'拖动滑块，马上看到文字大小变化。回到主界面后，两条字幕也会使用你选定的字号。',tips:['设置同步到演示主界面','保持上下独立滚动','仅模拟字号，不测量实机 DPI'],image:'main-demo'},
 {id:'privacy',title:'隐私说明',sub:'前台收音 · 无本地录音',description:'了解真正的 Android 应用会怎样处理音频与凭据。本 HTML 只演示界面，不启用这些设备能力。',tips:['APK 音频直达所选服务商','APK 凭据在本机加密','HTML 不调用麦克风和 API'],image:'settings-uninstall'},
 {id:'device',title:'设备诊断',sub:'区分预览与真实设备',description:'真正安装后，这里会显示设备厂商、型号、Android 版本和屏幕参数。HTML 不冒充已连接 X3 Pro。',tips:['当前没有连接讯飞设备','尺寸按钮只切换演示视窗','固件兼容性仍需真机测试'],image:'settings-uninstall'},
 {id:'uninstall',title:'卸载确认',sub:'应用说明 → 系统确认',description:'完整点一遍卸载确认流程。预览不会卸载 APK、删除本机文件或撤销任何服务商 Key。',tips:['先提示清除本机数据','再由系统最终确认','此处两步都只是模拟'],image:'settings-uninstall'}
];
const sampleEn='Good morning. The next train leaves in ten minutes. Please have your tickets ready.';
const sampleZh='早上好。下一班列车将在十分钟后发车，请提前准备好车票。';
const allEn=sampleEn+' The meeting will start at nine. We will leave enough time for your questions.';
const allZh=sampleZh+'会议将在九点开始，我们会留出足够时间回答大家的问题。';
let state={view:'home',provider:'qwen',region:'beijing',language:'en',font:30,ink:true,probe:'idle',follow:true,source:sampleEn,target:sampleZh,status:'界面预览 · 示例字幕，未收音 / 未联网',playing:false,menu:false,size:'tablet',saved:new Set(),drafts:new Set(),showKey:false};
let timer=null,toastTimer=null,lastFocus=null,probeTimer=null,renderedView=null;
function cancelProbe(){if(probeTimer!==null)window.clearTimeout(probeTimer);probeTimer=null;state.probe='idle';}
function probeStatus(){return ({idle:'未测试 · HTML 不连接真实模型',running:'模拟测试中… 未发出网络请求',success:'演示：配置受理 · 未验证真实模型或翻译质量',failure:'演示：认证失败 · 请核对凭据与平台（未发出请求）',canceled:'演示测试已取消 · 未发出网络请求'})[state.probe];}
function simulateProbe(outcome){state.probe='running';render();probeTimer=window.setTimeout(()=>{probeTimer=null;state.probe=outcome;render();},1200);}
function testConnection(){
 if(state.probe==='running'){cancelProbe();state.probe='canceled';render();return;}
 if(!state.saved.has(slot())&&!state.drafts.has(slot())){toast('请先填入或保存示例凭据');return;}
 dialog('连接测试 · 仅流程演示','APK 会真实发送凭据并验证模型会话，不录音，可能计费；通过仅代表配置受理。\n\n此 HTML 不联网。请选择要演示的结果，不代表你的真实 Key 有效。',[
 {label:'取消'},{label:'演示失败',run:()=>simulateProbe('failure')},{label:'演示成功',kind:'primary',run:()=>simulateProbe('success')}
 ]);
}
const escape=(value)=>String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const slot=()=>state.provider==='qwen'?'qwen.'+state.region:state.provider;
const logo='<span class="logo-mark" aria-hidden="true"><i></i><i></i><i></i><i></i></span>';
const back=(destination='models',label='‹  返回设置')=>`<button class="back-button" data-go="${destination}">${label}</button>`;
function navigation(){
 $('view-nav').innerHTML=views.map((v,i)=>`<button class="nav-button" data-view="${v.id}" ${state.view===v.id?'aria-current="page"':''}><span class="nav-number">${String(i+1).padStart(2,'0')}</span><span><strong>${v.title}</strong><small>${v.sub}</small></span><span class="nav-arrow" aria-hidden="true">↗</span></button>`).join('');
 const v=views.find(v=>v.id===state.view),i=views.indexOf(v);
 $('view-number').textContent=String(i+1).padStart(2,'0'); $('view-title').textContent=v.title; $('view-description').textContent=v.description;
 $('view-tips').innerHTML=v.tips.map(t=>`<li>${t}</li>`).join('');
}
function navigate(view){
 if(!views.some(v=>v.id===view)) return;
 if(state.playing) stopDemo('已离开主界面 · 字幕演示停止');
 cancelProbe(); state.menu=false; state.view=view;
 if(view==='qwen'||view==='doubao') state.provider=view;
 render();
}
function nativeOptions(items,value){return Object.entries(items).map(([id,label])=>`<option value="${id}" ${id===value?'selected':''}>${label}</option>`).join('');}
function providerDetails(){
 if(state.provider==='qwen') return `<label class="field-label" for="qwen-region">千问接入平台</label><select id="qwen-region" aria-label="千问接入平台">${nativeOptions(regions,state.region)}</select><p class="small-hint">平台/地域必须与 Key 匹配，各平台凭据独立保存。千问平台需按量付费 Key，不能使用 Token Plan Key。临时凭据过期后需重新配置。</p>`;
 if(state.provider==='doubao') return `<label class="field-label" for="doubao-language">豆包源语言</label><select id="doubao-language" aria-label="豆包源语言">${nativeOptions(languages,state.language)}</select><p class="small-hint">目标固定中文。使用火山引擎新版语音控制台 API Key，不是方舟聊天模型 Key，也不是旧版 AppID / Access Token。</p>`;
 return '';
}
function credentials(){
 const m=models[state.provider],configured=state.saved.has(slot()),draft=state.drafts.has(slot());
 return `${providerDetails()}<h3>${m.keyName} API Key</h3><p class="model-id">${m.model}</p><p class="key-status" id="key-status">${configured?'示例已保存 · 仅本页内存':'尚未配置示例凭据'}</p><div class="key-field"><input id="demo-key" type="${state.showKey?'text':'password'}" readonly autocomplete="off" spellcheck="false" aria-label="示例 API Key" placeholder="请使用下方示例，不输入真实 Key" value="${draft?'DEMO-ONLY-NOT-A-REAL-KEY':''}"><button class="text-button" data-action="toggle-key" aria-label="${state.showKey?'隐藏示例凭据':'显示示例凭据'}">${state.showKey?'隐藏':'显示'}</button></div><button class="text-button" data-action="fill-key">＋ 填入示例凭据</button><div class="button-row"><button class="primary" data-action="save-key">保存凭据</button><button data-action="delete-key">删除</button></div><button class="probe-button" data-action="test-connection">${state.probe==='running'?'取消测试':'测试连接（演示）'}</button><p id="probe-status" class="probe-status" role="status">${probeStatus()}</p><p class="demo-tag">HTML 的测试仅为流程演示，不接收真实 Key、不联网。APK 中的“测试连接（不录音）”才会真实验证模型会话，可能按服务商规则计费。</p>`;
}
function home(){
 return `<div class="app-home ${state.playing?'is-playing':''}"><header class="app-header">${logo}<div class="app-brand"><h2>祺语通</h2><p id="engine-label">${models[state.provider].short} · 仅字幕</p></div><button class="more" data-action="more" aria-expanded="${state.menu}" aria-label="更多操作">更多</button></header><div class="app-status" id="app-status" role="status">${state.status}</div><div class="meter" aria-hidden="true"><i></i></div><div class="caption-stack"><section class="caption-panel target" aria-label="中文译文"><div class="caption-heading"><strong>01 / 中文</strong><span>重点阅读 · 2/3</span></div><div id="target-caption" class="caption-content ${state.target?'':'empty'}" tabindex="0" aria-label="中文字幕">${escape(state.target||'听见世界，\n用中文读懂。')}</div></section><section class="caption-panel" aria-label="外语原文"><div class="caption-heading"><strong>02 / 原文</strong><span>${state.provider==='doubao'?languages[state.language]+' · 已指定':'外语 · 自动识别'}</span></div><div id="source-caption" class="caption-content ${state.source?'':'empty'}" tabindex="0" aria-label="原文字幕">${escape(state.source||'等待外语语音…')}</div></section></div><footer class="app-footer"><label class="follow-label"><input type="checkbox" id="follow" ${state.follow?'checked':''}>跟随</label><button class="primary" id="listen-button" data-action="listen">${state.playing?'停止聆听':'开始聆听'}</button></footer>${state.menu?`<div class="app-menu" role="menu" aria-label="更多菜单"><button role="menuitem" data-go="models">设置 · API Key</button><button role="menuitem" data-action="demo" ${state.playing?'disabled':''}>界面演示（不联网）</button><button role="menuitem" data-action="clear">清空字幕</button></div>`:''}</div>`;
}
function settings(){return `<div class="app-scroll">${back('home','‹  返回翻译')}<h2>连接你的翻译引擎</h2><p class="intro-small">祺语通 · 选择一家即可。下方仅体验凭据配置，不连接真实服务商。</p><fieldset class="model-options"><legend>当前引擎</legend>${Object.entries(models).map(([id,m])=>`<label class="model-radio"><input type="radio" name="provider" value="${id}" ${id===state.provider?'checked':''}>${m.name}</label>`).join('')}</fieldset>${credentials()}<div class="settings-links"><button data-go="appearance">字幕字号 <span>${state.font} sp ›</span></button><button data-go="privacy">隐私与使用说明 <span>›</span></button><button data-go="device">设备诊断 <span>›</span></button><button data-go="uninstall">应用管理 / 卸载 <span>›</span></button></div><p class="small-hint">预览将下方设置拆成独立视图。当前 APK 中，这些内容在同一个设置页内向下滚动查看。</p></div>`;}
function configuration(){const m=models[state.provider];return `<div class="app-scroll">${back()}<p class="subtle-crumb">设置 / ${state.provider==='qwen'?'千问':'豆包'}</p><h2>${m.name}</h2><p>这是设置页对应区域的放大预览。选择仅作用于当前页面，不连接模型。</p>${credentials()}<div class="divider"></div><button class="primary" style="width:100%" data-go="home">返回翻译主界面</button></div>`;}
function appearance(){return `<div class="app-scroll">${back()}<p class="subtle-crumb">设置 / 显示</p><h2>让中文更好读</h2><p>中文置顶占字幕区约 2/3，外文在下占约 1/3。字号同步到主界面，实际大小取决于设备逻辑密度。</p><label class="ink-switch"><input type="checkbox" id="ink-mode" ${state.ink?'checked':''}>墨水屏高对比模式（白底黑字）</label><p class="small-hint">APK 墨水屏模式合并字幕为约 350 ms 刷新一次、取消音量动画。实际残影及刷新效果仍需真机评估。</p><label class="field-label" for="font-size">字幕字号 <span class="size-readout" id="font-value">${state.font} sp</span></label><input type="range" id="font-size" min="18" max="36" value="${state.font}" aria-label="字幕字号"><div class="font-sample"><small>英文原文</small><p>The next train leaves in ten minutes.</p></div><div class="font-sample"><small>中文译文</small><p>下一班列车将在十分钟后发车。</p></div><button class="primary" style="width:100%" data-go="home">回到主界面查看</button><p class="small-hint">拖动滑块立即生效；刷新 HTML 后恢复默认，不改变已安装 APK 的设置。</p></div>`;}
function privacy(){return `<div class="app-scroll">${back()}<p class="subtle-crumb">设置 / 隐私</p><h2>清楚知道，发生了什么。</h2><ul class="privacy-list"><li>真实 APK 开始后，音频直接发给当前服务商，可能跨境处理并产生 API 费用。</li><li>APK 不保存录音和字幕；离开主界面或锁屏即停止采集。</li><li>使用前请征得在场说话人的同意。</li><li>原文和译文可能遗漏或出错，不作医疗、法律等关键决策依据。</li><li>APK 凭据通过 Android Keystore 加密保存在本机；设置页防截图。</li><li>四家真实 Key 联调和 X3 Pro / X5 真机验收仍需完成。</li></ul><div class="demo-tag">本 HTML 没有麦克风权限请求、没有网络调用，也没有密钥存储。演示和 APK 完全独立。</div><div class="settings-links"><button data-go="device">查看设备诊断视图 <span>›</span></button><button data-go="uninstall">了解卸载流程 <span>›</span></button></div></div>`;}
function deviceInfo(){return `<div class="app-scroll">${back()}<p class="subtle-crumb">设置 / 设备诊断</p><h2>这不是已连接的真机</h2><p>X3 Pro 是 10.65 英寸墨水屏智能办公本。公开发布资料与参数库交叉支持 1920 × 2560、300 PPI；这不是已连接设备的实测值。</p><p class="demo-tag">300 PPI ≠ Android 逻辑 densityDpi。APK 按运行时窗口与系统栏布局，设置里可复制实际设备参数。X3 Pro 的系统版本仍待真机核对。</p><dl class="diagnostic"><div><dt>应用版本</dt><dd>祺语通 0.3.0</dd></div><div><dt>设备连接</dt><dd>未连接 X3 Pro / X5</dd></div><div><dt>Android 版本</dt><dd>待真机读取</dd></div><div><dt>演示窗口</dt><dd>${state.size==='tablet'?'办公本 3:4 比例':state.size==='compact'?'320 × 480':'360 × 640'}（模拟）</dd></div><div><dt>麦克风</dt><dd>未调用</dd></div><div><dt>服务商请求</dt><dd>0 次</dd></div></dl><p class="small-hint">窗口会随浏览器宽度适配，不是实机的像素或硬件参数。问题反馈请提供 APK 中的设备诊断信息，不要包含 Key。</p><button class="primary" style="width:100%" data-go="home">返回主界面</button></div>`;}
function uninstall(){return `<div class="app-scroll">${back()}<p class="subtle-crumb">设置 / 应用管理</p><h2>卸载祺语通</h2><p>真实 APK 会先说明数据影响，再把卸载请求交给 Android 系统。你可以在确认前随时取消。</p><div class="warning-box"><strong>卸载前，请留意</strong><p>卸载将删除本机保存的凭据和设置，但不会撤销云服务商 Key、注销账户或自动关闭计费。</p></div><button class="danger" data-action="uninstall">卸载祺语通</button><p class="demo-tag">此按钮只模拟两步确认，不会执行任何真实卸载、删除文件或清除已安装应用的数据。</p><div class="divider"></div><h3>设备不允许卸载怎么办？</h3><p>某些厂商固件会限制第三方应用打开卸载界面。请使用设备系统应用管理中的卸载功能；应用不会绕过系统限制。</p><button class="text-button" data-action="uninstall-blocked">体验“系统不支持”提示</button></div>`;}
function render(){
 const scroll=$('screen').querySelector('.app-scroll'); const top=scroll&&renderedView===state.view?scroll.scrollTop:0;
 document.documentElement.style.setProperty('--font-size',state.font+'px');
 $('screen').classList.toggle('ink',state.ink);
 navigation();
 const renderers={home,models:settings,qwen:configuration,doubao:configuration,appearance,privacy,device:deviceInfo,uninstall};
 $('screen').innerHTML=renderers[state.view]();
 const current=$('screen').querySelector('.app-scroll'); if(current)current.scrollTop=top;
 renderedView=state.view; updateSize();
}
function updateSize(){
 $('device').classList.toggle('compact',state.size==='compact');
 $('device').classList.toggle('tablet',state.size==='tablet');
 document.querySelectorAll('[data-size]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.size===state.size)));
}
function paintCaptions(){
 for(const [id,text,fallback] of [['source-caption',state.source,'等待外语语音…'],['target-caption',state.target,'听见世界，\n用中文读懂。']]){
  const element=$(id); if(!element) continue; element.textContent=text||fallback; element.classList.toggle('empty',!text); if(state.follow) element.scrollTop=element.scrollHeight;
 }
 const status=$('app-status'); if(status) status.textContent=state.status;
}
function stopDemo(message='已停止 · 仅演示，未收音 / 未联网'){
 if(timer!==null) window.clearInterval(timer); timer=null; state.playing=false; state.status=message;
 if(state.view==='home') render();
}
function playDemo(){
 cancelProbe();
 if(timer!==null) window.clearInterval(timer);
 state.view='home'; state.menu=false; state.playing=true; state.source=''; state.target=''; state.follow=true;
 state.status='字幕演示进行中 · 预设文字，无录音 / 联网'; render();
 const words=allEn.match(/\S+\s*/g),chinese=Array.from(allZh); let index=0,zhIndex=0;
 timer=window.setInterval(()=>{
  if(!state.playing) return;
  if(index<words.length) state.source+=words[index++];
  const desired=Math.floor(index/words.length*chinese.length);
  while(zhIndex<desired) state.target+=chinese[zhIndex++];
  paintCaptions();
  if(index>=words.length) stopDemo('演示完成 · 以上为预设示例，未调用模型');
 },210);
}
function toast(message){$('toast').textContent=message;$('toast').classList.add('show');window.clearTimeout(toastTimer);toastTimer=window.setTimeout(()=>$('toast').classList.remove('show'),2800);}
function closeDialog(){if($('app-dialog').open) $('app-dialog').close();}
function dialog(title,message,buttons){
 lastFocus=document.activeElement;
 $('dialog-title').textContent=title; $('dialog-message').textContent=message;
 $('dialog-actions').replaceChildren();
 for(const item of buttons){const b=document.createElement('button');b.type='button';b.textContent=item.label;b.className=item.kind||'';b.addEventListener('click',()=>{closeDialog();if(item.run)item.run();});$('dialog-actions').appendChild(b);}
 if(!$('app-dialog').open) $('app-dialog').showModal();
}
function requestListen(){
 if(state.playing){stopDemo();return;}
 if(!state.saved.has(slot())) dialog('先体验配置，还是直接看字幕？','真实 APK 需要先配置对应服务商的凭据。这个 HTML 不使用真实 Key，你可以配置示例，也可以直接播放预设字幕。',[
  {label:'去配置示例',run:()=>navigate('models')},{label:'直接播放演示',kind:'primary',run:playDemo}]);
 else dialog('开始离线字幕演示','接下来只播放预设双语文字，不启用麦克风、不调用模型、不产生 API 费用。',[
  {label:'取消'},{label:'播放示例字幕',kind:'primary',run:playDemo}]);
}
function uninstallFlow(){dialog('卸载祺语通？','真实卸载会删除本机保存的 API Key 和设置，但不会注销服务商账户或撤销 Key。\n\n接下来只是模拟打开系统确认页面，不执行实际操作。',[
 {label:'取消'},{label:'继续卸载',kind:'danger',run:()=>dialog('系统卸载确认 · 模拟','要卸载此应用吗？\n\n本 HTML 不具备卸载应用的能力。下面的确认按钮仅完成流程演示。',[
  {label:'取消'},{label:'确认卸载（演示）',kind:'danger',run:()=>dialog('卸载流程演示结束','没有卸载任何应用，也没有删除任何真实数据。你可以返回继续体验。',[
   {label:'返回预览',kind:'primary',run:()=>{navigate('home');toast('演示已结束 · 没有执行真实卸载');}}
  ])}
 ])}
]);}
const actions={
 'test-connection':testConnection,
 more:()=>{state.menu=!state.menu;render();},
 listen:requestListen,
 demo:playDemo,
 clear:()=>{state.source='';state.target='';state.menu=false;if(!state.playing)state.status='字幕已清空 · 点击开始体验演示';render();toast('已清空本页示例字幕');},
 'fill-key':()=>{cancelProbe();state.drafts.add(slot());render();toast('已填入虚构演示值，不是真实 Key');},
 'toggle-key':()=>{state.showKey=!state.showKey;render();},
 'save-key':()=>{if(!state.drafts.has(slot())){toast('请先点击“填入示例凭据”');return;}cancelProbe();state.saved.add(slot());state.drafts.delete(slot());state.showKey=false;render();toast('示例配置已保存 · 仅本页内存，不写入磁盘');},
 'delete-key':()=>{const selected=slot();dialog('删除本页示例凭据？','只清除这个平台在本 HTML 中的示例配置，不影响 APK 或服务商账户。',[
  {label:'取消'},{label:'删除示例',kind:'danger',run:()=>{cancelProbe();state.saved.delete(selected);state.drafts.delete(selected);render();toast('示例凭据已清除');}}
 ]);},
 uninstall:uninstallFlow,
 'uninstall-blocked':()=>dialog('系统未开放卸载入口','真实设备遇到此提示时，请在系统的应用管理中找到「祺语通」并卸载。这里仍然只做界面演示。',[{label:'知道了',kind:'primary'}])
};
$('view-nav').addEventListener('click',event=>{const button=event.target.closest('[data-view]');if(button)navigate(button.dataset.view);});
$('screen').addEventListener('click',event=>{
 const go=event.target.closest('[data-go]');if(go){navigate(go.dataset.go);return;}
 const action=event.target.closest('[data-action]');if(action&&!action.disabled&&actions[action.dataset.action])actions[action.dataset.action]();
});
$('screen').addEventListener('change',event=>{
 if(event.target.name==='provider'&&models[event.target.value]){cancelProbe();state.provider=event.target.value;state.showKey=false;render();}
 if(event.target.id==='qwen-region'&&regions[event.target.value]){cancelProbe();state.region=event.target.value;state.showKey=false;render();toast('接入平台已切换，示例凭据独立保存');}
 if(event.target.id==='doubao-language'&&languages[event.target.value]){cancelProbe();state.language=event.target.value;render();toast('已选'+languages[state.language]+' → 中文；演示文字仍为固定英语示例');}
 if(event.target.id==='ink-mode'){state.ink=event.target.checked;render();}
 if(event.target.id==='follow'){state.follow=event.target.checked;if(state.follow)paintCaptions();}
});
$('screen').addEventListener('input',event=>{if(event.target.id==='font-size'){state.font=Math.min(36,Math.max(18,Number(event.target.value)));document.documentElement.style.setProperty('--font-size',state.font+'px');$('font-value').textContent=state.font+' sp';}});
$('screen').addEventListener('pointerdown',event=>{if(event.target.closest('.caption-content')){state.follow=false;if($('follow'))$('follow').checked=false;}});
document.addEventListener('click',event=>{if(state.menu&&!event.target.closest('.app-menu')&&!event.target.closest('[data-action="more"]')){state.menu=false;if(state.view==='home')render();}});
document.addEventListener('keydown',event=>{if(event.key==='Escape'&&state.menu){state.menu=false;render();}});
document.querySelectorAll('[data-size]').forEach(button=>button.addEventListener('click',()=>{state.size=button.dataset.size;updateSize();if(state.view==='device')render();}));
$('quick-demo').addEventListener('click',playDemo);
$('reset-preview').addEventListener('click',()=>dialog('重置本页演示？','将清除本页的示例配置，恢复默认字号和模型。不会影响已经安装的 APK。',[
 {label:'取消'},{label:'重置演示',kind:'primary',run:()=>{stopDemo();cancelProbe();state={view:'home',provider:'qwen',region:'beijing',language:'en',font:30,ink:true,probe:'idle',follow:true,source:sampleEn,target:sampleZh,status:'界面预览 · 示例字幕，未收音 / 未联网',playing:false,menu:false,size:'tablet',saved:new Set(),drafts:new Set(),showKey:false};render();toast('本页已恢复初始状态');}}
]));
$('app-dialog').addEventListener('close',()=>{if(lastFocus&&lastFocus.isConnected)lastFocus.focus();});
function openReference(image,title){$('reference-title').textContent=title;$('reference-image').src=assets[image];$('reference-image').alt=title+'：APK 代码的离线 Android 渲染图';if(!$('reference-dialog').open)$('reference-dialog').showModal();}
$('reference-button').addEventListener('click',()=>{const v=views.find(v=>v.id===state.view);openReference(v.image,v.title+' · Android 对照');});
$('close-reference').addEventListener('click',()=>$('reference-dialog').close());
const gallery=[['main-tablet-1920x2560','1920×2560 模拟布局'],['main-demo','中文优先小窗口'],['settings-empty','四种翻译引擎'],['settings-qwen','千问平台配置'],['settings-doubao','豆包源语言配置'],['settings-test','真实测试按钮位置'],['settings-uninstall','应用管理与卸载']];
$('gallery').innerHTML=gallery.map(([image,title],i)=>`<button class="gallery-card" data-image="${image}" data-title="${title}" aria-label="放大${title}"><img src="${assets[image]}" alt="${title}的 Android 离线渲染图" loading="lazy"><strong>${String(i+1).padStart(2,'0')} / ${title}</strong><small>点击查看完整渲染图 ↗</small></button>`).join('');
$('gallery').addEventListener('click',event=>{const b=event.target.closest('[data-image]');if(b)openReference(b.dataset.image,b.dataset.title);});
document.querySelector('.wordmark').addEventListener('click',event=>{event.preventDefault();navigate('home');});
document.addEventListener('visibilitychange',()=>{if(document.hidden){if(state.playing)stopDemo('页面已离开前台 · 演示停止');if(state.probe==='running'){cancelProbe();state.probe='canceled';render();}}});
window.addEventListener('pagehide',()=>{if(timer!==null)window.clearInterval(timer);cancelProbe();});
render();
})();
