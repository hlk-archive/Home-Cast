/* Home Cast transfer page (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.transfer

internal object UploadPage {
    fun html(path:String, chinese:Boolean, free:Long):String {
        fun tr(zh:String,en:String)=if(chinese) zh else en
        val title=tr("文件传输助手","File transfer")
        return """<!doctype html><html lang="${if(chinese) "zh-CN" else "en"}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Home Cast · $title</title><style>
*{box-sizing:border-box}body{margin:0;background:#091322;color:#eff5ff;font:16px system-ui,sans-serif}
main{max-width:620px;margin:auto;padding:24px 18px}h1{font-size:27px;margin:10px 0}h2{font-size:18px;margin-top:0}p{line-height:1.55;color:#c6d5e6}section,details{background:#13243a;border:1px solid #314b66;border-radius:15px;margin:16px 0;padding:16px}
input,button{max-width:100%;font:inherit}input[type=file]{display:block;width:100%;margin:10px 0 18px;color:#deebf9}
button{background:#9ddaff;color:#091322;border:0;border-radius:10px;padding:12px 18px;font-weight:bold;margin:8px 5px 8px 0}button:disabled{opacity:.45}progress{width:100%;height:15px;accent-color:#9ddaff}summary{cursor:pointer}#status,#selection,#results{overflow-wrap:anywhere;white-space:pre-wrap}#results{color:#a9dbc3}#error{color:#ffcaac;overflow-wrap:anywhere}label{display:block;font-weight:600}
</style></head><body><main><p style="margin:0;color:#9ddaff;font-weight:bold">Home Cast</p><h1>$title</h1>
<p>${tr("支持所有文件类型，单个文件最大 300 MB。请让手机和电视处于同一局域网，传输时保持页面开启。","All file types, up to 300 MB per file. Keep both devices on the same LAN and leave this page open.")}</p>
<p>${tr("电视当前可用空间约","Available TV storage: about")} ${free/1_000_000} MB</p>
<section id="resumable"><h2>${tr("断点续传","Resumable upload")}</h2>
<label for="all">${tr("选择文件（任意格式）","Choose files (any format)")}</label><input id="all" type="file" multiple>
<label for="videos">${tr("从相册选择视频","Choose videos")}</label><input id="videos" type="file" accept="video/*" multiple>
<label for="photos">${tr("从相册选择照片","Choose photos")}</label><input id="photos" type="file" accept="image/*" multiple>
<p id="selection"></p><button id="send" type="button" disabled>${tr("开始上传","Upload")}</button><button id="skip" type="button" hidden>${tr("跳过当前文件","Skip current file")}</button>
<progress id="progress" max="100" value="0"></progress><p id="status" aria-live="polite"></p><p id="error" role="alert"></p><p id="results"></p></section>
<details open><summary><strong>${tr("兼容上传（备用）","Compatibility upload")}</strong></summary>
<p>${tr("如果上面的方式卡住，或浏览器无法运行上传脚本，请使用此方式一次上传一个文件。","If the method above stalls or your browser cannot run scripts, use this method to send one file at a time.")}</p>
<form action="$path/form" method="post" enctype="multipart/form-data" accept-charset="UTF-8">
<label for="native">${tr("选择文件","Choose a file")}</label><input name="file" id="native" type="file" required><button type="submit">${tr("直接上传","Send directly")}</button></form></details>
<p>${tr("文件保存成功后才会打开支持的媒体或 APK 安装确认页。其他文件仅保存。请勿安装不可信 APK。","Supported media or the APK installation confirmation opens only after saving. Other files are stored. Only install trusted APKs.")}</p>
<noscript><p>${tr("当前浏览器禁用了脚本，请使用兼容上传。","JavaScript is unavailable. Use Compatibility upload.")}</p></noscript>
</main><script>
(function(){
'use strict';
var zh=$chinese, base="$path", max=300000000,
 tr=function(a,b){return zh?a:b}, get=function(id){return document.getElementById(id)},
 button=get('send'),skip=get('skip'),progress=get('progress'),status=get('status'),error=get('error'),results=get('results'),
 inputs=[get('all'),get('videos'),get('photos')], jobs=[], active=false, finished=0, lastId=null;
function id(){return Date.now().toString(36)+'-'+Math.random().toString(36).slice(2)+'-'+Math.random().toString(36).slice(2)}
function key(f){return 'homecast:'+base+':'+JSON.stringify([f.name,f.size,f.lastModified||0])}
function getId(f){try{return localStorage.getItem(key(f))||id()}catch(e){return id()}}
function remember(j){try{localStorage.setItem(key(j.file),j.id)}catch(e){}}
function forget(j){try{localStorage.removeItem(key(j.file))}catch(e){}}
function disable(v){active=v;button.disabled=v||!jobs.length;inputs.forEach(function(i){i.disabled=v});skip.hidden=true}
inputs.forEach(function(input){
 input.onchange=function(){
  inputs.forEach(function(i){if(i!==input)i.value=''});
  jobs=Array.prototype.slice.call(input.files).map(function(f){return {file:f,id:getId(f),off:0,step:262144}});
  finished=0;lastId=null;results.textContent='';error.textContent='';status.textContent='';progress.value=0;
  get('selection').textContent=jobs.map(function(j){return j.file.name+' · '+(j.file.size/1000000).toFixed(2)+' MB'}).join('\n');
  button.textContent=tr('开始上传','Upload');disable(false);
 };
});
function wait(ms){return new Promise(function(resolve){setTimeout(resolve,ms)})}
function req(method,url,body,headers,report){
 return new Promise(function(resolve,reject){
  var x=new XMLHttpRequest(),timer,settled=false;
  function done(value,ok){if(settled)return;settled=true;clearTimeout(timer);if(ok)resolve(value);else reject(value)}
  function watch(){clearTimeout(timer);timer=setTimeout(function(){done({code:0,text:'Timeout'},false);x.abort()},100000)}
  try{
   x.open(method,url,true);
   Object.keys(headers||{}).forEach(function(k){x.setRequestHeader(k,headers[k])});
   if(x.upload)x.upload.onprogress=function(e){watch();if(report)report(e.loaded)};
   x.onprogress=watch;
   x.onload=function(){done({code:x.status,text:x.responseText||''},x.status===200||x.status===409)};
   x.onerror=x.onabort=x.ontimeout=function(){done({code:0,text:'Connection interrupted'},false)};
   watch();x.send(body);
  }catch(e){done({code:0,text:String(e)},false)}
 });
}
function parsed(response,size){
 var m=/^(\d+) ([01])$/.exec(response.text.trim());
 if(!m||Number(m[1])>size||m[2]==='1'&&Number(m[1])!==size)throw {code:response.code,text:response.text};
 return {off:Number(m[1]),done:m[2]==='1'};
}
function statusUrl(j){return base+'/status?id='+encodeURIComponent(j.id)+'&name='+encodeURIComponent(j.file.name)+'&total='+j.file.size}
function describe(e){
 var errors={413:tr('文件超过 300 MB 或声明大小不符','File exceeds 300 MB or declared size'),507:tr('电视存储空间不足或无法写入','TV storage full or write failed'),429:tr('电视正在接收其他文件，请稍后继续','Receiver busy; resume shortly'),404:tr('接收会话已失效，请重新扫描电视二维码','Session expired; scan the TV QR again'),409:tr('断点冲突，请重新选择该文件','Resume conflict; select the file again'),411:tr('当前浏览器不支持此上传方式，请使用兼容上传','Browser framing unsupported; use Compatibility upload')};
 return errors[e.code]||tr('上传失败，可点继续上传；也可使用兼容上传','Upload interrupted. Resume or use Compatibility upload')+(e.text?' ('+String(e.text).slice(0,100)+')':'');
}
async function sync(j){
 var r=await req('GET',statusUrl(j),null,{});
 if(r.code===409 && r.text.trim()==='Conflict'){j.id=id();j.off=0;remember(j);r=await req('GET',statusUrl(j),null,{})}
 var v=parsed(r,j.file.size);
 j.off=v.off;return v.done;
}
async function send(j){
 var f=j.file,done=await sync(j),stalls=0;
 remember(j);
 while(!done){
  var off=j.off,piece=f.slice(off,Math.min(f.size,off+j.step)),start=Date.now();
  status.textContent=f.name+' · '+(f.size?Math.floor(off*100/f.size):0)+'%';
  progress.value=f.size?off*100/f.size:0;
  try{
   // Send Blob directly. Browser streams file bytes with no ArrayBuffer copy.
   var answer=await req('POST',base+'/upload?name='+encodeURIComponent(f.name),piece,
    {'Content-Type':'application/octet-stream','X-Upload-Id':j.id,'X-Total':String(f.size),'X-Offset':String(off)},
    function(n){status.textContent=f.name+' · '+(f.size?Math.floor(off*100/f.size):0)+'% '+tr('（已保存）','(saved)')+' · '+Math.round(n/1024)+' KB '+tr('发送中','sending')});
   var v=parsed(answer,f.size);j.off=v.off;done=v.done;
   if(j.off===off&&!done)throw {code:0,text:'No progress'};
   stalls=0;
   var elapsed=Date.now()-start;
   if(elapsed<500)j.step=Math.min(2097152,j.step*2);
   else if(elapsed>5000)j.step=Math.max(65536,Math.floor(j.step/2));
  }catch(e){
   if([413,507,404,411].indexOf(e.code)>=0||++stalls>5)throw e;
   status.textContent=tr('连接中断，正在恢复已保存进度','Connection interrupted; recovering saved offset')+' '+stalls+'/5';
   j.step=Math.max(65536,Math.floor(j.step/2));await wait(Math.min(5000,700*Math.pow(2,stalls-1)));
   try{done=await sync(j)}catch(s){if(s.code===404||stalls>=5)throw s}
  }
 }
 progress.value=100;forget(j);finished++;
 if(/^(image|video|audio)\//i.test(f.type||'')||/\.(apk|jpg|jpeg|png|gif|webp|heic|heif|bmp|avif|tiff?|mp4|m4v|mov|mkv|avi|wmv|webm|mpg|mpeg|ts|m2ts|3gp|flv|rmvb|vob|mxf|mp3|wav|aac|m4a|flac|ogg|opus|wma|alac|aiff)$/i.test(f.name))lastId=j.id;
 results.textContent+=tr('已接收 · ','Received · ')+f.name+'\n';
}
async function run(){
 if(active||!jobs.length)return;
 disable(true);error.textContent='';
 try{
  while(jobs.length){
   var j=jobs[0];
   if(j.file.size>max){results.textContent+=tr('已跳过（超过 300 MB） · ','Skipped (over 300 MB) · ')+j.file.name+'\n';jobs.shift();continue}
   await send(j);jobs.shift();
  }
  status.textContent=tr('上传完成，成功 ','Transfer complete, received ')+finished+tr(' 个文件',' files');
  if(lastId){var doneId=lastId;lastId=null;try{await req('POST',base+'/finish?id='+encodeURIComponent(doneId),null,{})}catch(e){}}
 }catch(e){error.textContent=describe(e);status.textContent=tr('已保存的部分可以继续上传','Saved progress can be resumed')}
 finally{
  disable(false);button.textContent=jobs.length?tr('继续上传','Resume'):tr('上传完成','Done');skip.hidden=!jobs.length;
 }
}
button.onclick=run;skip.onclick=function(){if(!active&&jobs.length){results.textContent+=tr('已跳过 · ','Skipped · ')+jobs[0].file.name+'\n';jobs.shift();if(jobs.length)run();else{disable(false);status.textContent=tr('已停止','Stopped')}}};
})();
</script></body></html>"""
    }
}
